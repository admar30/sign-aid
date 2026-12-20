"""Generate the offline label-level scorecard using only aggregate results."""
import argparse
import hashlib
import json
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
PAGE = """<!doctype html>
<html lang="en-AU">
<meta charset="utf-8">
<meta name="viewport" content="width=device-width, initial-scale=1">
<title>Sign Aid · Vocabulary check</title>
<style>
*{box-sizing:border-box}body{font:16px/1.5 system-ui,sans-serif;background:#f6f8f3;color:#103d3a;margin:0}
main{width:min(1070px,93%);margin:auto;padding:32px 0}
header,.toolbar,.foot,nav{display:flex;align-items:center;justify-content:space-between;gap:12px;flex-wrap:wrap}
header{font-weight:700;border-bottom:1px solid #cddbd2;padding-bottom:18px}
.tag{font-size:13px;background:#dceedf;color:#175143;padding:6px 13px;border-radius:24px}
h1{font-size:clamp(34px,5vw,58px);line-height:1.1;letter-spacing:-.05em;margin:35px 0 15px}
p{max-width:800px;color:#415f57;margin:10px 0 22px}
.cards{display:grid;grid-template-columns:repeat(4,1fr);gap:13px;margin:24px 0}
article,.table{border:1px solid #d4ded7;border-radius:18px;background:white;overflow:hidden}
article{padding:17px;font-weight:500;font-size:14px}
article:first-child{background:#103d3a;color:white}article:nth-child(2){background:#c0f2d9}
strong{display:block;font-size:clamp(24px,4vw,36px);font-weight:650;letter-spacing:-.04em;line-height:1.2}
select,input,button{appearance:auto;font:inherit;border:1px solid #98b6aa;padding:10px 12px;max-width:100%;border-radius:10px;color:inherit;background:white}
button{cursor:pointer;font-weight:600}button:disabled{opacity:.48;cursor:default}
label{font-size:14px;font-weight:600}input,select{display:block;font-size:16px;font-weight:400;width:100%;margin-top:5px}
label:first-child{flex:1;min-width:210px}.toolbar{padding:17px}.scroll{overflow:auto}
table{width:100%;border-collapse:collapse;font-variant-numeric:tabular-nums;text-align:center}
td,th{padding:12px 16px;border-bottom:1px solid #e1ece7;white-space:nowrap}
th{font-weight:600;font-size:14px;background:#eaf3ed}td:first-child,th:first-child{text-align:left}
td:first-child{font-weight:600;white-space:normal;min-width:185px}tr:hover td{background:#f5f9f7}
.bad{color:#982f17;background:#fff1eb;font-weight:700}.foot{padding:16px}footer{font-size:13px;color:#4d645d;margin:26px 0;overflow-wrap:anywhere}
:focus-visible{outline:3px solid #006d60;outline-offset:2px}
@media(max-width:680px){.cards{grid-template-columns:1fr 1fr}label{width:100%}td,th{padding:10px}}
</style>
<main>
<header>Sign Aid &nbsp; / &nbsp; Model evaluation <span class="tag">0.2.0 · Private pilot</span></header>
<h1>Which signs need more work?</h1>
<p>Search all 3,215 labels. Each has two validation clips and two studio test clips. The app sees one isolated sign at a time. Four examples cannot establish how well it works for a new signer or a phone camera.</p>
<section class="cards" id="totals" aria-label="All labels in the selected split"></section>
<p><b>First choice</b> counts correct internal predictions before the confidence check. <b>Shown right</b> and <b>Shown wrong</b> count suggestions that passed. A decline means the app withheld a suggestion. Counts above cover all labels in the selected set.</p>
<div class="table">
<div class="toolbar">
<label>Find a label<input id="search" type="search" placeholder="Try animal or train" autocomplete="off"></label>
<label>Recording set<select id="split"><option value="all">Both sets</option><option value="v">Validation</option><option value="s">Studio test</option></select></label>
<label>Show labels with<select id="filter"><option value="all">Any result</option><option value="error">A wrong suggestion</option><option value="never">No correct suggestions</option><option value="silent">All attempts declined</option><option value="ok">All attempts correct</option></select></label>
</div>
<div class="scroll" tabindex="0" aria-label="Results table"><table>
<thead><tr><th>English label</th><th>Clips</th><th>First choice right</th><th>Shown right</th><th>Shown wrong</th><th>Declined</th></tr></thead>
<tbody id="body"></tbody></table></div>
<div class="foot"><span id="count" role="status"></span><nav><button id="prev">Previous</button><button id="next">Next</button></nav></div>
</div>
<footer>MM-WLAuslan · Shen et al. (2024) · CC BY-NC-SA 4.0 · Counts from the Android classifier run on archived camera 3 poses. No participants or live phone results.<br>Model SHA-256 &nbsp; MODEL_HASH</footer>
</main>
<script>
const data=RESULTS_DATA,by=id=>document.getElementById(id),size=24;
let page=0;
const fmt=n=>n.toLocaleString('en-AU');
function display(){
 const split=by('split').value,filter=by('filter').value,q=by('search').value.toLowerCase().trim();
 const n=split==='all'?4:2,totals=[0,0,0,0],found=[];
 for(const [label,v,s] of data){
   const r=split==='all'?v.map((x,i)=>x+s[i]):split==='v'?v:s;
   r.forEach((a,i)=>totals[i]+=a);
   if(!label.toLowerCase().includes(q))continue;
   if(filter==='error'&&!r[2]||filter==='never'&&r[1]||filter==='silent'&&r[3]!==n||filter==='ok'&&r[1]!==n)continue;
   found.push([label,n,...r]);
 }
 by('totals').replaceChildren();
 const values=[n*data.length,...totals.slice(1)];
 ['Clips evaluated','Shown right','Shown wrong','Declined'].forEach((t,i)=>{
    const card=document.createElement('article'),count=document.createElement('strong');
    count.textContent=fmt(values[i]);card.append(count,t);by('totals').append(card);
 });
 by('body').replaceChildren();
 for(const row of found.slice(page*size,(page+1)*size)){
   const tr=document.createElement('tr');
   row.forEach((x,i)=>{const td=document.createElement('td');td.textContent=x;if(i===4&&x)td.className='bad';tr.append(td)});
   by('body').append(tr);
 }
 by('prev').disabled=page===0;by('next').disabled=(page+1)*size>=found.length;
 by('count').textContent=found.length?fmt(page*size+1)+'–'+fmt(Math.min(found.length,(page+1)*size))+' of '+fmt(found.length)+' labels':'No matching labels';
}
for(const k of ['split','search','filter'])by(k).oninput=()=>{page=0;display()};
for(const k of ['prev','next'])by(k).onclick=()=>{page+=k==='prev'?-1:1;display();by('search').scrollIntoView({block:'center'})};
display();
</script>
</html>"""


def main():
    p=argparse.ArgumentParser(description=__doc__)
    p.add_argument("--folder",type=Path,default=ROOT/".local")
    p.add_argument("--model",type=Path,default=ROOT/"app/src/main/assets/catalogue.san")
    args=p.parse_args()
    def counts(record):
        return [record[k] for k in ("rank1","correct","wrong","declined")]
    valid,studio=[json.loads((args.folder/f"{name}-classes.json").read_text()) for name in ("valid","studio")]
    rows=[[word.capitalize(),counts(valid[word]),counts(studio[word])] for word in sorted(valid)]
    if len(rows)!=3215 or valid.keys()!=studio.keys() or any(sum(r[1:])!=2 for _,v,s in rows for r in (v,s)):
        raise ValueError("Incomplete results")
    model_hash=hashlib.sha256(args.model.read_bytes()).hexdigest()
    page=PAGE.replace("MODEL_HASH",model_hash).replace("RESULTS_DATA",json.dumps(rows,separators=(",",":")).replace("<","\\u003c"))
    (ROOT/"dev-docs/vocabulary.html").write_text(page,encoding="utf8",newline="\n")
    print("No correct suggestion across both sets",sum(v[1]+s[1]==0 for _,v,s in rows))
    print("All four accepted correctly",sum(v[1]+s[1]==4 for _,v,s in rows))


if __name__=="__main__":
    main()
