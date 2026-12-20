"""Extract isolated Auslan training examples without using validation or test performances."""
import gzip
import io
import json
import string
from collections import Counter

import numpy as np

from daily import CACHE, ROOT, features
from poses import Parts, clips
from turns import sample, OUT


def extract():
    labels=json.loads((CACHE/"new"/"train.dat").read_text())
    if len(labels)!=38580:
        raise ValueError("Use the original train-only MM-WLAuslan label file")
    vocabulary=json.loads((ROOT/"tools"/"connected-vocabulary.json").read_text())
    phrases=set(vocabulary["phrases"])-{""}
    valid=json.loads((CACHE/"new"/"valid.dat").read_text())
    if labels.keys() & valid.keys():
        raise ValueError("Overlapping MM-WLAuslan splits")
    seen=set()
    poses=[]
    records=[]
    with io.BufferedReader(Parts(CACHE/"front")) as parts, gzip.GzipFile(fileobj=parts) as stream:
        for key,label,xy in clips(stream,{**labels,**valid}):
            if key not in labels:
                continue
            if key in seen:
                raise ValueError("Duplicate isolated training ID")
            seen.add(key)
            text=label.lower().replace("-"," ")
            is_letter=len(label)==1 and label in string.ascii_uppercase
            if not (is_letter or text in phrases):
                continue
            seq=sample(features(xy[:,:,:2].astype("f")))
            if seq.any():
                poses.append(seq)
                records.append([key,label if is_letter else text])
    if seen!=set(labels):
        raise ValueError("Incomplete camera 3 training archive")
    print(len(seen),"train IDs",len(poses),"matches",Counter(t for _,t in records))
    np.save(OUT/"isolated.npy",np.stack(poses))
    (OUT/"isolated.json").write_text(json.dumps(records))


if __name__=="__main__":
    extract()
