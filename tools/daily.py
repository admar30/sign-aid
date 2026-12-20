"""Read the Auslan-Daily Communication and News pose ZIPs and labels into a local training cache.
Only literal pickle tokens are examined. No object from the archive is loaded or executed.
"""
from pathlib import Path
from io import BytesIO
from zipfile import ZipFile
from xml.etree import ElementTree as ET
import pickletools
import re
import shutil
from collections import Counter
import numpy as np

ROOT = Path(__file__).resolve().parents[1]
CACHE = ROOT / ".local"

def rows(p):
    z=ZipFile(p)
    strings=[''.join(si.itertext()) for si in ET.fromstring(z.read('xl/sharedStrings.xml'))]
    for row in ET.fromstring(z.read('xl/worksheets/sheet1.xml')).findall('.//{*}row'):
        values=['']*12
        for c in row:
            v=c.findtext('{*}v','')
            values[ord(c.attrib['r'][0])-65]=strings[int(v)].strip() if v and c.get('t')=='s' else v
        yield values


def annotations():
    daily = {r[2]: (r[3].lower().strip(" .!?"),r[4],r[5])
             for r in rows(CACHE/"daily.xlsx") if r[2].startswith("video_")}
    fs = [(r[1].removesuffix("_signer.mp4"),int(float(r[2])),int(float(r[3])),
           r[4].replace(" ",""),r[5]) for r in rows(CACHE/"spelling.xlsx")
          if r[1].startswith("video_")]
    if len(daily)!=14041 or len(fs)!=1343:
        raise ValueError("Unexpected annotation set")
    return daily,fs


def records(payload, audit=None):
    """Follow the Signer -> KPS path, including strings referenced through the pickle memo.

    The archive can place another track first. Never assume the first array is the signer.
    Read only literal strings, memo indices and numeric buffers from this specific format.
    """
    pattern=re.compile(r"(?:video_\d+|\d+_\d+_\d+|EA\d+|\d+)_\d+(?:_\d+)?")
    key=None
    memo={}
    literal=None
    state=""
    track=0
    emitted=False
    with ZipFile(BytesIO(payload)) as f, f.open("archive/data.pkl") as src:
        for op,v,_ in pickletools.genops(src):
            if op.name in ("BINPUT","LONG_BINPUT"):
                if literal is not None:
                    memo[v]=literal
                literal=None
                continue
            literal=None
            if op.name=="BINUNICODE":
                if len(v)<128:
                    literal=v
                    if pattern.fullmatch(v):
                        key=v
                        track=0
                        emitted=False
                        state=""
                        continue
                elif state=="points":
                    state=""
                    if key is None or emitted:
                        raise ValueError("Unexpected signer array")
                    raw=v.encode("latin1")
                    if len(raw)%3264:
                        raise ValueError("Unexpected keypoint record for "+key)
                    xy=np.frombuffer(raw,"<f8").reshape(-1,136,3)[:,:,:2].astype("f")
                    if not np.isfinite(xy).all():
                        raise ValueError(key)
                    if audit is not None:
                        audit[key]=track
                    emitted=True
                    yield key,xy
                    continue
                else:
                    continue
            elif op.name in ("BINGET","LONG_BINGET"):
                v=memo.get(v)
            else:
                continue
            if state=="signer" and v!="KPS":
                state=""
            if v=="Signer":
                state="signer"
            elif v=="KPS":
                track+=1
                state="points" if state=="signer" else ""
            elif v=="BBOX":
                state=""


def features(xy):
    # 2 arms and 2 palms with 5 fingertip contact distances each, then 8 face measures.
    def dist(a,b):
        return np.linalg.norm(a-b,axis=-1)
    mid=(xy[:,5]+xy[:,6])*.5
    scale=dist(xy[:,5],xy[:,6])
    good=scale>=20
    scale=scale.clip(20)[:,None]
    vectors=[]
    for side in (0,1):
        wrist=xy[:,9+side]
        root=94+side*21
        hand=xy[:,root:root+21]
        palm=dist(hand[:,0],hand[:,9])/scale[:,0]
        valid=(palm>.045)&(palm<.54)&(dist(hand[:,0],wrist)<.45*scale[:,0])
        position=np.where(valid[:,None],hand[:,0],wrist)
        vectors.extend([(position-mid)/scale,(xy[:,7+side]-mid)/scale])
        offset=(hand[:,1:]-hand[:,:1]) / (scale*(.125+.40*palm[:,None]))[:,:,None]
        offset[~valid]=0
        vectors.append(offset.reshape(len(xy),40))
        tips=hand[:,4::4]
        contact=dist(tips,xy[:,94+(1-side)*21+8,None])*4/scale
        contact[~valid]=0
        vectors.append(contact)
    right,left,browR,browL,nose,lipR,lipL,upper,lower,chin=xy[:,np.array([36,45,19,24,30,48,54,51,57,8])+26].transpose(1,0,2)
    span=dist(right,left)
    eyes=(right+left)*.5
    face=np.stack([dist(right,browR),dist(left,browL),nose[:,0]-eyes[:,0],nose[:,1]-eyes[:,1],
                   dist(lipR,lipL),dist(upper,lower),dist(chin,nose),right[:,1]-left[:,1]],axis=1)
    face/=span.clip(4)[:,None]
    face[(span<4)|(span>scale[:,0])]=0
    vectors.append(face)
    result=np.concatenate(vectors,axis=1).clip(-3,3)
    result[~good]=0
    return result


def probe():
    """Check the Python / Java input mapping with generated coordinates only."""
    xy=np.random.default_rng(73).uniform(160,400,(96,136,2)).astype("f")
    xy[:,5,0]=460
    xy[:,6,0]=140
    for start,idx in [(94,9),(115,10)]:
        xy[:,start]=xy[:,idx]
    selected=list(range(94,136))
    face=[26+i for i in (36,45,19,24,30,48,54,51,57,8)]
    points=xy[:,[0,5,6,7,8,9,10]+selected+face].reshape(len(xy),-1)
    np.concatenate((points,features(xy)),axis=1).astype(">f4").tofile(CACHE/"face-probe.raw")


def news_annotations():
    daily={r[2]:(r[3].lower().strip(" .!?"),r[4],r[5]) for r in rows(CACHE/"news.xlsx")
           if r[4] in ("train","dev","test")}
    fs=[(r[1].removesuffix("_signer.mp4"),int(float(r[2])),int(float(r[3])),
         r[4].replace(" ",""),r[5]) for r in rows(CACHE/"spelling.xlsx")
        if r[5] in ("train","dev","test") and not r[1].startswith("video_") and r[2] and r[3]]
    # One release row (1710) omits the end frame. Don't guess a boundary.
    if len(daily)!=11069 or len(fs)!=660:
        raise ValueError("Unexpected News annotations")
    return daily,fs


def main(news=False):
    import json
    daily,fs=news_annotations() if news else annotations()
    name="news" if news else "communication"
    archive=CACHE/(name+".zip")
    if not archive.exists():
        size=6889450742 if news else 4033271821
        partial=archive.with_suffix(".partial")
        with partial.open("wb") as out:
            for i in range((size+19999999)//20000000):
                with (CACHE/("news" if news else "daily")/f"{i}.part").open("rb") as part:
                    shutil.copyfileobj(part,out)
            if out.tell()!=size:
                raise ValueError("Incomplete archive")
        partial.replace(archive)
    seen=set()
    audit={}
    target=CACHE/("news-features.npz" if news else "daily-features.npz")
    tmp=target.with_suffix(".partial")
    with ZipFile(archive) as source,ZipFile(tmp,"w") as output:
        for i,item in enumerate(source.infolist()):
            if not item.filename.endswith(".pt"):
                continue
            for key,xy in records(source.read(item),audit):
                if key in seen:
                    raise ValueError("Duplicate "+key)
                seen.add(key)
                if key in daily:
                    with output.open(key+".npy","w") as f:
                        np.lib.format.write_array(f,features(xy),allow_pickle=False)
            if i%5==1:
                print(i,len(seen),len(seen & daily.keys()),Counter(audit.values()),flush=True)
    print("Covered",len(seen & daily.keys()),"missing",len(daily.keys()-seen))
    print("Spelling",Counter(s for k,_,_,_,s in fs if k in seen))
    print("Tracks",Counter(audit.values()),"Spelling tracks",Counter(audit.get(k) for k,_,_,_,_ in fs))
    if len(seen & daily.keys())<.95*len(daily):
        raise ValueError("Insufficient coverage")
    tmp.replace(target)
    (CACHE/(name+"-tracks.json")).write_text(json.dumps(audit))


if __name__=="__main__":
    import argparse
    p=argparse.ArgumentParser()
    p.add_argument("--news",action="store_true")
    args=p.parse_args()
    probe()
    main(args.news)
