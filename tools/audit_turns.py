"""Evaluate the exact exported Android weights on predeclared partitions and write Java replays."""
import argparse
from collections import Counter
import hashlib
import json
import shutil
import struct

import numpy as np
import torch
import torch.nn.functional as F

from daily import CACHE
from train_connected import D,H,DILATIONS,decode,report
from train_letters import errors,ALPHABET
from train_turns import OUT,dataset,vocabulary
from turns import get


def read_model(path,task):
    with path.open("rb") as f:
        magic,ctc,num,width,cut=struct.unpack(">4if",f.read(20))
        if magic not in (0x534c5401,0x534c5402) or ctc!=int(task=="spell") or width!=H or (magic==0x534c5402 and ctc):
            raise ValueError("Model header")
        labels=[f.read(int.from_bytes(f.read(2),"big")).decode("ascii") for _ in range(num)]
        if labels!=(ALPHABET if ctc else ["","sign","spell"] if task=="live" else vocabulary(task)):
            raise ValueError("Output vocabulary changed")
        def tensor(*shape):
            raw=f.read(4*int(np.prod(shape)))
            return torch.from_numpy(np.frombuffer(raw,">f4").astype("f").reshape(shape))
        mean,scale=tensor(D),tensor(D)
        layers=[]
        for i,d in enumerate(DILATIONS):
            weights=tensor(H,3 if i else 1,H if i else D).transpose(1,2).contiguous()
            layers.append((weights,tensor(H),d))
        head=tensor(num,H if ctc else 2*H)
        bias=tensor(num)
        cuts=tensor(num).numpy() if magic==0x534c5402 else np.full(num,cut)
        if not np.all((cuts>0)&(cuts<=1)) or cuts[0]!=cut:
            raise ValueError("Invalid cutoffs")
        if f.read(1):
            raise ValueError("Unexpected trailing bytes")
    def predict(x):
        x=((x-mean)*scale).transpose(1,2)
        for i,(w,b,d) in enumerate(layers):
            x=F.conv1d(x,w,b,dilation=d,padding=d if i else 0).relu()
        x=x.transpose(1,2) if ctc else torch.cat((x.mean(2),x.amax(2)),1)
        return F.linear(x,head,bias).softmax(-1)
    return labels,dict(zip(labels,map(float,cuts))),predict


def assess(path,task,source,part,replay=None,extra=None):
    labels,cut,predict=read_model(path,task)
    data,y,strings,_=dataset("phrases" if task=="phrases" else "lexicon",part,[source])
    gold=strings if task=="spell" else [labels[i] for i in y]
    pred=[]
    for x in torch.from_numpy(data).split(192):
        pred.extend(decode(p,labels,task=="spell") for p in predict(x).numpy())
    approved=[(s,p) if p>=cut.get(s,cut[""]) else ("",0.) for s,p in pred]
    score=report(gold,approved,0.)
    score["threshold"]=cut[""]
    score["exceptions"]={s:p for s,p in cut.items() if p!=cut[""]}
    score["raw"]=report(gold,pred,0.)
    score["hits"]=dict(Counter(t for t,(s,p) in zip(gold,approved) if s and t==s))
    if task=="spell":
        score["exact_edits_characters"]=errors(gold,pred)
        seen={t for src in ("daily","news") for _,t,_ in get(src,"spell","train")[1] if t}
        if extra:
            seen.update(t for _,t,_ in get(extra,"spell","train")[1] if t)
        unseen=[(t,s) for t,(s,_) in zip(gold,pred) if t and t not in seen]
        score["unseen_exact_total"]=[sum(t==s for t,s in unseen),len(unseen)]
    if replay:
        with replay.open("wb") as f:
            for seq,t,(s,p) in zip(data,gold,pred):
                f.write(seq.astype(">f4").tobytes())
                f.write((t+"\n"+s+"\n").encode("ascii"))
                f.write(struct.pack(">f",p))
    print(path.stem,source,part,score,flush=True)
    return score


def check_split(sources,task):
    known=set()
    fingerprints=set()
    for part in ("train","dev","test"):
        keys=set()
        hashes=set()
        for source in sources:
            a,rows=get(source,task,part)
            keys.update((source,k) for k,_,_ in rows)
            hashes.update(hashlib.sha256(x).digest() for x in a)
        if keys & known or hashes & fingerprints:
            raise ValueError("Cross-split clip or sequence in "+task)
        known.update(keys)
        fingerprints.update(hashes)


if __name__=="__main__":
    p=argparse.ArgumentParser()
    p.add_argument("phrases")
    p.add_argument("lexicon")
    p.add_argument("spell")
    p.add_argument("--baseline",action="store_true",help="Replay the local 0.4 exports on the corrected tracks")
    p.add_argument("--dev-only",action="store_true")
    args=p.parse_args()
    torch.set_num_threads(4)
    sources=["daily","news"]
    dest=OUT/"release"
    dest.mkdir(exist_ok=True)
    scores={}
    for task in ("phrases","spell"):
        check_split(sources,task)
    for task in ("phrases","lexicon","spell"):
        path=OUT/(getattr(args,task)+".bin")
        shutil.copyfile(path,dest/(task+".bin"))
        scores[task]={"sha256":hashlib.sha256(path.read_bytes()).hexdigest()}
        for src in sources:
            for part in ["dev"] if args.dev_only else ["dev","test"]:
                split=src+"-"+part
                replay=dest/(task+"-"+split+".raw")
                scores[task][split]=assess(path,task,src,part,replay)
                if args.baseline:
                    scores[task]["old-"+split]=assess(CACHE/(task+".bin"),task,src,part)
    (dest/"scores.json").write_text(json.dumps(scores,indent=2))
