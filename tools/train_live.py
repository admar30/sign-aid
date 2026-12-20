"""Fit a turn-type hint. Output zero means connected signing, never an output word."""
from collections import Counter
import copy
import json
import hashlib
import numpy as np
import torch
from torch.nn import functional as F
from banz_clips import BASE, date
from turns import get, OUT
from train_connected import Net, export
from train_turns import distort

LABELS=["","sign","spell"]
CUT=.60


def manifest(name):
    return json.loads((BASE/(name+".json")).read_text())


def examples(part):
    # Archives and time-aligned training segments were partitioned in turns.py
    # and the 0.6 pipeline. Exclude entire utterances containing known spellings.
    extra=get("extended","spell","train")[1]
    for source in ("daily","news"):
        x,rows=get(source,"spell",part)
        contains=set()
        if source=="news":
            contains.update(k.split("@")[0] for k,_,origin in extra if origin=="timed")
        for a,(k,t,_) in zip(x,rows):
            if t:
                contains.add(k)
                yield a,2,source
        x,rows=get(source,"phrases",part)
        for a,(k,t,_) in zip(x,rows):
            if k not in contains:
                yield a,0,source
    for a in np.load(OUT/("individual-"+part+".npy"),mmap_mode="r"):
        yield a,1,"mm"
    if part=="train":
        for task in ("spell","phrases"):
            for a,(_,t,origin) in zip(*get("extended",task,part)):
                if task=="spell" and t:yield a,2,origin
                elif origin=="spot":yield a,1,origin
                elif origin=="video":yield a,0,origin
        used={row["key"] for name in ("jobs","held") for row in manifest(name)}
        for row in manifest("live"):
            if row["key"] in used:raise ValueError("Shared recording")
            used.add(row["key"])
            a=np.load(BASE/(row["key"]+".npy"))
            if a.any():yield a,2 if row["task"]=="rec" else 0,"new"
    if part=="test":
        dates={date(row["source"]) for name in ("jobs","live") for row in manifest(name)}
        allowed={row["key"] for row in manifest("held") if date(row["source"]) not in dates}
        for task in ("spell","phrases"):
            for a,(k,_,_) in zip(*get("external",task,part)):
                if k in allowed:yield a,2 if task=="spell" else 0,"banz"


def unique(rows,blocked):
    keep={}
    for a,label,source in rows:
        if a.shape!=(48,106) or not np.isfinite(a).all() or not a.any():
            raise ValueError("Invalid example")
        key=hashlib.sha256(a).digest()
        if key in keep and keep[key][1]!=label:blocked.add(key)
        keep.setdefault(key,(a,label,source))
    result=[v for k,v in keep.items() if k not in blocked]
    blocked.update(keep)
    return result


def load(part,blocked):
    values=unique(examples(part),blocked)
    print(part,len(values),sorted(Counter((s,i) for _,i,s in values).items()),flush=True)
    x,y,source=zip(*values)
    return torch.from_numpy(np.stack(x)),torch.tensor(y),np.array(source)


@torch.no_grad()
def predict(net,x,mean,scale):
    net.eval()
    return torch.cat([net((a.to(mean.device)-mean)*scale).softmax(1).cpu() for a in x.split(256)])


def fit():
    torch.manual_seed(773)
    torch.set_num_threads(3)
    blocked=set()
    test,truth,group=load("test",blocked)
    dev,target,_=load("dev",blocked)
    x,y,_=load("train",blocked)
    device="cuda" if torch.cuda.is_available() else "cpu"
    x=x.to(device)
    y=y.to(device)
    mean=x.mean((0,1))
    scale=x.std((0,1)).clamp(min=.1).reciprocal()
    weight=(y.bincount().float().mean()/y.bincount())**.65
    net=Net(3,False).to(device)
    opt=torch.optim.AdamW(net.parameters(),lr=.002)
    schedule=torch.optim.lr_scheduler.CosineAnnealingLR(opt,20)
    best=-1
    for epoch in range(20):
        net.train()
        for idx in torch.randperm(len(x),device=device).split(256):
            opt.zero_grad(set_to_none=True)
            p=net((distort(x[idx],True)-mean)*scale)
            loss=F.cross_entropy(p,y[idx],weight=weight)
            loss.backward()
            opt.step()
        schedule.step()
        p=predict(net,dev,mean,scale)
        correct=p.argmax(1)==target
        score=np.mean([correct[target==i].float().mean().item() for i in range(3)])
        if score>best:
            best=score
            state=copy.deepcopy(net.state_dict())
        print(epoch+1,round(score,5),flush=True)
    net.load_state_dict(state)
    p=predict(net,test,mean,scale)
    conf,win=p.max(1)
    accepted=conf>=CUT
    print("test confusion",torch.bincount(3*truth+win,minlength=9).reshape(3,3))
    for g in ["all"]+sorted(set(group)):
        mask=torch.ones_like(accepted) if g=="all" else torch.from_numpy(group==g)
        use=accepted&mask
        print(g,"total",int(mask.sum()),"routed",int(use.sum()),"correct",int((use&(win==truth)).sum()))
    export(net.cpu().eval(),LABELS,mean.cpu(),scale.cpu(),CUT,"turns/live")


if __name__=="__main__":
    fit()
