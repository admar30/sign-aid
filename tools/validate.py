"""Measure the packaged Java classifier on untouched official validation IDs."""
import argparse
import gzip
import io
import json
import struct
import subprocess
from collections import Counter
from pathlib import Path
from prepare import GrowingParts, Parts, ROOT, labels
from poses import clips


def partition(folder,studio):
    train,valid=labels(folder)
    if not studio:
        return train|valid,valid,"valid"
    test=json.loads((folder/"stu.dat").read_text(encoding="utf8"))
    if test.keys() & (train.keys() | valid.keys()) or Counter(test.values())!=Counter(valid.values()):
        raise ValueError("Unexpected or overlapping studio test set")
    return test,test,"studio"


def baseline(folder,source,wait=False,studio=False):
    available,valid,name=partition(folder,studio)
    ids=set()
    parts=GrowingParts(source,890698774 if studio else 5895123159) if wait else Parts(source)
    with io.BufferedReader(parts) as stream, gzip.GzipFile(fileobj=stream) as archive, (folder/(name+".raw")).open("wb") as out:
        for key,word,p in clips(archive,available):
            if key not in valid:
                continue
            if key in ids:
                raise ValueError("Repeated validation ID")
            ids.add(key)
            idx=[0,5,6,7,8,9,10]+list(range(94,136))
            out.write(struct.pack(">iiH",int(key),len(p),len(word)))
            out.write(word.encode("ascii"))
            out.write(p[:,idx,:2].astype(">f4").tobytes())
        archive.read(1)
    if ids!=valid.keys():
        raise ValueError("Archive incomplete")
    print(len(ids),name,"sequences extracted")


def check(folder, model, studio=False, stride=1):
    import numpy as np
    _,valid,name=partition(folder,studio)
    tag=name if stride==1 else name+f"-stride{stride}"
    jvm=folder/(tag+"-jvm.bin")
    classes=ROOT/"app/src/main/java/au/signaid/pilot"
    (folder/"fit").mkdir(exist_ok=True)
    subprocess.run(["javac","-encoding","UTF-8","-d",str(folder/"fit"),
                    *map(str,[classes/"Pose.java",classes/"Catalogue.java",classes/"Engine.java",
                              ROOT/"tools/Fit.java",ROOT/"tools/Validate.java"])],check=True)
    subprocess.run(["java","-cp",str(folder/"fit"),"au.signaid.pilot.Validate",str(model),
                    str(folder/(name+".raw")),str(ROOT/"tools/baseline.said"),str(jvm),str(stride)],check=True)
    table=np.fromfile(jvm,dtype=[("id",">i4"),("rank",">i4",3),("scores",">f4",3)])
    where={int(r["id"]):i for i,r in enumerate(table)}
    if len(table)!=len(valid) or set(where)!=set(map(int,valid)):
        raise ValueError("Incorrect validation IDs")
    rows=table[[where[int(k)] for k in valid]]
    order=list(dict.fromkeys(labels(folder)[0].values()))
    lookup={v:i for i,v in enumerate(order)}
    truth=np.array([lookup[v] for v in valid.values()])
    scores=rows["scores"]
    with model.open("rb") as f:
        _,_,_,_,cutoff,gap=struct.unpack(">4i2f",f.read(24))
    accepted=(scores[:,0]>=cutoff)&(scores[:,0]-scores[:,1]>=gap)
    correct=rows["rank"][:,0]==truth
    per_class={}
    for j,word in enumerate(order):
        mask=truth==j
        per_class[word]=dict(rank1=int(correct[mask].sum()),correct=int((correct&accepted&mask).sum()),
                             wrong=int((~correct&accepted&mask).sum()),declined=int((~accepted&mask).sum()))
    print("Labels by count of correct first ranks",dict(Counter(x["rank1"] for x in per_class.values())))
    (folder/(tag+"-classes.json")).write_text(json.dumps(per_class),encoding="utf8")
    if studio or stride!=1:
        return
    expected=np.load(folder/"catalogue.npz")
    scores=expected["scores"][:,:3]
    good=scores[:,0]>-1
    if not np.array_equal(rows["rank"][:,0][good],expected["indices"][:,0][good]):
        raise ValueError("First-rank mismatch on Java")
    delta=np.max(np.abs(scores[good]-rows["scores"][good]))
    if delta>.00005:
        raise ValueError("Java and training model outputs differ")
    print(f"Java/PyTorch ranking check passed. Max score deviation {delta:.8f}")


if __name__=="__main__":
    p=argparse.ArgumentParser(description=__doc__)
    p.add_argument("--folder",type=Path,default=ROOT/".local")
    p.add_argument("--model",type=Path,default=ROOT/"app/src/main/assets/catalogue.san")
    p.add_argument("--source",type=Path)
    p.add_argument("--studio",action="store_true")
    p.add_argument("--stride",type=int,default=1)
    p.add_argument("--wait",action="store_true")
    p.add_argument("--extract-only",action="store_true")
    p.add_argument("--reuse",action="store_true")
    args=p.parse_args()
    if not args.reuse:
        source=args.source or ROOT/".local"/("studio" if args.studio else "front")
        baseline(args.folder,source,args.wait,args.studio)
    if not args.extract_only:
        check(args.folder,args.model,args.studio,args.stride)
