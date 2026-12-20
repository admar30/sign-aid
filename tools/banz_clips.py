"""Fetch selected BANZ-FS training clips by range, validate ZIP CRCs, never extract archive paths."""
import concurrent.futures
import hashlib
import json
import random
import re
import struct
import subprocess
import zlib
from zipfile import ZipFile

from daily import CACHE,ROOT,rows

FILES={
    "trans":("1FCxANBF2j0Bph3nUyhdHtSNPjO1n9roq",93345988721),
    "rec":("1pgRr_ZWHSnlIzdUm-rOkSnoGUSreOUrO",12790477993)
}
BASE=CACHE/"banz"
BASE.mkdir(exist_ok=True)


def date(name):
    m=re.search(r"(\d+)[ _.-]+(\d+)[ _.-]+(20\d+)",name)
    return "_".join(str(int(x)) for x in m.groups()) if m else ""


def request(task,start,end):
    fid,size=FILES[task]
    if not 0<=start<end<=size or end-start>32000000:
        raise ValueError("Bad range")
    url=f"https://drive.usercontent.google.com/download?id={fid}&export=download&confirm=t"
    raw=subprocess.check_output(["curl.exe","-fLsS","--max-time","120","--retry","2",
        "--range",f"{start}-{end-1}","--max-filesize",str(end-start),url])
    if len(raw)!=end-start:
        raise ValueError("Truncated response")
    return raw


def select(task,test=False,live=False):
    if live and test:raise ValueError("Live additions are training only")
    used=set()
    if live:
        for manifest in ("jobs.json","held.json"):
            used.update(r["source"] for r in json.loads((BASE/manifest).read_text()))
    size=FILES[task][1]
    tail=CACHE/(task+"6.tail")
    if not tail.exists():
        tail.write_bytes(request(task,size-8000000,size))
    with ZipFile(tail) as z:
        index={i.filename.split("/")[-1]:i for i in z.infolist() if i.filename.endswith(".mp4")}
    original={r[1] for r in rows(CACHE/"news.xlsx")}
    suffix="Test6.json" if test else "6.json"
    data=json.loads((CACHE/("b-"+task+suffix)).read_text(encoding="utf8"))
    if test and task=="rec":
        original.update(date(v["video_name"]) for v in json.loads(
            (CACHE/"b-rec6.json").read_text(encoding="utf8")) if v["sign_language_type"]=="Auslan")
    voc=json.loads((ROOT/"tools"/"connected-vocabulary.json").read_text())
    candidates=[]
    for row in data:
        name=row["video_name" if task=="rec" else "video_id"]
        if not date(name) or date(name) in original or name not in index:
            continue
        if task=="rec":
            if row["sign_language_type"]!="Auslan":
                continue
            label=row["fingerspelling"]
            if not re.fullmatch("[A-Z]{1,16}",label):
                continue
        else:
            label=row["caption"].lower().strip(" .?!")
        candidates.append((name,label))
    random.Random(132).shuffle(candidates)
    counts={}
    negatives=0
    for name,label in candidates:
        count=counts.get(label,0)
        if live:
            if name in used or not label:continue
            if task=="trans":
                if len(label.split())>8 or index[name].file_size>3000000:continue
                if negatives>=80:continue
            elif count>=4 or index[name].file_size>1500000 or len(label)<2:
                continue
            elif negatives>=240:continue
            negatives+=1
        elif test:
            supported=label in voc["phrases" if task=="trans" else "lexicon"]
            if not supported:
                if negatives>=(60 if task=="trans" else 100):
                    continue
                if task=="trans" and (len(label.split())>9 or index[name].file_size>5000000):
                    continue
                negatives+=1
        elif task=="trans":
            if label not in voc["phrases"] or not label:
                continue
        elif label in voc["lexicon"]:
            if count>=32:
                continue
        elif len(label)!=1 or count>=10:
            continue
        counts[label]=count+1
        i=index[name]
        key=hashlib.sha256(name.encode()).hexdigest()[:20]
        yield dict(key=key,task=task,label=label,source=name,start=size-8000000+i.header_offset,
                   compressed=i.compress_size,length=i.file_size,crc=i.CRC)


def fetch(item):
    path=BASE/(item["key"]+".mp4")
    if path.exists() and zlib.crc32(path.read_bytes())==item["crc"]:
        return
    start=item["start"]
    chunk=request(item["task"],start,start+item["compressed"]+1024)
    sig,version,flags,method,_,_,_,_,_,n,e=struct.unpack("<4s5H3I2H",chunk[:30])
    if sig!=b"PK\x03\x04" or method not in (0,8) or item["length"]>32000000:
        raise ValueError("Invalid entry")
    raw=chunk[30+n+e:30+n+e+item["compressed"]]
    data=zlib.decompressobj(-15).decompress(raw,item["length"]+1) if method==8 else raw
    if len(data)!=item["length"] or zlib.crc32(data)!=item["crc"]:
        raise ValueError("CRC mismatch")
    temp=path.with_suffix(".partial")
    temp.write_bytes(data)
    temp.replace(path)


if __name__=="__main__":
    import sys
    test="--test" in sys.argv
    live="--live" in sys.argv
    jobs=[x for task in FILES for x in select(task,test,live)]
    if test:
        trained=json.loads((BASE/"jobs.json").read_text())
        if {v["key"] for v in trained}&{v["key"] for v in jobs}:
            raise ValueError("Shared source clip")
    print(len(jobs),sum(i["compressed"] for i in jobs),max(i["compressed"] for i in jobs),flush=True)
    (BASE/("live.json" if live else "held.json" if test else "jobs.json")).write_text(json.dumps(jobs))
    with concurrent.futures.ThreadPoolExecutor(max_workers=8) as pool:
        for i,_ in enumerate(pool.map(fetch,jobs)):
            if i%25==0: print(i,flush=True)
