"""Calibrate a second opinion on development only and replay both model generations."""
from collections import Counter
import hashlib
import json
import math
import shutil
import struct

import numpy as np
import torch

from audit_turns import read_model,assess,check_split
from banz_clips import BASE
from train_turns import dataset,views
from turns import OUT,get

DEST=OUT/"candidate"
DEST.mkdir(exist_ok=True)


def external():
    held=json.loads((BASE/"held.json").read_text())
    primary={i["key"] for i in json.loads((BASE/"jobs.json").read_text())}
    if any(i["key"] in primary for i in held):
        raise ValueError("Test clip also present in the training manifest")
    seen=set()
    for task in ("phrases","spell"):
        for source in ("daily","news","extended"):
            seen.update(hashlib.sha256(x).digest() for x in get(source,task,"train")[0])
    for task,mode in [("phrases","trans"),("spell","rec")]:
        x=[]
        y=[]
        for item in held:
            if item["task"]!=mode:continue
            seq=np.load(BASE/(item["key"]+".npy"))
            if not seq.any():continue
            if hashlib.sha256(seq).digest() in seen:raise ValueError("External pose overlap")
            x.append(seq)
            y.append([item["key"],item["label"],"BANZ-FS"])
        base=OUT/("external-"+task+"-test")
        np.save(base.with_suffix(".npy"),np.stack(x))
        base.with_suffix(".json").write_text(json.dumps(y))


def output(net,x):
    return torch.cat([net(b) for b in x.split(128)]).numpy()


def threshold(wrong,floor):
    high=float(wrong.max(initial=0))
    return max(floor,math.ceil((high+.10*(1-high))*10000)/10000)


def gates(task,a,b):
    x,y,_,_=dataset(task,"dev",["daily","news"])
    probs=np.stack([output(a,v) for v in views(torch.from_numpy(x))])
    check=np.stack([output(b,v) for v in views(torch.from_numpy(x))])
    win=probs.argmax(2)
    agrees=(win==check.argmax(2))&(win>0)
    score=(probs.max(2)+check.max(2))*.5
    wrong=agrees&(win!=y)
    floor=.90 if task=="phrases" else .80
    cuts=np.full(probs.shape[-1],threshold(score[wrong],floor),dtype="f")
    if task=="phrases":
        for i in range(1,len(cuts)):
            local=threshold(score[wrong&(win==i)],floor)
            supported=agrees[0]&(win[0]==i)&(y==i)&(score[0]>=local)
            if supported.sum()>=2:cuts[i]=local
    if (wrong&(score>=cuts[win])).any():
        raise ValueError("Wrong development approval")
    return cuts


def evaluate(task,primary,second):
    first=OUT/(primary+".bin")
    confirm=OUT/(second+".bin")
    labels,limits,a=read_model(first,task)
    _,_,b=read_model(confirm,task)
    base=np.array([limits[t] for t in labels],dtype="f")
    cuts=gates(task,a,b)
    data=bytearray(first.read_bytes())
    if data[3]==1:data.extend(base.astype(">f4").tobytes())
    data[3]=3
    data.extend(cuts.astype(">f4").tobytes())
    data.extend(confirm.read_bytes())
    (DEST/(task+".bin")).write_bytes(data)
    stats={"sha256":hashlib.sha256(data).hexdigest(),"thresholds":dict(zip(labels,map(float,cuts)))}
    print(task,stats["sha256"],Counter(cuts))
    for src,part in PARTS:
        x,y,_,_=dataset(task,part,[src])
        x=torch.from_numpy(x)
        p,q=output(a,x),output(b,x)
        win=p.argmax(1)
        conf=p.max(1)
        original=(win>0)&(conf>=base[win])
        combined=(conf+q.max(1))*.5
        add=(win>0)&~original&(win==q.argmax(1))&(combined>=cuts[win])
        accepted=original|add
        scores=np.where(add,combined,conf)
        split=src+"-"+part
        def tally(ok):
            return dict(right=int((ok&(y==win)).sum()),wrong=int((ok&(y!=win)).sum()),
                        false=int((ok&(y==0)).sum()),declined=int((~ok).sum()))
        row=dict(total=len(x),listed=int((y!=0).sum()),primary=tally(original),including_optional=tally(accepted),
                 added=dict(Counter(labels[i] for i in win[add])),correct=dict(Counter(labels[i] for i in win[accepted&(win==y)])))
        stats[split]=row
        print(split,row,flush=True)
        # The two booleans are reference decisions independent of the JVM implementation.
        with (DEST/(task+"-"+split+".raw")).open("wb") as f:
            for seq,t,i,s,ok,candidate in zip(x.numpy(),y,win,scores,original,add):
                f.write(seq.astype(">f4").tobytes())
                f.write((labels[t]+"\n"+labels[i]+"\n").encode("ascii"))
                f.write(struct.pack(">f??",s,bool(ok),bool(candidate)))
    return stats


PARTS=[("daily","dev"),("news","dev"),("daily","test"),("news","test"),("external","test")]


if __name__=="__main__":
    torch.set_num_threads(4)
    external()
    for task in ("phrases","spell"):
        check_split(["daily","news"],task)
    summary={}
    summary["phrases"]=evaluate("phrases","stable-p-safe","wider-p")
    summary["lexicon"]=evaluate("lexicon","timed-l-safe","added-l")
    shutil.copyfile(OUT/"added-c.bin",DEST/"spell.bin")
    summary["spell"]={}
    for src,part in PARTS:
        split=src+"-"+part
        summary["spell"][split]=assess(DEST/"spell.bin","spell",src,part,DEST/("spell-"+split+".raw"),extra="extended")
        summary["spell"]["old-"+split]=assess(OUT/"long-c.bin","spell",src,part)
    (DEST/"results.json").write_text(json.dumps(summary,indent=2))
