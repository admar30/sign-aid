"""Fit class references using training IDs only. Compare scoring methods on validation."""
import argparse
import struct
from pathlib import Path
import numpy as np
import torch
from torch.nn import functional as F
from train import RECORD, articulation, labels, mirror

ROOT=Path(__file__).resolve().parents[1]


class Stream:
    """Read the actual folded weights used by Android without loading a pickle."""
    def __init__(self,path):
        with path.open("rb") as f:
            version,n,h,d,self.cut,self.gap=struct.unpack(">4i2f",f.read(24))
            if version!=0x53414e01 or n!=3215 or h!=192 or d!=256:
                raise ValueError("Unexpected base model")
            self.words=[f.read(struct.unpack(">H",f.read(2))[0]).decode("ascii") for _ in range(n)]
            def read(*shape):
                a=np.fromfile(f,dtype=">f4",count=np.prod(shape)).reshape(shape)
                return torch.from_numpy(a.astype(np.float32))
            self.mean=read(128)
            self.scale=read(128)
            self.blocks=[(read(a,b), read(a)) for a,b in [(h,128),(h,h*3),(h,h*3),(d,h*4)]]
            self.head=read(n,d)
            if f.read(1):
                raise ValueError("Trailing model contents")

    def features(self,x):
        x=(x-self.mean)*self.scale
        for layer,(w,b) in enumerate(self.blocks[:-1]):
            if layer:
                x=F.pad(x,(0,0,1,1)).unfold(1,3,1).transpose(-1,-2).flatten(-2)
            x=F.relu(F.linear(x,w,b))
        p=torch.cat([x.mean(1),x.amax(1),x[:,:8].mean(1),x[:,8:].mean(1)],1)
        return F.normalize(F.linear(p,*self.blocks[-1]))

    def encode(self,x,joints):
        out=[]
        for batch in x.split(256):
            if joints:
                batch=articulation(batch)
            out.append((self.features(batch)+self.features(mirror(batch)))*.5)
        result=torch.cat(out)
        result[x.abs().sum((1,2))==0]=0
        return result


def features(folder,model,joints=False):
    train,valid=labels(folder)
    data=np.memmap(folder/"all.features",mode="r",dtype=RECORD)
    where={int(k):j for j,k in enumerate(data["id"])}
    if len(where)!=len(data) or set(where)!=set(map(int,train|valid)):
        raise ValueError("The training and validation feature file is incomplete")
    vocab=[w.capitalize() for w in dict.fromkeys(train.values())]
    if model.words!=vocab:
        raise ValueError("Mismatched output order")
    index={v:i for i,v in enumerate(vocab)}
    def get(split):
        x=torch.from_numpy(data["X"][[where[int(k)] for k in split]].copy())
        y=torch.tensor([index[v.capitalize()] for v in split.values()])
        return model.encode(x,joints),y
    raw,y=get(train)
    centres=torch.zeros_like(model.head).index_add_(0,y,raw)
    centres=F.normalize(centres)
    if (centres.norm(dim=1)<.9).any():
        raise ValueError("Empty class in training")
    probe,truth=get(valid)
    return raw,y,centres,probe,truth


def report(scores,truth,cut=.6,gap=.10):
    vals,ids=scores.topk(3)
    first=(ids[:,0]==truth)&(vals[:,0]>0)
    show=(vals[:,0]>=cut)&(vals[:,0]-vals[:,1]>=gap)
    good=int((show&first).sum())
    err=int((show&~first).sum())
    print("first",int(first.sum()),"correct",good,"wrong",err,"declined",len(truth)-good-err,
          "precision",round(good/max(1,good+err),4),flush=True)


if __name__=="__main__":
    p=argparse.ArgumentParser(description=__doc__)
    p.add_argument("--folder",type=Path,default=ROOT/".local/new")
    p.add_argument("--stream",choices=["catalogue","joints"],default="catalogue")
    args=p.parse_args()
    torch.set_num_threads(4)
    folder=args.folder
    m=Stream(folder/(args.stream+".san"))
    x,y,c,z,t=features(folder,m,args.stream=="joints")
    np.savez(folder/(args.stream+"-latent.npz"),x=x.numpy(),y=y.numpy(),c=c.numpy(),
             z=z.numpy(),t=t.numpy(),w=m.head.numpy())
    for f in (0,.25,.50,.75,1.):
        print("reference share",f)
        report(z@F.normalize(m.head*(1-f)+f*c).T,t)
