"""Join untouched test movements to their expected wording for the private Java replay."""
import hashlib
import struct
import json
import numpy as np
from zipfile import ZipFile
from daily import CACHE, ROOT, records, features
from turns import OUT, get, sample
from banz_clips import BASE, date


def body_poses(source):
    if source=="external":return {}
    cache=OUT/("replay-"+source+".npz")
    if not cache.exists():
        ids={key for key,_,_ in get(source,"phrases","test")[1]}
        samples={}
        with ZipFile(CACHE/("communication.zip" if source=="daily" else "news.zip")) as archive:
            for item in archive.infolist():
                if not item.filename.endswith(".pt"):continue
                for key,xy in records(archive.read(item)):
                    if key in ids:
                        if key in samples:raise ValueError("Repeated pose")
                        samples[key]=xy
                if len(samples)==len(ids):break
        if len(samples)!=len(ids):raise ValueError("Incomplete pose archive")
        np.savez(cache,**samples)
    return np.load(cache)


def write():
    excluded={date(r["source"]) for f in ("jobs","live") for r in json.loads((BASE/(f+".json")).read_text())}
    eligible={r["key"] for r in json.loads((BASE/"held.json").read_text()) if date(r["source"]) not in excluded}
    vocab=json.loads((ROOT/"tools"/"connected-vocabulary.json").read_text())
    seen=set()
    with (OUT/"complete.raw").open("wb") as out:
        def emit(group,label,connected,poses=b""):
            digest=hashlib.sha256(connected).digest()
            if digest in seen:raise ValueError("Repeated test movement")
            seen.add(digest)
            s=label.encode("ascii")
            out.write(struct.pack(">iH",group,len(s))+s+connected.astype(">f4").tobytes())
            out.write(struct.pack(">i",len(poses)//392)+poses)
        with (CACHE/"new"/"studio.raw").open("rb") as raw:
            for x in np.load(OUT/"individual-test.npy",mmap_mode="r"):
                while True:
                    key,n,m=struct.unpack(">iiH",raw.read(10))
                    label=raw.read(m).decode("ascii")
                    poses=raw.read(n*392)
                    if len(label)>1:break
                xy=np.frombuffer(poses,dtype=">f4").reshape(-1,49,2)
                scale=np.linalg.norm(xy[:,1]-xy[:,2],axis=1)
                i=np.nonzero(scale>=20)[0][0]
                elbow=((xy[i,3]-(xy[i,1]+xy[i,2])*.5)/scale[i]).clip(-3,3)
                if not np.allclose(elbow,x[0,2:4],atol=1e-5):raise ValueError("Unaligned pose")
                emit(1,label,x,poses)
        for source in ("daily","news","external"):
            poses=body_poses(source)
            contains=set()
            for task in ("spell","phrases"):
                for x,(key,t,_) in zip(*get(source,task,"test")):
                    if source=="external" and key not in eligible:continue
                    if task=="spell":
                        if not t:continue
                        contains.add(key)
                        emit(2,t if t in vocab["lexicon"] else "",x)
                    elif key not in contains:
                        body=b""
                        if key in poses:
                            xy=poses[key]
                            vectors=features(xy)
                            if not np.allclose(x,sample(vectors)):raise ValueError("Unaligned archive")
                            xy=xy[(vectors!=0).any(1)]
                            body=xy[:,[0,5,6,7,8,9,10]+list(range(94,136)),:].astype(">f4").tobytes()
                        emit(0,t if t in vocab["phrases"] else "",x,body)
            if source!="external":poses.close()
    print("Archive replay",len(seen))


if __name__=="__main__":
    write()
