import {t} from './language.mjs';
import {clone,id,layouts,selectLayout,newCourse,sum} from './model.mjs';
const norm=s=>s.trim().replace(/\s+/g,' ').toLowerCase();
const check=(v,m)=>{if(!v) throw Error(t(m));};
// RFC 1321 MD5 for Java UUID.nameUUIDFromBytes compatibility. No secrets involved.
export function sourceId(value) {
  const bytes=new TextEncoder().encode(value), length=Math.ceil((bytes.length+9)/64)*64;
  const buffer=new Uint8Array(length);buffer.set(bytes);buffer[bytes.length]=128;
  const view=new DataView(buffer.buffer);view.setUint32(length-8,bytes.length*8,true);
  const shifts=[7,12,17,22,5,9,14,20,4,11,16,23,6,10,15,21];
  const constants=Array.from({length:64},(_,i)=>(Math.floor(Math.abs(Math.sin(i+1))*4294967296)|0));
  let state=[0x67452301,0xefcdab89|0,0x98badcfe|0,0x10325476];
  for(let offset=0;offset<length;offset+=64) {
    let [a,b,c,d]=state;
    for(let i=0;i<64;i++) {
      let f,g;
      if(i<16){f=(b&c)|(~b&d);g=i;}
      else if(i<32){f=(d&b)|(~d&c);g=(5*i+1)%16;}
      else if(i<48){f=b^c^d;g=(3*i+5)%16;}
      else{f=c^(b|~d);g=(7*i)%16;}
      const x=(a+f+constants[i]+view.getInt32(offset+g*4,true))|0;
      const shift=shifts[Math.floor(i/16)*4+i%4];
      [a,b,c,d]=[d,(b+((x<<shift)|(x>>>(32-shift))))|0,b,c];
    }
    state=state.map((n,i)=>(n+[a,b,c,d][i])|0);
  }
  const hash=new Uint8Array(16), output=new DataView(hash.buffer);
  state.forEach((v,i)=>output.setInt32(i*4,v,true));
  hash[6]=(hash[6]&15)|48;hash[8]=(hash[8]&63)|128;
  const hex=[...hash].map(n=>n.toString(16).padStart(2,'0')).join('');
  return `udisc-${hex.slice(0,8)}-${hex.slice(8,12)}-${hex.slice(12,16)}-${hex.slice(16,20)}-${hex.slice(20)}`;
}
export function timestamp(raw) {
  const m=/^(\d{4})-(\d{2})-(\d{2})(?:[ T](\d{2})(?::?(\d{2}))(?::?(\d{2}))?(?:\.(\d{1,9}))?)?(Z|[+-]\d{2}:\d{2})?$/.exec(raw);
  check(m,t(`Unrecognized date '${raw}'. Use YYYY-MM-DD HHmm or ISO date/time.`,`Okänt datum '${raw}'. Använd ÅÅÅÅ-MM-DD HHmm eller ISO-datum och tid.`));
  const [y,mo,d,h,mi,s]=[+m[1],+m[2],+m[3],+(m[4]||0),+(m[5]||0),+(m[6]||0)];
  const utc=new Date(Date.UTC(y,mo-1,d,h,mi,s));
  check(utc.getUTCFullYear()===y&&utc.getUTCMonth()===mo-1&&utc.getUTCDate()===d&&h<24&&mi<60&&s<60,'Invalid date or time.');
  const fraction=(m[7]||'').padEnd(9,'0');
  let digits=fraction==='000000000'?'':fraction.endsWith('000000')?fraction.slice(0,3):fraction.endsWith('000')?fraction.slice(0,6):fraction;
  const sec=String(s).padStart(2,'0'), base=`${m[1]}-${m[2]}-${m[3]}T${String(h).padStart(2,'0')}:${String(mi).padStart(2,'0')}`;
  if(m[8]) {
    check(m[4], 'An offset needs a time.');
    const offset=m[8]==='Z'?0:(m[8][0]==='-'?-1:1)*(+m[8].slice(1,3)*60 + +m[8].slice(4));
    check(Math.abs(offset)<=1080 && (m[8]==='Z'||+m[8].slice(4)<60),'Invalid time offset.');
    const started=utc.getTime()+Math.floor(+fraction/1e6)-offset*60000;
    const iso=new Date(started).toISOString().slice(0,19);
    return {started,canonical:`${iso}${digits?'.'+digits:''}Z`};
  }
  const date=new Date(y,mo-1,d,h,mi,s,Math.floor(+fraction/1e6));
  return {started:date.getTime(),canonical:base+(s||digits?':'+sec:'')+(digits?'.'+digits:'')};
}
export function csv(text) {
  const first=text.split(/\r?\n/,1)[0], delimiter=(first.match(/;/g)||[]).length>(first.match(/,/g)||[]).length?';':',';
  const rows=[]; let cells=[],field='',quoted=false,closed=false,line=1,start=1;
  function cell(){check(cells.length<128,t(`Line ${start} has too many columns.`,`Rad ${start} har för många kolumner.`));cells.push(field);field='';closed=false;}
  function row(){cell();if(cells.some(c=>c.trim()))rows.push({line:start,cells});check(rows.length<=50000,'CSV exceeds the 50,000 row limit.');cells=[];}
  for(let i=0;i<text.length;i++) {
    const c=text[i];
    if(quoted){if(c==='"'){if(text[i+1]==='"'){field+='"';i++;}else{quoted=false;closed=true;}}else{field+=c;if(c==='\n'||c==='\r'&&text[i+1]!=='\n')line++;}}
    else if(c===delimiter)cell();
    else if(c==='\n'||c==='\r'){row();if(c==='\r'&&text[i+1]==='\n')i++;line++;start=line;}
    else if(c==='"'){check(!field&&!closed,t(`Unexpected quote on line ${line}.`,`Oväntat citattecken på rad ${line}.`));quoted=true;}
    else {check(!closed||/\s/.test(c),t(`Unexpected text after a closing quote on line ${line}.`,`Oväntad text efter ett avslutande citattecken på rad ${line}.`));if(!closed)field+=c;}
  }
  check(!quoted,t(`Unclosed quoted field on line ${start}.`,`Avslutande citattecken saknas på rad ${start}.`));if(field||cells.length||closed)row();return rows;
}
export function planUDisc(text,before) {
  check(new TextEncoder().encode(text).length<=8*1024*1024,'CSV exceeds the 8 MB import limit.');
  const rows=csv(text.replace(/^\uFEFF/,''));check(rows.length,'This CSV is empty. Choose a UDisc scorecard export.');
  const header=rows[0].cells.map(s=>s.trim().toLowerCase().replace(/[ _-]/g,''));while(header.at(-1)==='')header.pop();
  check(new Set(header).size===header.length,'CSV has repeated column names.');
  const required=['playername','coursename','layoutname','date','total'];
  check(required.every(h=>header.includes(h)),'Choose a UDisc scorecard CSV with PlayerName, CourseName, LayoutName, Date, Total and Hole1…');
  const holes=header.map((h,i)=>/^hole\d+$/.test(h)?[+h.slice(4),i]:null).filter(Boolean).sort((a,b)=>a[0]-b[0]);
  check(holes.length>=1&&holes.length<=36&&holes.every((h,i)=>h[0]===i+1),'Use consecutive Hole1–HoleN columns (1–36).');
  const val=(r,k)=>(r.cells[header.indexOf(k)]||'').trim(), values=r=>holes.map(([,i])=>(r.cells[i]||'').trim());
  const number=(s,min,max)=>{check(/^\+?\d+$/.test(s)&&+s>=min&&+s<=max,t(`Invalid number '${s}' (expected ${min}–${max}).`,`Ogiltigt tal '${s}' (förväntat ${min}–${max}).`));return +s;};
  const problems=[], groups=new Map();
  for(const row of rows.slice(1))try{
    check(row.cells.length>Math.max(...required.map(k=>header.indexOf(k)))&&row.cells.slice(header.length).every(s=>!s.trim()),'Unexpected column count.');
    const course=val(row,'coursename'), layout=val(row,'layoutname')||'Standard', date=timestamp(val(row,'date'));
    check(course,'Course name is missing.');
    const key=`${norm(course)}\0${norm(layout)}\0${date.canonical}`;
    if(!groups.has(key))groups.set(key,{key,course,layout,date,rows:[]});groups.get(key).rows.push(row);
  }catch(e){problems.push(`${t('Line','Rad')} ${row.line}: ${e.message}`);}
  const after=clone(before), added=[];let duplicates=0;
  const known=new Set(before.rounds.map(r=>r.id));
  if(before.active)known.add(before.active.id);
  for(const g of [...groups.values()].sort((a,b)=>b.date.started-a.date.started)) {
    const rid=sourceId(`round\0${g.key}`);
    if(known.has(rid)){duplicates++;continue;}
    try{
      const parRows=g.rows.filter(r=>val(r,'playername').toLowerCase()==='par');
      const unique=new Set(), scoreRows=g.rows.filter(r=>!parRows.includes(r)).filter(r=>{const key=JSON.stringify(r.cells);if(unique.has(key))return false;unique.add(key);return true;});
      check(scoreRows.length,'No player scores.');
      const matches=after.courses.filter(c=>norm(c.name)===norm(g.course));check(matches.length<=1,'Several saved courses have this name. Rename them, then import again.');
      const saved=matches[0], matchesLayout=saved?layouts(saved).filter(l=>norm(l.name)===norm(g.layout)):[];
      check(matchesLayout.length<=1,'Several layouts have this name. Rename them, then import again.');
      const savedLayout=matchesLayout[0];
      const parOptions=parRows.map(r=>{
        const cells=values(r);while(cells.length&&!cells.at(-1))cells.pop();check(cells.length,'Par row has no pars.');
        const pars=cells.map(v=>number(v,1,9));if(val(r,'total'))check(number(val(r,'total'),1,324)===sum(pars),'Par total does not match the holes.');return pars;
      });
      check(new Set(parOptions.map(p=>JSON.stringify(p))).size<=1,'Conflicting Par rows.');
      const pars=parOptions[0]||(savedLayout?.parsVerified?savedLayout.pars:null);
      check(pars,'No per-hole pars. Include the Par row, or create and check the named course/layout first.');
      check(pars.length<=holes.length,'Saved layout has more holes than this CSV. Include the correct Par row.');
      const names=scoreRows.map(r=>val(r,'playername'));
      check(names.every(Boolean)&&new Set(names.map(norm)).size===names.length,'Players need distinct, non-empty names.');
      const scores=scoreRows.map(r=>{
        const cells=values(r);check(cells.slice(pars.length).every(s=>['','0','-'].includes(s)),t(`Scores extend beyond ${pars.length} holes.`,`Det finns resultat efter hål ${pars.length}.`));
        const row=pars.map((_,i)=>['','0','-','–','—'].includes(cells[i]||'')?null:number(cells[i],1,30));
        check(row.some(s=>s!=null),t(`${val(r,'playername')} has no played holes.`,`${val(r,'playername')} har inga spelade hål.`));
        if(val(r,'total'))check(number(val(r,'total'),1,1080)===sum(row),'Total differs from the hole scores. Correct scratched-hole placeholders in the CSV.');return row;
      });
      const roster=names.map(name=>{
        const matches=after.players.filter(p=>norm(p.name)===norm(name));check(matches.length<=1,t(`Several saved players are named ${name}. Rename them, then import again.`,`Flera sparade spelare heter ${name}. Byt namn och importera igen.`));
        return matches[0]||{id:id(),name};
      });
      let course=saved||{...newCourse(),name:g.course,layout:g.layout,pars:clone(pars)};
      const layout=savedLayout||{id:saved?id():course.layoutId,name:g.layout,pars:clone(pars),source:'',parsVerified:true};
      // Mutation begins only after the whole round has passed validation.
      if(saved&&!savedLayout){course={...saved,layouts:[...layouts(saved),layout]};after.courses[after.courses.indexOf(saved)]=course;}
      else if(!saved)after.courses.push(course);
      for(const p of roster)if(!after.players.some(x=>x.id===p.id))after.players.push(p);
      const snapshot={...selectLayout(course,layout.id),pars:clone(pars),parsVerified:true};
      const recorded=pars.map((_,h)=>h).filter(h=>scores.every(row=>row[h]!=null));
      const round={id:rid,course:snapshot,players:roster.map(p=>p.id),scores:Object.fromEntries(roster.map((p,i)=>[p.id,scores[i]])),recorded,hole:recorded.at(-1)??0,started:g.date.started,parChanges:{},assumeCurrentPar:false};
      if(recorded.length===pars.length)round.finished=g.date.started;
      after.rounds.push(round);added.push(round);known.add(rid);
    }catch(e){problems.push(`${g.course} · ${g.layout} · ${val(g.rows[0],'date')} (${t('line','rad')} ${g.rows[0].line}): ${e.message}`);}
  }
  after.rounds.sort((a,b)=>a.started-b.started);
  return {after,rounds:added,duplicates,problems,newCourses:after.courses.length-before.courses.length,newPlayers:after.players.length-before.players.length};
}
