"""Compare confidence decisions by ID. Only label-level aggregates leave the cache."""
import argparse
import collections
import json
import struct
from pathlib import Path

import numpy as np

ROOT=Path(__file__).resolve().parents[1]
ROW=np.dtype([("id",">i4"),("rank",">i4",3),("scores",">f4",3)])


def table(folder,name):
    words=list(dict.fromkeys(json.loads((folder/"train.dat").read_text()).values()))
    lookup={word:j for j,word in enumerate(words)}
    split=name.split("-")[0]
    stem={"valid":"valid","studio":"stu","itw":"itw"}[split]
    ids={int(k):lookup[v] for k,v in json.loads((folder/(stem+".dat")).read_text()).items()}
    def read(prefix):
        data=np.fromfile(folder/(prefix+name+"-jvm.bin"),dtype=ROW)
        if len(data)!=6430 or set(data["id"])!=set(ids):
            raise ValueError(f"Unexpected IDs in {prefix}{name}")
        return data[data["id"].argsort()]
    base=read("")
    updated=read("pair-")
    return words,np.array([ids[key] for key in base["id"]]),base,updated


def decisions(data,y,cut,gap):
    score=data["scores"][:,0]
    lead=score-data["scores"][:,1]
    correct=data["rank"][:,0]==y
    required=gap[data["rank"][:,0]] if isinstance(gap,np.ndarray) else gap
    ok=(score>=cut)&(lead>=required)
    return correct,ok


def diagnostics(folder):
    words,y,a,b=table(folder,"valid")
    _,ys,av,bv=table(folder,"studio")
    y=np.concatenate((y,ys))
    a=np.concatenate((a,av))
    b=np.concatenate((b,bv))
    right,shown=decisions(a,y,.6,.1)
    never=np.bincount(y[right&shown],minlength=len(words))==0
    problems={}
    for j in np.flatnonzero(never):
        counts=collections.Counter()
        rivals=collections.Counter()
        for i in np.flatnonzero(y==j):
            k=a["rank"][i,0]
            if k<0:
                counts["insufficient tracked motion"]+=1
                continue
            if not right[i]:
                counts["other label shown" if shown[i] else "other label first, withheld"]+=1
                rivals[words[k].capitalize()]+=1
            else:
                low=a["scores"][i,0]<.6
                close=a["scores"][i,0]-a["scores"][i,1]<.10
                reason="low score and close second" if low and close else "low score" if low else "close second"
                counts["right but withheld for "+reason]+=1
                rivals[words[a["rank"][i,1]].capitalize()]+=1
        problems[words[j]]={"reasons":dict(counts),"competing":dict(rivals.most_common(4))}
    return words,problems,y,a,b


def metrics(y,data,cut,gap):
    right,shown=decisions(data,y,cut,gap)
    return {"labels":int(np.unique(y).size),"clips":len(y),"first":int(right.sum()),
            "correct":int((right&shown).sum()),"wrong":int((~right&shown).sum()),
            "declined":int((~shown).sum()),"rejection":round(100*(~shown).mean(),3),
            "precision":round(100*right[shown].mean(),3) if shown.any() else None}


def paired_intervals(y,a,b,cut,gap):
    """Resample labels as units, keeping both clips and both models paired."""
    _,idx,counts=np.unique(y,return_inverse=True,return_counts=True)
    def tally(data,floor,lead):
        right,shown=decisions(data,y,floor,lead)
        return [np.bincount(idx[shown],minlength=len(counts)),
                np.bincount(idx[right&shown],minlength=len(counts))]
    by_label=np.stack([counts,*tally(a,.6,.10),*tally(b,cut,gap)],axis=1)
    rng=np.random.default_rng(197)
    draws=[]
    for _ in range(100):
        pick=rng.integers(len(counts),size=(100,len(counts)))
        total,old,c0,new,c1=by_label[pick].sum(axis=1).T
        draws.append(np.stack([(old-new)/total,c1/new-c0/old,(c1-c0)/total],axis=1))
    limits=np.percentile(np.concatenate(draws)*100,[2.5,97.5],axis=0)
    names=["rejection","precision","correct_per_attempt"]
    return dict(zip(names,limits.T.round(3).tolist()))


def main():
    p=argparse.ArgumentParser(description=__doc__)
    p.add_argument("--folder",type=Path,default=ROOT/".local/new")
    args=p.parse_args()
    d=args.folder
    with (d/"pair.san").open("rb") as f:
        _,_,_,_,cut,gap=struct.unpack(">4i2f",f.read(24))
        f.seek(-3215*4,2)
        gap=np.fromfile(f,dtype=">f4")
    words,problems,y,a,b=diagnostics(d)
    if len(problems)!=172:
        raise ValueError("Unexpected v0.2 baseline")
    failed=np.isin(y,[words.index(w) for w in problems])
    old,show0=decisions(a,y,.6,.10)
    new,show1=decisions(b,y,cut,gap)
    lost=np.bincount(y[show1&new],minlength=len(words))==0
    restored=int(len(set(y[failed&show1&new])))
    print("Restored",restored,"still failed",len(problems)-restored,
          "all failed now",lost.sum(),"new failed",int(lost.sum())+restored-len(problems))
    print("Net flows. Recovered from decline",int((show1&new&~show0).sum()),
          "correct to decline",int((show0&old&~show1).sum()),
          "correct to wrong",int((show0&old&show1&~new).sum()),
          "wrong to correct",int((show1&new&show0&~old).sum()))
    summary={}
    def compare(name,yy,aa,bb):
        summary[name]={"base":metrics(yy,aa,.6,.10),"new":metrics(yy,bb,cut,gap)}
        print(name,summary[name])
    compare("both",y,a,b)
    compare("172",y[failed],a[failed],b[failed])
    for name in ["valid","studio","studio-stride3","itw"]:
        _,yy,aa,bb=table(d,name)
        compare(name,yy,aa,bb)
        if name=="itw":
            intervals=paired_intervals(yy,aa,bb,cut,gap)
            summary[name]["paired_95pct_delta_pp"]=intervals
            print("ITW paired 95% intervals, percentage point changes",intervals)
    (d/"comparison.json").write_text(json.dumps(summary,indent=2))


if __name__=="__main__":
    main()
