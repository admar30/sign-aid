"""Measure the Java classifier on official validation, studio or ITW clips."""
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


def partition(folder,studio,itw=False):
    train,valid=labels(folder)
    if not studio and not itw:
        return train|valid,valid,"valid"
    seen=train.keys() | valid.keys()
    if itw:
        seen.update(json.loads((folder/"stu.dat").read_text(encoding="utf8")))
    test=json.loads((folder/("itw.dat" if itw else "stu.dat")).read_text(encoding="utf8"))
    if test.keys() & seen or Counter(test.values())!=Counter(valid.values()):
        raise ValueError("Unexpected or overlapping test set")
    return test,test,"itw" if itw else "studio"


def baseline(folder,source,wait=False,studio=False,itw=False):
    available,valid,name=partition(folder,studio,itw)
    ids=set()
    size={"valid":5895123159,"studio":890698774,"itw":720256580}[name]
    parts=GrowingParts(source,size) if wait else Parts(source)
    with io.BufferedReader(parts) as stream, gzip.GzipFile(fileobj=stream) as archive, (folder/(name+".raw")).open("wb") as out:
        # Keep short test clips in the denominator. The recogniser must decline them.
        for key,word,p in clips(archive,available,min_frames=1):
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


def check(folder, model, studio=False, stride=1, itw=False):
    import numpy as np
    _,valid,name=partition(folder,studio,itw)
    with model.open("rb") as f:
        version,_,_,_,cutoff,gap=struct.unpack(">4i2f",f.read(24))
    dual=version==0x53414e02
    tag=name if stride==1 else name+f"-stride{stride}"
    if dual:
        tag="pair-"+tag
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
    if dual:
        leads=np.frombuffer(model.read_bytes()[-3215*4:],dtype=">f4")
        gap=leads[rows["rank"][:,0]]
    accepted=(scores[:,0]>=cutoff)&(scores[:,0]-scores[:,1]>=gap)
    correct=rows["rank"][:,0]==truth
    per_class={}
    for j,word in enumerate(order):
        mask=truth==j
        per_class[word]=dict(rank1=int(correct[mask].sum()),correct=int((correct&accepted&mask).sum()),
                             wrong=int((~correct&accepted&mask).sum()),declined=int((~accepted&mask).sum()))
    print("Labels by count of correct first ranks",dict(Counter(x["rank1"] for x in per_class.values())))
    (folder/(tag+"-classes.json")).write_text(json.dumps(per_class),encoding="utf8")
    if studio or itw or stride!=1:
        return
    expected=np.load(folder/("pair.npz" if dual else "catalogue.npz"))
    scores=expected["scores"][:,:3]
    good=scores[:,0]>-1
    if not np.array_equal(rows["rank"][:,0][good],expected["indices"][:,0][good]):
        raise ValueError("First-rank mismatch on Java")
    delta=np.max(np.abs(scores[good]-rows["scores"][good]))
    if delta>.00005:
        raise ValueError("Java and training model outputs differ")
    print(f"Java/Python ranking check passed on {good.sum()} original usable sequences. Max score deviation {delta:.8f}")


if __name__=="__main__":
    p=argparse.ArgumentParser(description=__doc__)
    p.add_argument("--folder",type=Path,default=ROOT/".local")
    p.add_argument("--model",type=Path,default=ROOT/"app/src/main/assets/catalogue.san")
    p.add_argument("--source",type=Path)
    splits=p.add_mutually_exclusive_group()
    splits.add_argument("--studio",action="store_true")
    splits.add_argument("--itw",action="store_true")
    p.add_argument("--stride",type=int,default=1)
    p.add_argument("--wait",action="store_true")
    p.add_argument("--extract-only",action="store_true")
    p.add_argument("--reuse",action="store_true")
    args=p.parse_args()
    if not args.reuse:
        source=args.source or ROOT/".local"/("itw" if args.itw else "studio" if args.studio else "front")
        baseline(args.folder,source,args.wait,args.studio,args.itw)
    if not args.extract_only:
        check(args.folder,args.model,args.studio,args.stride,args.itw)
