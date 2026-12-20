"""Learn and export a temporal classifier. Validation IDs never participate in training."""
import argparse
import struct
import time
from pathlib import Path

import numpy as np
import torch
from torch import nn
from torch.nn import functional as F

from prepare import labels

ROOT = Path(__file__).resolve().parents[1]
RECORD = np.dtype([("id", "<i4"), ("X", "<f4", (16,128))])
X_COORDS = [*range(0,44,2),57,59,61]
REFLECT = torch.ones(128)
REFLECT[X_COORDS + [64+i for i in X_COORDS]] = -1


def articulation(x):
    """Second stream. Retain the fingertips and replace intermediate positions with bone vectors.

    The other stream still sees every original coordinate. Mirroring is unchanged.
    """
    p=x.reshape(-1,16,2,64)
    out=p.clone()
    fingers=p[...,4:44].reshape(-1,16,2,5,4,2)
    dst=out[...,4:44].reshape_as(fingers)
    dst[...,1:3,:]=fingers[...,1:3,:]-fingers[...,:2,:]
    # The two wrists relative to one another and two-frame fingertip displacement.
    out[...,2:4]=p[...,:2]-p.flip(2)[...,:2]
    out[...,59:61]=0
    out[:,1:-1,:,59:61]=(p[:,2:,:,18:20]-p[:,:-2,:,18:20]).clamp(-2,2)
    return out.reshape_as(x)


def mirror(x):
    return torch.cat((x[...,64:],x[...,:64]),dim=-1) * REFLECT.to(x.device)


def load(folder, count, dev, streaming=False):
    train, valid = labels(folder)
    vocab = list(dict.fromkeys(train.values()))[:count]
    select = {word:j for j,word in enumerate(vocab)}
    records = np.fromfile(folder/"all.features",dtype=RECORD,count=len(train) if streaming else -1)
    where = {int(k):j for j,k in enumerate(records["id"])}
    if len(where) != len(records):
        raise ValueError("Duplicate pose ID")
    ids = np.array([where[int(k)] for k,v in train.items() if v in select]).reshape(count,12)
    if [select[v] for v in train.values() if v in select] != np.arange(count).repeat(12).tolist():
        raise ValueError("Unordered labels")
    if not dev:
        expected=train if streaming else train|valid
        if count!=3215 or len(records)!=len(expected) or set(where)!=set(map(int, expected)):
            raise ValueError("Full final fit requires all official data")
        tr = ids.flatten()
        probe = np.empty(0,dtype=int) if streaming else np.array([where[int(k)] for k in valid])
        y = np.array([select[v] for v in valid.values()])
        n=count
    else:
        n = count - max(1,count//10)
        tr=ids[:n,:11].flatten()
        probe=np.concatenate((ids[:n,-1],ids[n:].flatten()))
        y=np.concatenate((np.arange(n),np.full((count-n)*12,-1)))
        vocab=vocab[:n]
    if np.intersect1d(tr,probe).size:
        raise ValueError("Evaluation overlaps training")
    xs=torch.from_numpy(records["X"][tr].copy())
    ys=torch.arange(n).repeat_interleave(11 if dev else 12)
    usable=xs.abs().sum((1,2))>0
    counts=torch.bincount(ys[usable],minlength=n)
    print("Usable minimum",int(counts.min()),"lower support",
          [(vocab[j],int(counts[j])) for j in range(n) if counts[j]<8],flush=True)
    if counts.min()<3:
        raise ValueError("Insufficient usable examples for a class")
    print(len(vocab),"classes",int(usable.sum()),"usable of",len(tr),"train.",len(y),"probe.",flush=True)
    return xs[usable],ys[usable],torch.from_numpy(records["X"][probe].copy()),torch.from_numpy(y),vocab


class Block(nn.Module):
    def __init__(self, inp, out, k):
        super().__init__()
        self.k=k
        self.linear=nn.Linear(inp*k,out,bias=False)
        self.norm=nn.BatchNorm1d(out)

    def forward(self,x):
        if self.k==3:
            x=F.pad(x,(0,0,1,1))
            x=x.unfold(1,3,1).transpose(-1,-2).flatten(-2)
        shape=x.shape[:-1]
        return self.norm(self.linear(x.flatten(0,-2))).view(*shape,-1)

    def folded(self):
        w=self.linear.weight.detach()
        bn=self.norm
        scale=bn.weight.detach()/torch.sqrt(bn.running_var+bn.eps)
        return w*scale[:,None],bn.bias.detach()-bn.running_mean*scale


class Model(nn.Module):
    def __init__(self,n,hidden=128,embedding=256):
        super().__init__()
        self.layers=nn.ModuleList([Block(128,hidden,1),Block(hidden,hidden,3),
                                  Block(hidden,hidden,3),Block(hidden*4,embedding,1)])
        self.head=nn.Parameter(torch.randn(n,embedding)*.055)
        self.drop=nn.Dropout(.25)
        self.register_buffer("centre",torch.zeros(128))
        self.register_buffer("scale",torch.ones(128))

    def forward(self,x):
        x=(x-self.centre)*self.scale
        for layer in self.layers[:3]:
            x=F.relu(layer(x))
        p=torch.cat([x.mean(1),x.amax(1),x[:,:8].mean(1),x[:,8:].mean(1)],1)
        feat=self.layers[-1](self.drop(p))
        return F.linear(F.normalize(feat),F.normalize(self.head))


def augment(x):
    # Random time offsets and stretches approximate variable signing speed and missed frames.
    b=len(x)
    t=torch.arange(16,device=x.device)[None,:]
    t=(t-7.5)*(1+.11*torch.randn(b,1,device=x.device))+7.5+.65*torch.randn(b,1,device=x.device)
    t=(t+torch.randn_like(t)*.16).clamp(0,15)
    a=t.long()
    idx=torch.arange(b,device=x.device)[:,None]
    x=torch.lerp(x[idx,a],x[idx,(a+1).clamp_max(15)],(t-a)[...,None])
    x=x*(1+.045*torch.randn(b,1,128,device=x.device))
    x=x+torch.randn_like(x)*.018
    return x


@torch.no_grad()
def predict(model,x):
    model.eval()
    out=[]
    for chunk in x.split(256):
        out.append((model(chunk)+model(mirror(chunk)))*.5)
    logits=torch.cat(out)
    logits[x.abs().sum((1,2))==0]=-2
    return logits.cpu()


def report(logits, truth, cutoff, gap):
    values,idx=logits.topk(5)
    good=truth>=0
    correct=(idx[:,0]==truth) & (values[:,0]>-1)
    accepted=(values[:,0]>=cutoff) & (values[:,0]-values[:,1]>=gap)
    return {"supported":int(good.sum()),"rank1":int(correct.sum()),
            "rank3":int(((idx[:,:3]==truth[:,None]).any(1)&(values[:,0]>-1)).sum()),
            "correct":int((correct&accepted).sum()),"wrong":int((good&~correct&accepted).sum()),
            "declined":int((good&~accepted).sum()),"other":int((~good).sum()),
            "false":int((~good&accepted).sum())}


def export(model, vocab, path, cutoff, margin):
    params=[model.centre,model.scale]
    for block in model.layers:
        params.extend(block.folded())
    params.append(F.normalize(model.head.detach()))
    with path.open("wb") as f:
        f.write(struct.pack(">4i2f",0x53414e01,len(vocab),model.layers[0].linear.out_features,
                            model.head.shape[1],cutoff,margin))
        for v in vocab:
            raw=v.capitalize().encode("ascii")
            f.write(struct.pack(">H",len(raw))+raw)
        for param in params:
            f.write(param.detach().cpu().numpy().astype(">f4").tobytes())


def main():
    parser=argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--folder",type=Path,default=ROOT/".local")
    parser.add_argument("--articulation",action="store_true",help="Fit the complementary hand-geometry model")
    parser.add_argument("--dev",type=int,help="Use this many training classes, reserving 10 percent for rejection tests")
    parser.add_argument("--stream",action="store_true",help="Begin once all train IDs are encoded, wait for validation after fit")
    parser.add_argument("--epochs",type=int,default=42)
    parser.add_argument("--threads",type=int,default=6)
    parser.add_argument("--seed",type=int,default=48)
    parser.add_argument("--name",default="catalogue")
    parser.add_argument("--hidden",type=int,default=128)
    parser.add_argument("--batch",type=int,default=192)
    parser.add_argument("--cutoff",type=float,default=.54)
    parser.add_argument("--gap",type=float,default=.045)
    args=parser.parse_args()
    torch.manual_seed(args.seed)
    torch.set_num_threads(args.threads)
    start=time.time()
    folder=args.folder
    if args.stream and args.dev:
        parser.error("Streaming is only for the full training partition")
    x,y,probe,truth,vocab=load(folder,args.dev or 3215,args.dev is not None,args.stream)
    if args.articulation:
        if args.stream or args.name=="catalogue":
            parser.error("Use a separate --name and complete feature cache for the second model")
        x=articulation(x)
        probe=articulation(probe)
    device="cuda" if torch.cuda.is_available() else "cpu"
    model=Model(len(vocab),args.hidden).to(device)
    x=x.to(device); y=y.to(device); probe=probe.to(device)
    flip=mirror(x)
    model.centre.copy_((x.mean((0,1))+flip.mean((0,1)))*.5)
    model.scale.copy_(((x-model.centre).square().mean((0,1))*.5+
                       (flip-model.centre).square().mean((0,1))*.5).clamp_min(.025).rsqrt())
    opt=torch.optim.AdamW(model.parameters(),lr=.003,weight_decay=.02)
    batches=len(x)//args.batch
    schedule=torch.optim.lr_scheduler.OneCycleLR(opt,max_lr=.003,epochs=args.epochs,
                    steps_per_epoch=batches,pct_start=.12,cycle_momentum=False)
    for epoch in range(1,args.epochs+1):
        model.train()
        total=0
        order=torch.randperm(len(x),device=device)[:batches*args.batch]
        for ids in order.split(args.batch):
            target=y[ids]
            data=torch.where(torch.rand(len(ids),1,1,device=device)<.5,x[ids],flip[ids])
            scores=model(augment(data))
            total+=(scores.argmax(1)==target).sum().item()
            scores=scores.scatter_add(1,target[:,None],scores.new_full((len(ids),1),-.08))
            loss=F.cross_entropy(scores*32,target)
            opt.zero_grad(set_to_none=True)
            loss.backward()
            opt.step()
            schedule.step()
        print(f"{epoch:2d} / {args.epochs}  {time.time()-start:.1f}s  train top1 {total/len(order):.3f}",flush=True)
        if epoch%10==0:
            torch.save(model.state_dict(),folder/(args.name+".pt"))
            if args.dev:
                print(report(predict(model,probe),truth,args.cutoff,args.gap),flush=True)
    model.eval()
    export(model,vocab,folder/(args.name+".san"),args.cutoff,args.gap)
    if args.stream:
        deadline=time.monotonic()+1800
        while (folder/"all.features").stat().st_size<45010*RECORD.itemsize:
            if time.monotonic()>deadline:
                raise TimeoutError("Validation records unavailable")
            time.sleep(3)
        _,_,probe,truth,classes=load(folder,3215,False)
        if vocab!=classes:
            raise ValueError("Vocabulary changed during training")
        probe=probe.to(device)
    logits=predict(model,probe)
    values,idx=logits.topk(5)
    np.savez(folder/(args.name+".npz"),scores=values.numpy(),indices=idx.numpy(),truth=truth.numpy())
    print(report(logits,truth,args.cutoff,args.gap),flush=True)


if __name__=="__main__":
    main()
