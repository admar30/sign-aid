"""Fit and export the private connected phrase and fingerspelling research models."""
import argparse
import json
import struct
import hashlib
from collections import Counter,defaultdict
import string
import numpy as np
import torch
from torch import nn
from torch.nn import functional as F
from daily import CACHE, annotations

T,D,H=48,106,96
DILATIONS=(1,1,2,4,8)
LETTERS=string.ascii_uppercase
NEGATIVE=""
torch.set_num_threads(6)


def examples(spell):
    daily,fs=annotations()
    pose=np.load(CACHE/"daily-features.npz",allow_pickle=False)
    names=set(pose.files)
    result=defaultdict(list)
    def add(k,seq,text):
        seq=seq[(seq!=0).any(1)]
        if len(seq)<4:
            return
        x=np.linspace(0,len(seq)-1,T)
        lo=x.astype(int)
        w=(x-lo)[:,None]
        frames=((1-w)*seq[lo]+w*seq[np.minimum(lo+1,len(seq)-1)]).astype("f")
        result[daily[k][1]].append((k,frames,text))
    if spell:
        labels=[""]+list(LETTERS)
        for k,start,end,text,_ in fs:
            if k in names and 0<len(text)<=20 and all(c in LETTERS for c in text):
                add(k,pose[k][max(0,start-1):end+1],text)
        exclude={r[0] for r in fs}
        rng=np.random.default_rng(45)
        for split,count in [("train",700),("dev",90),("test",90)]:
            keys=[k for k,(_,s,_) in daily.items() if k in names and k not in exclude and s==split]
            for key in rng.choice(keys,count,replace=False):
                add(str(key),pose[key],NEGATIVE)
    else:
        counts=Counter(t for k,(t,s,_) in daily.items() if k in names and s=="train")
        labels=[""]+sorted(t for t,v in counts.items() if v>=10 and not {"sally","possum"}.intersection(t.split()))
        for key,(t,_,_) in daily.items():
            if key in names:
                add(key,pose[key],t if t in labels else NEGATIVE)
    for part in result:
        print(part,len(result[part]),sum(bool(t) for _,_,t in result[part]),"target clips")
    print("Labels",labels)
    print("Training counts",Counter("".join(t for _,_,t in result["train"])) if spell else Counter(t for _,_,t in result["train"]))
    return labels,result


class Net(nn.Module):
    def __init__(self,classes,spell):
        super().__init__()
        self.spell=spell
        self.layers=nn.ModuleList()
        for i,dilation in enumerate(DILATIONS):
            kernel=1 if i==0 else 3
            self.layers.append(nn.Sequential(nn.Conv1d(H if i else D,H,kernel,
                padding=dilation*(kernel//2),dilation=dilation,bias=False),nn.BatchNorm1d(H),
                nn.ReLU(),nn.Dropout(.18)))
        self.head=nn.Linear(H if spell else H*2,classes)

    def forward(self,x):
        x=x.transpose(1,2)
        for layer in self.layers:
            x=layer(x)
        if self.spell:
            return self.head(x.transpose(1,2))
        return self.head(torch.cat([x.mean(2),x.amax(2)],dim=1))


def augment(x):
    # Mirror horizontally, preserving anatomical ordering and reversing horizontal offsets.
    flipped=torch.rand(len(x))<.5
    for b in (0,49):
        x[flipped,:,b:b+44:2]*=-1
    x[flipped,:,100]*=-1
    x[flipped,:,105]*=-1
    x[flipped,:,:98]=torch.cat([x[flipped,:,49:98],x[flipped,:,:49]],2)
    x[flipped,:,98:100]=x[flipped,:,98:100].flip(2)
    # Sample smoothly shifted intervals to accommodate variable signing rate.
    grid=torch.linspace(0,T-1,T)[None,:]
    pos=(grid+torch.randn(len(x),1)*1.3+torch.randn(len(x),1)*torch.sin(grid*3.14159/(T-1))*1.8).clamp(0,T-1)
    low=pos.long()
    w=(pos-low).unsqueeze(-1)
    ids=torch.arange(len(x))[:,None]
    x=(1-w)*x[ids,low]+w*x[ids,(low+1).clamp(max=T-1)]
    x+=torch.randn_like(x)*.024
    return x


def decode(prob,labels,spell):
    if not spell:
        best=int(prob.argmax())
        return labels[best],float(prob[best])
    symbols=[]
    peaks=[]
    previous=0
    for p in prob:
        k=int(p.argmax())
        if k and k!=previous:
            symbols.append(labels[k])
            peaks.append(float(p[k]))
        elif k:
            peaks[-1]=max(peaks[-1],float(p[k]))
        previous=k
    return "".join(symbols), min(peaks,default=0.)


def report(truth,preds,cut):
    ok=[i for i,(t,p) in enumerate(preds) if t and p>=cut]
    hit=sum(truth[i]==preds[i][0] for i in ok)
    false=sum(not truth[i] for i in ok)
    return dict(threshold=cut,clips=len(truth),supported=sum(bool(t) for t in truth),
                correct=hit,wrong=len(ok)-hit,negative_accepted=false,declined=len(truth)-len(ok))


def export(model,labels,mean,scale,cut,name):
    path=CACHE/(name+".bin")
    with path.open("wb") as f:
        f.write(struct.pack(">4if",0x534c5401,int(model.spell),len(labels),H,cut))
        for label in labels:
            label=label.encode("ascii")
            f.write(struct.pack(">H",len(label))+label)
        def put(t):
            f.write(t.detach().contiguous().numpy().astype(">f4").tobytes())
        put(mean)
        put(scale)
        for layer in model.layers:
            conv,bn=layer[:2]
            factor=bn.weight/(bn.running_var+bn.eps).sqrt()
            put((conv.weight*factor[:,None,None]).transpose(1,2))
            put(bn.bias-factor*bn.running_mean)
        put(model.head.weight)
        put(model.head.bias)
    print(path.name,hashlib.sha256(path.read_bytes()).hexdigest())


def fit(name):
    torch.manual_seed(312)
    spell=name=="spell"
    lexical=name=="lexicon"
    labels,data=examples(spell or lexical)
    if lexical:
        counts=Counter(t for _,_,t in data["train"])
        labels=[""]+sorted(t for t,n in counts.items() if t and n>=4)
        for split,examples_for_split in data.items():
            data[split]=[(k,x,t if t in labels else "") for k,x,t in examples_for_split]
        print("Spelling vocabulary",len(labels)-1)
        torch.set_num_threads(3)
    net=Net(len(labels),spell)
    x=torch.from_numpy(np.stack([a for _,a,_ in data['train']]))
    truth=[t for _,_,t in data["train"]]
    mean=x.mean((0,1))
    scale=x.std((0,1)).clamp(min=.13).reciprocal()
    # The task-specific test clips stay out of threshold and checkpoint selection.
    def predict(split):
        net.eval()
        with torch.no_grad():
            a=torch.from_numpy(np.stack([a for _,a,_ in data[split]]))
            probs=torch.cat([net((b-mean)*scale).softmax(-1) for b in a.split(128)]).numpy()
        return [decode(p,labels,spell) for p in probs],probs
    if spell:
        y=torch.zeros((len(x),20),dtype=torch.long)
        for i,t in enumerate(truth):
            if t:
                y[i,:len(t)]=torch.tensor([labels.index(c) for c in t])
        lengths=torch.tensor(list(map(len,truth)))
        weights=torch.tensor([1. if t else .25 for t in truth])
    else:
        y=torch.tensor([labels.index(t) for t in truth])
        count=y.bincount()
        weights=1./count[y].float().sqrt()
        weights[y==0]*=1.6
    if spell:
        # Give the CTC optimiser a coarse alignment prior during warm-up. The archive
        # has word intervals only. These equally spaced anchors are not annotations.
        grid=(torch.arange(T)[None,:]+.5)*lengths[:,None]/T
        letter=y.gather(1,grid.long().clamp(max=19))
        anchors=torch.where((grid%1-.5).abs()<.26,letter,0)
        torch.set_num_threads(3)
    epochs=110 if spell else 60 if lexical else 42
    opt=torch.optim.AdamW(net.parameters(),lr=.002)
    sched=torch.optim.lr_scheduler.CosineAnnealingLR(opt,epochs,eta_min=.00012)
    best=-1e9
    for epoch in range(1,epochs+1):
        net.train()
        ix=torch.multinomial(weights,len(x) if (spell or lexical) else 6000,replacement=True)
        for ids in ix.split(80):
            logits=net((augment(x[ids])-mean)*scale)
            if spell:
                loss=F.ctc_loss(logits.log_softmax(-1).transpose(0,1),y[ids],
                                torch.full((len(ids),),T),lengths[ids],zero_infinity=True)
                prior=F.cross_entropy(logits.transpose(1,2),anchors[ids])
                loss=loss*min(1.,epoch/30)+prior*max(.15,3-epoch/18)
            else:
                loss=F.cross_entropy(logits,y[ids])
            opt.zero_grad()
            loss.backward()
            nn.utils.clip_grad_norm_(net.parameters(),5)
            opt.step()
        sched.step()
        if epoch%4==0 or epoch==epochs:
            pred,_=predict("dev")
            answers=[t for _,_,t in data["dev"]]
            trial=[report(answers,pred,p) for p in (.50,.60,.70,.75,.80,.85,.90,.925,.95,.975,.99,.995)]
            def quality(m):
                return m["correct"]-2*m["wrong"]-m["negative_accepted"]
            choice=max(trial,key=quality)
            print(epoch,round(float(loss.detach()),4),choice,flush=True)
            if quality(choice)>best or (spell and quality(choice)==best and choice["correct"]>=saved):
                best=quality(choice)
                saved=choice["correct"]
                cut=choice["threshold"]
                torch.save(net.state_dict(),CACHE/(name+".pt"))
    net.load_state_dict(torch.load(CACHE/(name+".pt"),weights_only=True))
    net.eval()
    export(net,labels,mean,scale,cut,name)
    for split in ["dev","test"]:
        pred,probs=predict(split)
        answers=[t for _,_,t in data[split]]
        stats=report(answers,pred,cut)
        print(split,stats)
        print("raw",report(answers,pred,0))
        print("by label",Counter(t for t,(v,s) in zip(answers,pred) if t==v and t and s>=cut))
        with (CACHE/(name+"-"+split+".raw")).open("wb") as f:
            for (_,seq,t),(v,s) in zip(data[split],pred):
                f.write(seq.astype(">f4").tobytes())
                f.write((t+"\n"+v+"\n").encode("ascii"))
                f.write(struct.pack(">f",s))


if __name__=="__main__":
    p=argparse.ArgumentParser()
    p.add_argument("task",choices=["spell","phrases","lexicon"])
    fit(p.parse_args().task)
