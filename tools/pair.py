"""Combine the two encoders, blending each learned classifier with its training centroids."""
import argparse
import struct
from pathlib import Path
import numpy as np
from refine import Stream, ROOT

N=3215
D=256


def head(data, fraction):
    w=(1-fraction)*data["w"]+fraction*data["c"]
    return w/np.maximum(np.linalg.norm(w,axis=1,keepdims=True),1e-9)


def combine(folder, fraction, cutoff, gap, write=False):
    parts=[]
    scores=[]
    labels=None
    truth=None
    ambiguity=np.zeros(N,dtype=np.float32)
    for i,name in enumerate(("catalogue","joints")):
        model=folder/(name+".san")
        words=Stream(model).words
        data=np.load(folder/(name+"-latent.npz"))
        if labels is not None and (labels!=words or not np.array_equal(truth,data["t"])):
            raise ValueError("Model ordering mismatch")
        labels=words
        truth=data["t"]
        w=head(data,fraction)
        if write:
            centres=data["c"]
            cosine=centres@centres.T
            np.fill_diagonal(cosine,-1)
            ambiguity+=cosine.max(axis=1)*.5
        scores.append(data["z"]@w.T)
        if write:
            body=model.read_bytes()
            header=struct.pack(">4i2f",0x53414e02 if i==0 else 0x53414e01,N,192,D,cutoff,gap)
            parts.append(header+body[24:-N*D*4]+w.astype(">f4").tobytes())
    mean=(scores[0]+scores[1])*.5
    ids=np.argpartition(-mean,3,axis=1)[:,:3]
    rows=np.arange(len(truth))[:,None]
    ids=ids[rows,(-mean[rows,ids]).argsort(1)]
    ranked=mean[rows,ids]
    ranked[ranked[:,0]==0]=-2
    if write:
        leads=np.maximum(.055,gap+.14*(ambiguity-.68)).astype(">f4")
        (folder/"pair.san").write_bytes(b"".join(parts)+leads.tobytes())
        np.savez(folder/"pair.npz",scores=ranked,indices=ids,truth=truth,leads=leads)
    return ranked,ids,truth


def measure(ranked,ids,truth,cutoff,gap):
    shown=(ranked[:,0]>=cutoff)&((ranked[:,0]-ranked[:,1])>=gap)
    correct=(ids[:,0]==truth)&(ranked[:,0]>0)
    good=int((shown&correct).sum())
    err=int((shown&~correct).sum())
    print(f"floor {cutoff:.3f} lead {gap:.3f} first {correct.sum()} correct {good} wrong {err} declined {len(ids)-good-err} precision {good/max(good+err,1):.4f}")


if __name__=="__main__":
    p=argparse.ArgumentParser(description=__doc__)
    p.add_argument("--folder",type=Path,default=ROOT/".local/new")
    p.add_argument("--share",type=float,default=.35)
    p.add_argument("--cutoff",type=float,default=.58)
    p.add_argument("--gap",type=float,default=.103)
    p.add_argument("--explore",action="store_true")
    args=p.parse_args()
    if args.explore:
        for share in (0,.2,.35,.5,.75):
            print("Train-reference share",share)
            a,b,c=combine(args.folder,share,0,0)
            for floor,lead in [(.60,.10),(.59,.09),(.59,.08),(.60,.075),(.61,.07),(.58,.08),(.575,.085)]:
                measure(a,b,c,floor,lead)
    else:
        a,b,c=combine(args.folder,args.share,args.cutoff,args.gap,True)
        leads=np.load(args.folder/"pair.npz")["leads"]
        print("Lead range",float(leads.min()),float(leads.max()))
        mask=(a[:,0]>=args.cutoff)&(a[:,0]-a[:,1]>=leads[b[:,0]])
        print("Correct",int(((b[:,0]==c)&mask).sum()),"wrong",int(((b[:,0]!=c)&mask).sum()),
              "declined",int((~mask).sum()))
