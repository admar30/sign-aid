"""Extended 0.6 training pool plus new BANZ-FS examples. Keep the reference set fixed."""
import hashlib
import json
import numpy as np
from banz_clips import BASE
from turns import get, OUT


def prepare():
    selected=json.loads((BASE/"live.json").read_text())
    seen={i["key"] for f in ("jobs","held") for i in json.loads((BASE/(f+".json")).read_text())}
    blocked=set()
    for task in ("phrases","spell"):
        for source,parts in (("daily",("train","dev","test")),("news",("train","dev","test")),
                             ("extended",("train",)),("external",("test",))):
            for part in parts:
                blocked.update(hashlib.sha256(x).digest() for x in get(source,task,part)[0])
    for task,kind in (("phrases","trans"),("spell","rec")):
        x,rows=get("extended",task,"train")
        new=[]
        for row in selected:
            if row["task"]!=kind:continue
            key=row["key"]
            if key in seen:raise ValueError("Duplicate clip")
            seen.add(key)
            a=np.load(BASE/(key+".npy"))
            if not a.any():continue
            h=hashlib.sha256(a).digest()
            if h in blocked:raise ValueError("Duplicate pose")
            blocked.add(h)
            new.append(a)
            rows.append([key,row["label"],"live"])
        print(task,len(new),"added",len(rows),"supplemental turns")
        path=OUT/("live-"+task+"-train")
        np.save(path.with_suffix(".npy"),np.concatenate([x,np.stack(new)]))
        path.with_suffix(".json").write_text(json.dumps(rows))


if __name__=="__main__":
    prepare()
