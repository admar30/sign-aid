"""Generate the offline label-level scorecard using only aggregate results."""
import argparse
import hashlib
import json
from pathlib import Path
from audit import diagnostics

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
.explain td:first-child{background:#eef5ec;font-weight:400;font-size:14px;color:#305450}
.better{background:#cef2df;font-weight:700}.toolbar label:last-child{max-width:290px}
:focus-visible{outline:3px solid #006d60;outline-offset:2px}
@media(max-width:680px){.cards{grid-template-columns:1fr 1fr}label{width:100%}td,th{padding:10px}}
</style>
<main>
<header>Sign Aid &nbsp; / &nbsp; Model evaluation <span class="tag">0.3.0 · Private pilot</span></header>
<h1>Which signs need more work?</h1>
<p>Compare the models on the same clips. The original set combines two validation and two studio clips for each sign. The separate ITW archive adds two more per sign. Select <b>Original 172 misses</b> to see why they failed in 0.2.</p>
<section class="cards" id="totals" aria-label="All labels in the selected split"></section>
<p>Totals reflect the current selection. <b>First choice</b> counts correct predictions before the confidence check. Green highlights gains in correct suggestions. A few examples cannot establish reliability on a phone.</p>
<div class="table">
<div class="toolbar">
<label>Find a label<input id="search" type="search" placeholder="Try animal or train" autocomplete="off"></label>
<label>Recording set<select id="split"><option value="all">Original four clips</option><option value="v">Validation</option><option value="s">Studio test</option><option value="i">ITW archive</option></select></label>
<label>Filter labels<select id="filter"><option value="all">Any result</option><option value="focus">Original 172 misses</option><option value="recovered">Original misses now correct</option><option value="remaining">Original misses still unresolved</option><option value="lost">New misses</option><option value="error">A wrong suggestion</option><option value="never">No correct suggestions</option><option value="silent">All attempts declined</option><option value="ok">All attempts correct</option></select></label>
</div>
<div class="scroll" tabindex="0" aria-label="Results table"><table>
<thead><tr><th>English label</th><th>Clips</th><th>0.2 right</th><th>First choice right</th><th>0.3 right</th><th>0.3 wrong</th><th>Declined</th></tr></thead>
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
 function select([v,s,i]){return split==='all'?v.map((x,j)=>x+s[j]):split==='v'?v:split==='s'?s:i}
 for(const [label,old,current,why] of data){
   const r=select(current),before=select(old);
   if(!label.toLowerCase().includes(q))continue;
   if(filter==='focus'&&!why || filter==='recovered'&&(!why||!r[1]) || filter==='remaining'&&(!why||r[1]) || filter==='lost'&&(!before[1]||r[1]))continue;
   if(filter==='error'&&!r[2]||filter==='never'&&r[1]||filter==='silent'&&r[3]!==n||filter==='ok'&&r[1]!==n)continue;
   r.forEach((a,i)=>totals[i]+=a);
   found.push([[label,n,before[1],...r],why]);
 }
 by('totals').replaceChildren();
 const values=[n*found.length,...totals.slice(1)];
 ['Clips evaluated','Shown right','Shown wrong','Declined'].forEach((t,i)=>{
    const card=document.createElement('article'),count=document.createElement('strong');
    count.textContent=fmt(values[i]);card.append(count,t);by('totals').append(card);
 });
 by('body').replaceChildren();
 for(const [row,why] of found.slice(page*size,(page+1)*size)){
   const tr=document.createElement('tr');
   row.forEach((x,i)=>{const td=document.createElement('td');td.textContent=x;if(i===5&&x)td.className='bad';if(i===4&&x>row[2])td.className='better';tr.append(td)});
   by('body').append(tr);
   if(why){
     const detail=document.createElement('tr'),td=document.createElement('td');
     const describe=obj=>Object.entries(obj).map(([reason,k])=>k+' × '+reason).join(', ');
     td.colSpan=7;detail.className='explain';
     td.textContent='0.2 on original four · '+describe(why.reasons)+'. Competing labels included '+describe(why.competing)+'.';
     detail.append(td);by('body').append(detail);
   }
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
    p.add_argument("--folder",type=Path,default=ROOT/".local/new")
    p.add_argument("--model",type=Path,default=ROOT/"app/src/main/assets/catalogue.san")
    args=p.parse_args()
    def counts(record):
        return [record[k] for k in ("rank1","correct","wrong","declined")]
    words,problems,*_=diagnostics(args.folder)
    def scores(prefix):
        sets=[json.loads((args.folder/f"{prefix}{name}-classes.json").read_text())
              for name in ("valid","studio","itw")]
        return {word:[counts(group[word]) for group in sets] for word in words}
    old,new=scores(""),scores("pair-")
    rows=[[word.capitalize(),old[word],new[word],problems.get(word)] for word in sorted(words)]
    if len(rows)!=3215 or len(problems)!=172 or any(sum(r[1:])!=2 for _,o,n,_ in rows for r in o+n):
        raise ValueError("Incomplete results")
    model_hash=hashlib.sha256(args.model.read_bytes()).hexdigest()
    page=PAGE.replace("MODEL_HASH",model_hash).replace("RESULTS_DATA",json.dumps(rows,separators=(",",":")).replace("<","\\u003c"))
    (ROOT/"dev-docs/vocabulary.html").write_text(page,encoding="utf8",newline="\n")
    print("No correct suggestion on original four",sum(n[0][1]+n[1][1]==0 for _,o,n,b in rows))


if __name__=="__main__":
    main()
