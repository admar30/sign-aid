"""Measure the actual exported model with CPU float32 before Java replay."""
import numpy as np
import torch
from audit_turns import read_model
from train_live import load, OUT, CUT, LABELS


def check():
    torch.set_num_threads(4)
    x,y,domain=load("test",set())
    labels,cuts,predict=read_model(OUT/"live.bin","live")
    if labels!=LABELS or any(abs(c-CUT)>1e-6 for c in cuts.values()):
        raise ValueError("Incorrect route metadata")
    p=torch.cat([predict(z) for z in x.split(256)])
    peak,win=p.max(1)
    use=peak>=CUT
    for i,name in enumerate(["connected","individual","spelling"]):
        mask=y==i
        print(name,"total",int(mask.sum()),"routed",int((use&mask).sum()),"correct",int((use&mask&(win==y)).sum()))
    print("total",len(x),"routed",int(use.sum()),"correct",int((use&(win==y)).sum()))
    # Validate probabilities on a deterministic sample including ambiguous turns.
    with (OUT/"live-parity.raw").open("wb") as f:
        for i in torch.linspace(0,len(x)-1,512).long():
            f.write(x[i].numpy().astype(">f4").tobytes())
            f.write(p[i].numpy().astype(">f4").tobytes())


if __name__=="__main__":
    check()
