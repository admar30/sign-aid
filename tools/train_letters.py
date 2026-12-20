"""Train and audit an open A-Z decoder separately from the reviewable word list."""
import argparse
import string
import time

import numpy as np
import torch
import torch.nn.functional as F
from torch import nn

from train_connected import Net, T, decode, export, report
from train_turns import OUT, dataset, distort

ALPHABET=[""]+list(string.ascii_uppercase)


def distance(a,b):
    row=list(range(len(b)+1))
    for i,u in enumerate(a):
        new=[i+1]
        for j,v in enumerate(b):
            new.append(min(row[j]+int(u!=v),new[-1]+1,row[j+1]+1))
        row=new
    return row[-1]


def errors(text,pred):
    attempts=[(t,s) for t,(s,_) in zip(text,pred) if t]
    return (sum(t==s for t,s in attempts),sum(distance(t,s) for t,s in attempts),
            sum(len(t) for t,s in attempts))


def train(args):
    torch.set_num_threads(args.threads)
    torch.manual_seed(args.seed)
    device=args.device
    sources=["daily","news"] if args.news else ["daily"]
    a,_,text,_=dataset("lexicon","train",sources,args.extra)
    val,_,gold,_=dataset("lexicon","dev",sources)
    lengths=torch.tensor([len(s) for s in text])
    y=torch.zeros((len(a),20),dtype=torch.long)
    for i,s in enumerate(text):
        y[i,:len(s)]=torch.tensor([ALPHABET.index(c) for c in s])
    x=torch.from_numpy(a).to(device)
    mean=x.mean((0,1))
    scale=x.std((0,1)).clamp(min=.1).reciprocal()
    dev=(torch.from_numpy(val).to(device)-mean)*scale
    # Soft timing hints early in fitting. CTC can move letters and insert blanks.
    grid=(torch.arange(T)[None,:]+.5)*lengths[:,None]/T
    letter=y.gather(1,grid.long().clamp(max=19))
    anchors=torch.where((grid%1-.5).abs()<.38,letter,0).to(device)
    y=y.to(device)
    net=Net(len(ALPHABET),True).to(device)
    opt=torch.optim.AdamW(net.parameters(),lr=.002,weight_decay=.008)
    sched=torch.optim.lr_scheduler.CosineAnnealingLR(opt,args.epochs,eta_min=.0001)
    print(args,len(x),len(dev),flush=True)
    best=-float("inf")
    start=time.perf_counter()
    pos=torch.where(lengths>0)[0]
    neg=torch.where(lengths==0)[0]
    for epoch in range(1,args.epochs+1):
        net.train()
        # Go through every annotated spelling on every pass. Rotate comparison clips.
        negatives=torch.tensor_split(neg,5)[(epoch-1)%5]
        use=torch.cat([pos,negatives])
        order=use[torch.randperm(len(use))]
        for ids in order.split(80):
            batch=distort(x[ids],args.mirror)
            logits=net((batch-mean)*scale)
            prior=F.cross_entropy(logits.transpose(1,2),anchors[ids])
            # Average adjacent training frames to reduce repeated blank predictions.
            # Decoding continues at full resolution in both Python and Android.
            pooled=logits.reshape(len(ids),T//args.stride,args.stride,-1).mean(2)
            ctc=F.ctc_loss(pooled.log_softmax(-1).transpose(0,1),y[ids],
                           torch.full((len(ids),),T//args.stride),lengths[ids],zero_infinity=True,reduction="none")
            # Normalise empty sequences too, to avoid a bias toward predicting blanks.
            loss=(ctc/lengths[ids].clamp(min=3).to(device)).mean()*min(1.,epoch/25)
            loss=loss+prior*max(.08,2.8-epoch/16)
            opt.zero_grad(set_to_none=True)
            loss.backward()
            nn.utils.clip_grad_norm_(net.parameters(),4)
            opt.step()
        sched.step()
        if epoch%5==0 or epoch==args.epochs:
            net.eval()
            with torch.no_grad():
                pred=[decode(p,ALPHABET,True) for p in net(dev).softmax(-1).cpu().numpy()]
            exact,err,total=errors(gold,pred)
            trials=[report(gold,pred,cut) for cut in np.linspace(.35,1.,131)]
            pick=max(trials,key=lambda m:m["correct"]-6*m["wrong"]-2*m["negative_accepted"])
            score=exact-err/10
            print(epoch,round(time.perf_counter()-start,1),"exact",exact,"errors",err,total,"gate",pick,flush=True)
            if score>best:
                best=score
                state=dict(net={k:v.detach().cpu().clone() for k,v in net.state_dict().items()},
                           mean=mean.cpu(),scale=scale.cpu(),cut=float(pick["threshold"]),epoch=epoch)
                torch.save(state,OUT/(args.name+".pt"))
    print("best epoch",state["epoch"],state["cut"])
    m=Net(len(ALPHABET),True)
    m.load_state_dict(state["net"])
    export(m.eval(),ALPHABET,state["mean"],state["scale"],state["cut"],"turns/"+args.name)


if __name__=="__main__":
    p=argparse.ArgumentParser()
    p.add_argument("name")
    p.add_argument("--news",action="store_true")
    p.add_argument("--extra",choices=("aligned","extended"))
    p.add_argument("--device",default="cpu")
    p.add_argument("--seed",default=312,type=int)
    p.add_argument("--epochs",type=int,default=110)
    p.add_argument("--threads",type=int,default=3)
    p.add_argument("--stride",type=int,choices=(1,2),default=2)
    p.add_argument("--mirror",action="store_true")
    train(p.parse_args())
