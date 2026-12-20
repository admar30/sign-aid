"""Build train-only auxiliary records. Keep evaluation on the frozen 0.5 partitions."""
from collections import Counter,defaultdict
import hashlib
import json
import re
import numpy as np

from banz_clips import BASE,date
from daily import CACHE,rows,news_annotations,annotations
from turns import get,OUT,sample

RATE=30000/1001


def intervals():
    groups=defaultdict(list)
    for item in json.loads((CACHE/"b-rec6.json").read_text(encoding="utf8")):
        if item["sign_language_type"]!="Auslan":
            continue
        day=date(item["video_name"])
        text=item["fingerspelling"]
        if day and re.fullmatch("[A-Z]{1,16}",text):
            start,end=item["time_interval"]
            groups[day].append((round(start*RATE),round(end*RATE),text))
    return groups


def match_news():
    # BANZ times are seconds from broadcast start. The earlier News pose clips
    # use their own clock, approximately 29.97 frames/s, not BANZ's video FPS.
    train={k for k,_,_ in get("news","phrases","train")[1]}
    labels,_=news_annotations()
    by_day=defaultdict(list)
    held=defaultdict(list)
    blocked=set()
    for r in list(rows(CACHE/"an6.xlsx"))[1:]:
        k=r[7].removesuffix("_signer")
        start,end=int(float(r[3])),int(float(r[4]))
        if k in train and r[8]=="train" and labels[k][0]==r[2].lower().strip(" .!?"):
            by_day[r[1]].append((start,end,k))
        else:
            held[r[1]].append((start,end))
    raw=np.load(CACHE/"news-features.npz",allow_pickle=False)
    picked=defaultdict(list)
    for day,events in intervals().items():
        if day not in by_day:continue
        for begin,end,text in events:
            # Avoid a negative training label for a clip overlapping any spelling.
            options=[]
            for s,e,k in by_day[day]:
                if s<end and e>begin:
                    blocked.add(k)
                if s<=begin and end<=e:
                    options.append((s,e,k))
            if len(options)!=1 or any(s<end+2 and e>begin-2 for s,e in held[day]):
                continue
            s,e,k=options[0]
            if end-begin<4:continue
            picked[k].append((begin-s,end-s,text,e-s))
    for k,events in picked.items():
        x=raw[k]
        for start,end,text,length in events:
            if abs(len(x)-length)>3:continue
            y=sample(x[max(0,start-1):end+1])
            if y.any():
                yield (k+"@"+str(start),y,text,"timed")
    (OUT/"skip-negative.json").write_text(json.dumps(sorted(blocked)))


def isolated():
    x=np.load(OUT/"isolated.npy")
    rows=json.loads((OUT/"isolated.json").read_text())
    for (k,t),seq in zip(rows,x,strict=True):
        yield "mm-"+k,seq,t,"isolated"


def spotted():
    # A gloss occurrence is a sign, not necessarily a spelled word. Do not train
    # it as fingerspelling. Use distinct gloss segments as phrase distractors.
    train={k for k,_,_ in get("daily","phrases","train")[1]}
    _,fs=annotations()
    avoid=defaultdict(list)
    for k,s,e,t,_ in fs:avoid[k].append((s,e))
    archive=np.load(CACHE/"daily-features.npz",allow_pickle=False)
    for r in list(rows(CACHE/"spot6.xlsx"))[1:]:
        k=r[1].removesuffix("_signer.mp4")
        if k not in train or r[5]!="train":continue
        start,end=int(float(r[3])),int(float(r[4]))
        if start<0 or end<=start or any(e>start and s<end for s,e in avoid[k]):continue
        seq=sample(archive[k][max(0,start-1):end+1])
        if seq.any():
            yield k+"@"+str(start),seq,r[2].lower(),"spot"


def footage():
    for row in json.loads((BASE/"jobs.json").read_text()):
        x=np.load(BASE/(row["key"]+".npy"),allow_pickle=False)
        if x.any():
            yield row["key"],x,row["label"],"video"


def save(phase,records):
    seen=set()
    for domain in ("daily","news"):
        for split in ("train","dev","test"):
            for task in ("phrases","spell"):
                x,_=get(domain,task,split)
                seen.update(hashlib.sha256(v).digest() for v in x)
    for task in ("phrases","spell"):
        examples=[]
        for k,x,t,src in records:
            if (task=="spell")!=t.isupper():continue
            digest=hashlib.sha256(x).digest()
            if digest in seen:continue
            seen.add(digest)
            examples.append((k,x,t,src))
        counts=Counter(s for k,x,t,s in examples)
        print(phase,task,len(examples),counts,"letters",Counter(s for k,x,t,s in examples if len(t)==1),flush=True)
        base=OUT/(phase+"-"+task+"-train")
        np.save(base.with_suffix(".npy"),np.stack([x for _,x,_,_ in examples]))
        base.with_suffix(".json").write_text(json.dumps([(k,t,s) for k,x,t,s in examples]))


if __name__=="__main__":
    import sys
    extra=list(match_news())+list(isolated())+list(spotted())
    save("aligned",extra)
    if "--videos" in sys.argv:
        save("extended",extra+list(footage()))
