"""Compare alternative second opinions on development before any test replay."""
import json
import torch
import compare_banz as compare
from turns import OUT


def main():
    torch.set_num_threads(3)
    compare.DEST=OUT/"live-candidate"
    compare.DEST.mkdir(exist_ok=True)
    parts=compare.PARTS
    summary={}
    for task,primary,old,new in (("phrases","stable-p-safe","wider-p","live-p"),
                                 ("lexicon","timed-l-safe","added-l","live-l")):
        compare.PARTS=[(s,k) for s,k in parts if k=="dev"]
        def development(name):
            data=compare.evaluate(task,primary,name)
            results=[data[s+"-dev"]["including_optional"] for s in ("daily","news")]
            return (sum(r["right"] for r in results),sum(r["wrong"] for r in results))
        base=development(old)
        trial=development(new)
        promote=trial[0]>base[0] and trial[1]<=base[1]
        print(task,"dev (right, wrong)",base,trial,"promote",promote,flush=True)
        result={"reference":base,"candidate":trial,"selected":new if promote else old}
        if promote:
            compare.PARTS=parts
            result["replay"]=compare.evaluate(task,primary,new)
        summary[task]=result
    (compare.DEST/"summary.json").write_text(json.dumps(summary,indent=2))


if __name__=="__main__":
    main()
