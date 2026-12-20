"""Read the Auslan-Daily Communication pose ZIP and labels into a local training cache.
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


def records(payload):
    with ZipFile(BytesIO(payload)) as f:
        key = None
        with f.open("archive/data.pkl") as src:
            for op,v,_ in pickletools.genops(src):
                if op.name!="BINUNICODE":
                    continue
                if len(v)<64 and re.fullmatch(r"video_\d+_\d+",v):
                    key=v
                elif key and len(v)>=3264:
                    raw=v.encode("latin1")
                    if len(raw)%3264:
                        raise ValueError("Unexpected keypoint record for "+key)
                    xy=np.frombuffer(raw,"<f8").reshape(-1,136,3)[:,:,:2].astype("f")
                    if not np.isfinite(xy).all():
                        raise ValueError(key)
                    yield key,xy
                    key=None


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


def main():
    daily,fs=annotations()
    archive=CACHE/"communication.zip"
    if not archive.exists():
        with (CACHE/"communication.partial").open("wb") as out:
            for i in range(202):
                with (CACHE/"daily"/f"{i}.part").open("rb") as part:
                    shutil.copyfileobj(part,out)
            if out.tell()!=4033271821:
                raise ValueError("Incomplete archive")
        (CACHE/"communication.partial").replace(archive)
    seen=set()
    with ZipFile(archive) as source,ZipFile(CACHE/"daily-features.npz","w") as output:
        for i,item in enumerate(source.infolist()):
            if not item.filename.endswith(".pt"):
                continue
            for key,xy in records(source.read(item)):
                if key in seen:
                    raise ValueError("Duplicate "+key)
                seen.add(key)
                if key in daily:
                    with output.open(key+".npy","w") as f:
                        np.lib.format.write_array(f,features(xy),allow_pickle=False)
            if i%10==1:
                print(i,len(seen),flush=True)
    print("Covered",len(seen & daily.keys()),"missing",len(daily.keys()-seen))
    print("Spelling",Counter(s for k,_,_,_,s in fs if k in seen))


if __name__=="__main__":
    probe()
    main()
