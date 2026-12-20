"""Resample individual signs in the same feature space as connected turns."""
import gzip
import io
import json
import numpy as np

from daily import CACHE, features
from poses import Parts, clips
from turns import sample, OUT


def prepare():
    sets={s:json.loads((CACHE/"new"/(name+".dat")).read_text())
          for s,name in (("train","train"),("dev","valid"),("test","stu"))}
    ids={k:s for s,d in sets.items() for k in d}
    if len(ids)!=sum(map(len,sets.values())):
        raise ValueError("Shared MM-WLAuslan split ID")
    data={s:[] for s in sets}
    for archive,parts in (("front",("train","dev")),("studio",("test",))):
        labels={k:t for s in parts for k,t in sets[s].items()}
        seen=set()
        with io.BufferedReader(Parts(CACHE/archive)) as f,gzip.GzipFile(fileobj=f) as stream:
            for k,t,xy in clips(stream,labels):
                if k in seen:raise ValueError("Duplicate pose")
                seen.add(k)
                if len(t)!=1:
                    x=sample(features(xy[:,:,:2].astype("f")))
                    if x.any():data[ids[k]].append(x)
                if len(seen)==len(labels):break
        if len(seen)!=len(labels):raise ValueError("Incomplete "+archive)
        for s in parts:
            print(s,len(data[s]),flush=True)
            np.save(OUT/("individual-"+s+".npy"),np.stack(data[s]))


if __name__=="__main__":
    prepare()
