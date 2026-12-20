"""Retrain the two reviewed vocabularies using the named signer and auxiliary text labels."""
import argparse
import json
import math
import re
import time
from collections import Counter
import numpy as np
import torch
from torch import nn
import torch.nn.functional as F
from turns import get, OUT
from daily import ROOT
from train_connected import Net, export, H, T


def vocabulary(name):
    return json.loads((ROOT/"tools"/"connected-vocabulary.json").read_text())[name]


def dataset(task,part,sources,extra=None):
    labels=vocabulary(task)
    classes={k:i for i,k in enumerate(labels)}
    data=[]; examples=[]; domains=[]
    if extra and part!="train":
        raise ValueError("Supplementary examples are training only")
    for src in sources+([extra] if extra else []):
        x,rows=get(src,"spell" if task=="lexicon" else "phrases",part)
        if extra and task=="lexicon" and src=="news":
            blocked=set(json.loads((OUT/"skip-negative.json").read_text()))
            keep=[i for i,(k,t,_) in enumerate(rows) if t or k not in blocked]
            x=x[keep]
            rows=[rows[i] for i in keep]
        data.append(x)
        domains.extend([src]*len(rows))
        examples.extend(rows)
    targets=np.array([classes.get(t,0) for _,t,_ in examples],dtype=np.int64)
    return np.concatenate(data),targets,[t for _,t,_ in examples],np.array(domains)


def encode_aux(texts,spelling):
    # Use information from unseen word types without adding unreviewed output labels.
    def symbols(s):
        if not spelling:
            return set(re.findall("[a-z]+",s))
        y="^"+s+"$"
        return set(s)|{y[i:i+2] for i in range(len(y)-1)}
    freq=Counter(t for x in texts for t in sorted(symbols(x)) if x)
    tokens={k:j for j,(k,c) in enumerate(freq.most_common(512)) if c>=(4 if spelling else 12)}
    z=np.zeros((len(texts),len(tokens)),dtype="f")
    for i,s in enumerate(texts):
        for t in symbols(s):
            if t in tokens:z[i,tokens[t]]=1
    return torch.from_numpy(z)


def distort(x,flip):
    n,length,d=x.shape
    device=x.device
    if flip:
        idx=torch.rand((n,1,1),device=device)<.4
        sign=torch.ones(d,device=device)
        for b in (0,49):
            sign[b:b+44:2]=-1
        sign[[100,105]]=-1
        alt=torch.cat([x[:,:,49:98],x[:,:,:49],x[:,:,98:100].flip(2),x[:,:,100:]],dim=-1)
        x=torch.where(idx,alt*sign,x)
    grid=torch.arange(length,device=device)[None,:]
    pos=(grid+torch.randn(n,1,device=device)*1.4+
         torch.randn(n,1,device=device)*torch.sin(grid*3.14159/(length-1))*1.9).clamp(0,length-1)
    low=pos.long()
    mix=(pos-low).unsqueeze(-1)
    ids=torch.arange(n,device=device)[:,None]
    x=torch.lerp(x[ids,low],x[ids,(low+1).clamp(max=length-1)],mix)
    return x+torch.randn_like(x)*.022


class Enhanced(Net):
    def __init__(self,classes,aux):
        super().__init__(classes,False)
        self.aux=nn.Linear(2*H,aux)

    def outputs(self,x):
        h=x.transpose(1,2)
        for layer in self.layers:h=layer(h)
        h=torch.cat((h.mean(2),h.amax(2)),1)
        return self.head(h),self.aux(h)


def stats(gold,p,cut):
    win=p.argmax(1)
    conf=p.max(1)
    ok=(win>0)&(conf>=cut)
    right=int(((gold==win)&ok).sum())
    bad=int(((gold!=win)&ok).sum())
    out=int(((gold==0)&ok).sum())
    return (right,bad,out)


def select(truth,p):
    # Reward correct drafts, penalise wrong drafts and especially out-of-list guesses.
    best=(-float("inf"),0,0)
    for cut in np.arange(.30,1.001,.005).round(4):
        a,b,c=stats(truth,p,cut)
        score=a-6*b-2*c
        key=(score,-b,-cut)
        if key>best:
            best=key
            pick=(float(cut),a,b,c)
    return best[0],pick


def views(x):
    yield x
    for view in (x[:,2:],x[:,:-2],x[:,::2]):
        yield F.interpolate(view.transpose(1,2),T,mode="linear",align_corners=True).transpose(1,2)


def robust_cut(y,probs):
    def risk(p):
        win=p.argmax(1)
        return float(p.max(1)[(win>0)&(win!=y)].max(initial=0))
    worst=max(map(risk,probs))
    return max(.85,math.ceil(10000*(worst+.10*(1-worst)))/10000)


def train(args):
    torch.set_num_threads(args.threads)
    torch.manual_seed(args.seed)
    device=args.device
    spelling=args.task=="lexicon"
    labels=vocabulary(args.task)
    sources=["daily","news"] if args.news else ["daily"]
    a,t,strings,_=dataset(args.task,"train",sources,args.extra)
    val,gold,_,ds=dataset(args.task,"dev",sources)
    aux=encode_aux(strings,spelling)
    # Class zero includes both near misses and other phrases. Oversample the positive
    # classes while retaining a complete pass over the background in every cycle.
    rng=np.random.default_rng(args.seed)
    positive=np.where(t>0)[0]
    negative=np.where(t==0)[0]
    counts=np.bincount(t,minlength=len(labels))
    w=counts[t[positive]]**(-.48)
    w/=w.sum()
    chunks=max(1,round(len(negative)/(900 if spelling else 3750)))
    per=2100 if spelling else 5850
    if args.recall:
        chunks=max(1,round(len(negative)/(900 if spelling else 2000)))
        per=3300 if spelling else 6200
    if args.epochs<chunks:
        raise ValueError('Training must include all comparison examples')
    x=torch.from_numpy(a).to(device)
    y=torch.from_numpy(t).to(device)
    aux=aux.to(device)
    weights=(len(aux)/aux.sum(0).clamp(min=1)).sqrt().clamp(1,15)
    mean=x.mean((0,1))
    scale=x.std((0,1)).clamp(min=.1).reciprocal()
    dev=(torch.from_numpy(val).to(device)-mean)*scale
    net=Enhanced(len(labels),aux.size(1)).to(device)
    print(args,flush=True)
    print("train",len(x),"positive",len(positive),"dev",len(gold),"positive",sum(gold>0),"aux",aux.size(1),flush=True)
    opt=torch.optim.AdamW(net.parameters(),lr=.002,weight_decay=.008)
    sched=torch.optim.lr_scheduler.CosineAnnealingLR(opt,args.epochs,eta_min=.00010)
    best=-1e10
    start=time.perf_counter()
    for epoch in range(args.epochs):
        net.train()
        if epoch%chunks==0:
            rng.shuffle(negative)
            pieces=np.array_split(negative,chunks)
        neg=pieces[epoch%chunks]
        if args.hard and epoch:
            # Replay the training clips most likely to produce unsupported drafts.
            net.eval()
            with torch.no_grad():
                other=torch.tensor(negative,device=device)
                prob=torch.cat([net((x[i]-mean)*scale).softmax(1)[:,1:].amax(1)
                                for i in other.split(384)])
                hard=other[prob.topk(min(len(other),args.hard)).indices].cpu().numpy()
            neg=np.union1d(neg,hard)
            net.train()
        n=max(per-len(neg),len(positive))
        pos=np.concatenate([rng.permutation(positive)[:n],rng.choice(positive,max(0,n-len(positive)),p=w)])
        ix=torch.tensor(rng.permutation(np.concatenate([pos,neg])),device=device)
        for ids in ix.split(96):
            batch=distort(x[ids],args.mirror)
            logits,terms=net.outputs((batch-mean)*scale)
            loss=F.cross_entropy(logits,y[ids])
            if args.aux:
                loss=loss+args.aux*F.binary_cross_entropy_with_logits(terms,aux[ids],pos_weight=weights)
            opt.zero_grad(set_to_none=True)
            loss.backward()
            nn.utils.clip_grad_norm_(net.parameters(),4)
            opt.step()
        sched.step()
        if (epoch+1)%3==0 or epoch+1==args.epochs:
            net.eval()
            with torch.no_grad():
                p=torch.cat([net(z).softmax(1) for z in dev.split(256)]).cpu().numpy()
            if args.stress:
                with torch.no_grad():
                    trials=[torch.cat([net(z).softmax(1) for z in v.split(256)]).cpu().numpy()
                            for v in views(dev)]
                cut=robust_cut(gold,trials)
                pick=(cut,*stats(gold,p,cut))
                score=sum(stats(gold,v,cut)[0] for v in trials)
            else:
                score,pick=select(gold,p)
            print(epoch+1,round(time.perf_counter()-start,1),"top",int(((gold==p.argmax(1))&(gold>0)).sum()),
                  "selected",pick,"at .5",stats(gold,p,.5),flush=True)
            if args.recall:
                # This network can only confirm another model. Give more weight to
                # correct label rankings on rare phrases than to common repeats.
                win=p.argmax(1)
                correct=(win==gold)&(gold>0)
                score=(sum(correct)+2*len(set(gold[correct]))-
                       .06*sum((win!=gold)&(win>0)&(p.max(1)>.65)))
            if score>=best and epoch+1>=chunks:
                best=score
                state=dict(net={k:v.detach().cpu().clone() for k,v in net.state_dict().items() if not k.startswith("aux.")},
                           mean=mean.cpu(),scale=scale.cpu(),cut=pick[0],epoch=epoch+1)
                torch.save(state,OUT/(args.name+".pt"))
                np.savez(OUT/(args.name+"-dev.npz"),p=p,gold=gold,ds=ds)
    print("best epoch",state["epoch"],state["cut"])
    m=Net(len(labels),False)
    m.load_state_dict(state["net"])
    export(m.eval(),labels,state["mean"],state["scale"],state["cut"],"turns/"+args.name)


if __name__=="__main__":
    p=argparse.ArgumentParser()
    p.add_argument("task",choices=["phrases","lexicon"])
    p.add_argument("name")
    p.add_argument("--news",action="store_true")
    p.add_argument("--extra",choices=("aligned","extended","live"))
    p.add_argument("--device",default="cpu")
    p.add_argument("--seed",default=312,type=int)
    p.add_argument("--epochs",type=int,default=48)
    p.add_argument("--threads",type=int,default=4)
    p.add_argument("--stress",action="store_true")
    p.add_argument("--recall",action="store_true")
    p.add_argument("--hard",type=int,default=0)
    p.add_argument("--aux",type=float,default=1.5)
    p.add_argument("--mirror",action="store_true")
    train(p.parse_args())
