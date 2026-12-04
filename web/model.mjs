export const clone = value => structuredClone(value);
export const id = () => crypto.randomUUID();
export const sum = values => values.reduce((a, b) => a + b, 0);
export const relative = n => n === 0 ? 'E' : n > 0 ? `+${n}` : `−${-n}`;
export const layouts = c => {
  const current = {id:c.layoutId, name:c.layout, pars:c.pars, source:c.source, parsVerified:c.parsVerified};
  const options = (c.layouts || []).map(l => l.id === c.layoutId ? current : l);
  return options.some(l => l.id === c.layoutId) ? options : [current, ...options];
};
export function selectLayout(c, layoutId) {
  const options = clone(layouts(c)), l = options.find(l => l.id === layoutId);
  if (!l) throw Error('Choose a layout on this course.');
  return {...c, layoutId, layout:l.name, pars:l.pars, source:l.source, parsVerified:l.parsVerified, layouts:options};
}
export const newCourse = () => ({id:id(),name:'',layout:'Standard',pars:Array(9).fill(3),bundled:false,starred:false,area:'',source:'',parsVerified:true,layoutId:'default',layouts:[]});
export const newBook = courses => ({version:1,courses:clone(courses),players:[],rounds:[],lastPlayers:[],images:[],note:'',catalogSeen:courses.map(c=>c.id)});
export const score = (r,p,h=r.hole) => r.scores[p]?.[h] ?? r.course.pars[h];
export const counts = (r,p,h) => r.recorded.includes(h) || (r.assumeCurrentPar !== false && h === r.hole) || r.scores[p]?.[h] != null;
export const total = (r,p) => sum(r.course.pars.map((_,h) => counts(r,p,h) ? score(r,p,h) : 0));
export const delta = (r,p) => sum(r.course.pars.map((par,h) => counts(r,p,h) ? score(r,p,h)-par : 0));
export function setScore(r,p,h,value) {
  if (!r.players.includes(p) || h < 0 || h >= r.course.pars.length || !Number.isInteger(value) || value < 1 || value > 30) throw Error('Use a score from 1 to 30.');
  const row = r.scores[p] ||= Array(r.course.pars.length).fill(null);
  row[h] = value;
  if (r.players.every(p=>r.scores[p]?.[h] != null) && !r.recorded.includes(h)) r.recorded.push(h);
  r.recorded.sort((a,b)=>a-b);
}
export function commitHole(r) {
  if (!r.players.length) throw Error('Add a player to score this hole.');
  r.players.forEach(p => setScore(r,p,r.hole,score(r,p)));
}
export function nextHole(r) {
  commitHole(r);
  r.hole = r.hole < r.course.pars.length-1 ? r.hole+1 : r.course.pars.findIndex((_,h)=>!r.recorded.includes(h));
  if (r.hole < 0) r.hole=r.course.pars.length-1;
  delete r.joinHole; delete r.joining;
}
export function endRound(b) {
  const r=b.active;
  if (!r) return;
  if (r.players.length) {
    commitHole(r);
    r.assumeCurrentPar=false;
    if (r.recorded.length === r.course.pars.length) r.finished=Date.now();
    b.rounds.push(r);
  }
  b.lastPlayers=[...r.players]; b.lastCourse=r.course.id;
  delete b.active;
}
export function startRound(b,c) {
  if (!c.name.trim() || !c.parsVerified) throw Error('Name this course and check its pars before starting.');
  endRound(b);
  const roster=b.players.filter(p=>!p.removed).map(p=>p.id);
  const players=b.lastPlayers.filter(p=>roster.includes(p));
  if (!players.length && roster.includes(b.me)) players.push(b.me);
  b.active={id:id(),course:clone(c),players,hole:0,scores:{},recorded:[],started:Date.now(),parChanges:{},assumeCurrentPar:true};
  b.lastCourse=c.id;
}
export function addPlayer(r,p) {
  if(r.players.includes(p)) return;
  r.players.push(p);
  r.scores[p]=r.course.pars.map((par,h)=>r.recorded.includes(h)?par:null);
}
export function replacePlayer(r,index,p) {
  const old=r.players[index], at=r.players.indexOf(p);
  if(at>=0) [r.players[index],r.players[at]]=[r.players[at],r.players[index]];
  else {r.players[index]=p; r.scores[p]=r.scores[old] || Array(r.course.pars.length).fill(null); delete r.scores[old];}
}
export function removePlayer(r,p) {
  r.players=r.players.filter(x=>x!==p); delete r.scores[p];
  if(!r.players.length) r.recorded=[];
}
export function result(s,p) {
  const d=s-p;
  return s===1 && p>1?'ace':d<=-2?'eagle':d===-1?'birdie':d===0?'par':d===1?'bogey':d===2?'double':'triple';
}
function require(ok,message) {if(!ok) throw Error(message);}
const integer=(n,min,max)=>Number.isInteger(n)&&n>=min&&n<=max;
const text=v=>typeof v==='string';
function ids(items) {
  require(Array.isArray(items)&&items.every(v=>text(v)&&v.trim()&&!['__proto__','constructor','prototype'].includes(v))&&new Set(items).size===items.length,'Missing or duplicate scorebook identities.');
}
function validCourse(c,draft=false) {
  require(c&&typeof c==='object'&&text(c.id)&&c.id.trim()&&text(c.layoutId)&&c.layoutId.trim()&&text(c.name)&&(draft||c.name.trim())&&text(c.layout),'Invalid course identity or name.');
  const pars=p=>require(Array.isArray(p)&&p.length>=1&&p.length<=36&&p.every(n=>integer(n,1,9)),'Use 1–36 holes with pars from 1 to 9.');
  pars(c.pars);
  require(Array.isArray(c.layouts),'Missing course layouts.'); ids(c.layouts.map(l=>l.id));
  c.layouts.forEach(l=>{require(text(l.name)&&text(l.source)&&typeof l.parsVerified==='boolean','Invalid layout.'); pars(l.pars);});
  for(const key of ['bundled','starred','parsVerified']) require(typeof c[key]==='boolean',`Invalid course ${key}.`);
  for(const key of ['source','area']) require(text(c[key]),`Invalid course ${key}.`);
  if(c.lat!=null||c.lon!=null) require(Number.isFinite(c.lat)&&Math.abs(c.lat)<=90&&Number.isFinite(c.lon)&&Math.abs(c.lon)<=180,'Invalid course location.');
}
export function validateBook(b) {
  require(b&&b.version===1&&Array.isArray(b.courses)&&Array.isArray(b.players)&&Array.isArray(b.rounds),'Unsupported scorebook version.');
  ids(b.courses.map(c=>c.id)); ids(b.players.map(p=>p.id));
  b.courses.forEach(c=>validCourse(c)); if(b.draft) validCourse(b.draft,true);
  b.players.forEach(p=>require(text(p.name)&&(p.removed==null||typeof p.removed==='boolean'),'Invalid player.'));
  const rounds=[...b.rounds,...(b.active?[b.active]:[])]; ids(rounds.map(r=>r.id));
  const players=new Set(b.players.map(p=>p.id));
  rounds.forEach(r=>{
    validCourse(r.course); ids(r.players); require(r.players.every(p=>players.has(p)),'A round refers to an unknown player.');
    require(integer(r.hole,0,r.course.pars.length-1)&&Array.isArray(r.recorded)&&new Set(r.recorded).size===r.recorded.length&&r.recorded.every(h=>integer(h,0,r.course.pars.length-1)),'Invalid round hole.');
    require(r.scores&&typeof r.scores==='object'&&!Array.isArray(r.scores),'Invalid round scores.');
    Object.entries(r.scores).forEach(([p,row])=>require(r.players.includes(p)&&Array.isArray(row)&&row.length===r.course.pars.length&&row.every(s=>s===null||integer(s,1,30)),'Invalid round scores.'));
    require(r.recorded.every(h=>r.players.length&&r.players.every(p=>r.scores[p]?.[h]!=null)),'A recorded hole is missing scores.');
    require(Number.isSafeInteger(r.started)&&(r.finished==null||Number.isSafeInteger(r.finished)),'Invalid round date.');
    require(r.finished==null||r.recorded.length===r.course.pars.length,'A completed round has unplayed holes.');
    require(r.assumeCurrentPar==null||typeof r.assumeCurrentPar==='boolean','Invalid current-hole scoring mode.');
    require(r.parChanges&&Object.entries(r.parChanges).every(([h,p])=>/^\d+$/.test(h)&&integer(+h,0,r.course.pars.length-1)&&integer(p,1,9)),'Invalid par changes.');
    require(r.joinHole==null||r.joinHole===r.hole,'Invalid player-entry position.');
    if(r.joining) {ids(r.joining);require(r.joining.every(p=>r.players.includes(p)),'Invalid joining players.');}
  });
  require(!b.active?.finished,'The active round is already finished.');
  ids(b.lastPlayers);require(b.lastPlayers.every(p=>players.has(p))&&(!b.me||players.has(b.me)),'Invalid remembered group.');
  require(Array.isArray(b.images)&&b.images.length<=4&&new Set(b.images).size===b.images.length&&b.images.every(n=>text(n)&&/^[A-Za-z0-9_-]+\.jpg$/.test(n))&&text(b.note)&&Array.isArray(b.catalogSeen)&&b.catalogSeen.every(text),'Invalid course draft attachments.');
  return b;
}
export function decodeArchive(raw) {
  require(new TextEncoder().encode(raw).length<=24*1024*1024,'Scorebook exceeds the 24 MB restore limit.');
  const a=JSON.parse(raw);
  require(a.format==='acecard-scorebook'&&a.version===1,'Choose an Ace Card scorebook archive (version 1).');
  validateBook(a.book);
  require(a.photos&&typeof a.photos==='object'&&Object.keys(a.photos).length===a.book.images.length&&a.book.images.every(n=>Object.hasOwn(a.photos,n)),'Draft photos do not match the scorebook.');
  Object.values(a.photos).forEach(s=>require(text(s)&&s.length>0&&s.length<=5592408&&/^(?:[A-Za-z0-9+/]{4})*(?:[A-Za-z0-9+/]{2}==|[A-Za-z0-9+/]{3}=)?$/.test(s)&&atob(s).length<=4*1024*1024,'Invalid draft photo or photo exceeds 4 MB.'));
  return a;
}
export function encodeArchive(book,photos={}) {
  const raw=JSON.stringify({format:'acecard-scorebook',version:1,book,photos});
  decodeArchive(raw); return raw;
}
