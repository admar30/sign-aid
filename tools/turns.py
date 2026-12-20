"""Build signer-aligned, fixed-clip partitions for the 0.5 recognisers."""
from collections import Counter
import hashlib
import json
import string
import numpy as np
from daily import CACHE, annotations, news_annotations

T=48
OUT=CACHE/"turns"
OUT.mkdir(parents=True,exist_ok=True)


def sample(x):
    x=x[(x!=0).any(1)]
    if len(x)<4:
        return np.zeros((T,106),dtype="f")
    grid=np.linspace(0,len(x)-1,T)
    a=grid.astype(int)
    w=(grid-a)[:,None]
    return ((1-w)*x[a]+w*x[np.minimum(a+1,len(x)-1)]).astype("f")


def unique_training(rows,held_out):
    # Some episodes reuse the same recording under different IDs. Keep evaluation
    # intact. Do not teach a held-out movement, or choose a label for a conflict.
    blocked={hashlib.sha256(x).digest() for x in held_out}
    first={}
    for k,x,t in rows:
        h=hashlib.sha256(x).digest()
        if h in first and t!=first[h][2]:
            blocked.add(h)
        first.setdefault(h,(k,x,t))
    return [row for h,row in first.items() if h not in blocked]


def make(source):
    news=source=="news"
    labels,spelling=news_annotations() if news else annotations()
    archive=np.load(CACHE/(source+"-features.npz"),allow_pickle=False)
    known=set(archive.files)
    if not known.issubset(labels):raise ValueError("Unlabelled recording")
    if len(set(archive.files))!=len(archive.files):raise ValueError("Duplicate clip")
    groups={}
    for i,(key,first,end,text,_) in enumerate(spelling):
        if first<0 or first>=end or not 0<len(text)<=20 or not set(text)<=set(string.ascii_uppercase):
            continue
        groups.setdefault(key,[]).append((i,first,end,text))
    # Reuse the 0.4 sampling seed and original clip order.
    rng=np.random.default_rng(45)
    negatives={}
    for split,n in [("train",700),("dev",90),("test",90)]:
        options=[k for k,(_,s,_) in labels.items() if k in known and k not in groups and s==split]
        negatives[split]=list(rng.choice(options,n,replace=False))
    signs={}; intervals={}
    counts=Counter()
    for key in labels:
        if key not in known:
            counts["missing_pose"]+=1
            continue
        raw=archive[key]
        s=sample(raw)
        if s.any():
            signs[key]=s
        else:
            counts["insufficient_frames"]+=1
        for i,start,end,text in groups.get(key,[]):
            x=sample(raw[max(0,start-1):end+1])
            if x.any():
                intervals[i]=(key,x,text)
            else:
                counts["short_interval"]+=1
    print(source,counts,"whole",len(signs),"spelling",len(intervals))
    for part in ("train","dev","test"):
        full=[(k,x,labels[k][0]) for k,x in signs.items() if labels[k][1]==part]
        sub=[(k,x,t) for _,(k,x,t) in sorted(intervals.items()) if labels[k][1]==part]
        other=[(k,signs[k],"") for k in negatives[part] if k in signs]
        for task,rows in [("phrases",full),("spell",sub+other)]:
            if part=="train":
                held=[x for k,x in signs.items() if labels[k][1]!="train"]
                held.extend(x for k,x,t in intervals.values() if labels[k][1]!="train")
                size=len(rows)
                rows=unique_training(rows,held)
                print(task,"excluded from training",size-len(rows))
            base=OUT/(source+"-"+task+"-"+part)
            print(base.name,len(rows),sum(bool(t) for _,_,t in rows) if task=="spell" else "",flush=True)
            np.save(base.with_suffix(".npy"),np.stack([x for _,x,_ in rows]))
            base.with_suffix(".json").write_text(json.dumps([[k,t,labels[k][2]] for k,_,t in rows]))


def get(source,task,part):
    path=OUT/(source+"-"+task+"-"+part)
    return np.load(path.with_suffix(".npy"),mmap_mode="r"),json.loads(path.with_suffix(".json").read_text())


if __name__=="__main__":
    import sys
    make(sys.argv[1])
