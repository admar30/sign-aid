"""Check export thresholds against timing variations on development clips only."""
import argparse
import struct

import numpy as np
import torch

from audit_turns import OUT, dataset, read_model
from train_turns import robust_cut,views


def calibrate(task,name):
    path=OUT/(name+".bin")
    labels,_,net=read_model(path,task)
    x,y,_,ds=dataset(task,"dev",["daily","news"])
    probs=[torch.cat([net(b) for b in v.split(128)]).numpy() for v in views(torch.from_numpy(x))]
    win=np.argmax(probs,axis=2)
    conf=np.max(probs,axis=2)
    base=robust_cut(y,probs)
    cuts=np.full(len(labels),base,dtype="f")
    if task=="phrases":
        # A confident error on one expression need not block every other expression.
        # Keep the global rule for sparse labels. Never count synthetic variants
        # as separate examples for the evidence requirement.
        for i in range(1,len(labels)):
            masked=[np.where((p.argmax(1)==i)[:,None],p,0) for p in probs]
            lower=max(.93,robust_cut(y,masked))
            if ((win[0]==i)&(y==i)&(conf[0]>=lower)).sum()>=2:
                cuts[i]=min(lower,base)
    accepted=(win>0)&(conf>=cuts[win])
    if (accepted & (win!=y)).any():
        raise ValueError("Cannot separate a wrong prediction")
    print(task,name,"base",base,"exceptions",[(t,float(c)) for t,c in zip(labels,cuts) if c!=cuts[0]])
    print("correct",accepted.sum(1),"different labels",len(set(win[0][accepted[0]])))
    for src in ("daily","news"):
        print(src,"correct",accepted[0,ds==src].sum())
    data=bytearray(path.read_bytes())
    struct.pack_into(">f",data,16,base)
    if (cuts!=cuts[0]).any():
        struct.pack_into(">I",data,0,0x534c5402)
        data.extend(cuts.astype(">f4").tobytes())
    (OUT/(name+"-safe.bin")).write_bytes(data)


if __name__=="__main__":
    p=argparse.ArgumentParser()
    p.add_argument("task",choices=("phrases","lexicon"))
    p.add_argument("name")
    args=p.parse_args()
    torch.set_num_threads(3)
    calibrate(args.task,args.name)
