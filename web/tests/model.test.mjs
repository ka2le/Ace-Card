import {test} from 'node:test';
import assert from 'node:assert/strict';
import {readFile} from 'node:fs/promises';
import * as M from '../model.mjs';
const catalog=JSON.parse(await readFile(new URL('../catalog.json',import.meta.url)));
function fixture(){const b=M.newBook(catalog);b.players=[{id:'alex',name:'Alex'},{id:'sam',name:'Sam'}];b.lastPlayers=['alex','sam'];M.startRound(b,{...M.newCourse(),name:'Meadow',pars:[3,4,3]});return b;}
test('bundled catalog contains the researched layouts and pars',()=>{
  assert.equal(catalog.length,16);assert.equal(catalog.reduce((n,c)=>n+M.layouts(c).length,0),22);
  M.validateBook(M.newBook(catalog));
  assert.deepEqual(M.selectLayout(catalog.find(c=>c.id==='uppland-ultuna'),'competition-x').pars,[3,4,3,3,4,3,3,3,3,4,3,3,3,4,3,3,3,3,3,3]);
  assert.equal(M.sum(M.selectLayout(catalog[0],'green-robo').pars),55);
});
test('group scoring counts only entered holes and displayed par; jumping leaves gaps',()=>{
  const b=fixture(),r=b.active;assert.equal(M.total(r,'alex'),3);
  M.setScore(r,'alex',0,2);M.nextHole(r);assert.equal(M.total(r,'alex'),6);assert.deepEqual(r.recorded,[0]);
  r.hole=2;assert.equal(M.total(r,'alex'),5);M.nextHole(r);assert.equal(r.hole,1);assert.deepEqual(r.recorded,[0,2]);
  M.endRound(b);assert.ok(b.rounds[0].finished);assert.equal(M.total(b.rounds[0],'alex'),9);M.validateBook(b);
});
test('partial rounds retain actual totals and historical snapshots',()=>{
  const b=fixture();M.endRound(b);const saved=b.rounds[0];assert.equal(saved.finished,undefined);assert.equal(M.total(saved,'alex'),3);
  b.courses.push({...saved.course});b.courses.at(-1).pars=[5];assert.deepEqual(saved.course.pars,[3,4,3]);M.validateBook(b);
});
test('active course corrections retain results relative to par and protect recorded holes',()=>{
  const b=fixture(),r=b.active;M.setScore(r,'alex',0,2);M.commitHole(r);
  const edited=M.clone(r.course);edited.pars=[4,4,3];M.reviseCourse(r,edited);
  assert.equal(M.score(r,'alex',0),3);assert.equal(M.delta(r,'alex'),-1);assert.deepEqual(r.parChanges,{0:3});
  const before=M.clone(r),short=M.clone(edited);short.pars=[4];r.hole=2;M.setScore(r,'alex',2,3);
  const recorded=M.clone(r);assert.throws(()=>M.reviseCourse(r,short),/Hole 3 has recorded scores/);assert.deepEqual(r,recorded);
  M.reviseCourse(before,{...edited,pars:[3,4,3]});assert.deepEqual(before.parChanges,{});assert.equal(M.score(before,'alex',0),2);
});
test('mid-round replacement retains slot scores; new players start on recorded par',()=>{
  const b=fixture(),r=b.active;M.setScore(r,'alex',0,2);M.commitHole(r);
  b.players.push({id:'jo',name:'Jo'});M.replacePlayer(r,0,'jo');assert.equal(M.score(r,'jo',0),2);assert.equal(r.scores.alex,undefined);
  M.addPlayer(r,'alex');assert.equal(M.score(r,'alex',0),3);M.replacePlayer(r,0,'sam');assert.deepEqual(r.players,['sam','jo','alex']);assert.equal(M.score(r,'jo',0),2);M.validateBook(b);
});
test('archive round trip retains active, null scores, drafts and embedded photos',()=>{
  const b=fixture();b.draft=M.newCourse();b.images=['draft.jpg'];b.note='Pars on the sign';
  const a=M.decodeArchive(M.encodeArchive(b,{'draft.jpg':btoa('jpeg fixture')}));assert.deepEqual(a.book,b);assert.equal(a.photos['draft.jpg'],btoa('jpeg fixture'));
});
test('imported existing-course draft updates in place and retains an incomplete edit',()=>{
  const b=fixture(),existing=M.clone(b.active.course);b.courses.push(existing);
  b.draft={...M.clone(existing),name:'Edited meadow',pars:[4,4,3]};
  M.setScore(b.active,'alex',0,2);M.applyCourseDraft(b);
  assert.equal(b.courses.at(-1).name,'Edited meadow');assert.equal(M.score(b.active,'alex',0),3);
  b.draft.name='';M.applyCourseDraft(b);assert.equal(b.courses.at(-1).name,'Edited meadow');assert.equal(b.draft.name,'');
  b.draft.name='Edited meadow';M.applyCourseDraft(b,true);
  assert.equal(b.courses.filter(c=>c.id===existing.id).length,1);assert.equal(b.draft,undefined);M.validateBook(b);
});
test('course drafts retain unsafe active-round edits for correction without changing scores',()=>{
  const b=fixture();b.courses.push(M.clone(b.active.course));M.setScore(b.active,'alex',2,4);
  b.draft={...M.clone(b.active.course),pars:[3]};const before=M.clone(b.active);
  M.applyCourseDraft(b);assert.deepEqual(b.active,before);assert.equal(b.draft.pars.length,1);
  assert.match(M.courseDraftProblem(b),/Hole 3 has recorded scores/);assert.throws(()=>M.applyCourseDraft(b,true),/Hole 3/);
  b.draft.pars=[3,4,3];M.applyCourseDraft(b,true);M.validateBook(b);
});
test('archive rejects corrupt score contracts before replacement',()=>{
  for(const corrupt of [b=>b.active.scores.alex=[3],b=>b.active.recorded=[0],b=>b.active.course.pars=[3.5],b=>b.active.players.push('unknown'),b=>b.active.finished=Date.now(),b=>b.players.push({id:'alex',name:'Duplicate'})]){
    const b=fixture();corrupt(b);assert.throws(()=>M.decodeArchive(JSON.stringify({format:'acecard-scorebook',version:1,book:b,photos:{}})));
  }
});
test('history filters retain course identities across layouts and combine alternatives',()=>{
  const b=fixture();M.endRound(b);const first=M.clone(b.rounds[0]);
  first.id='r-two';first.course.layout='Blue tees';first.started++;b.rounds.push(first);
  const other=M.clone(first);other.id='r-three';other.course.id='different';other.course.name='Other';other.players=['sam'];other.scores={sam:other.scores.sam};b.rounds.push(other);
  b.players.find(p=>p.id==='alex').removed=true;
  const choices=M.historyChoices(b,'courses');assert.equal(choices.length,2);
  assert.equal(choices.find(c=>c.id===first.course.id).detail,'Standard · Blue tees');
  assert.equal(M.historyChoices(b,'players').find(p=>p.id==='alex').detail,'Removed player');
  assert.equal(M.historyMatching(b,[first.course.id],['alex']).length,2);
  assert.equal(M.historyMatching(b,[first.course.id,'different'],['sam']).length,3);
  assert.deepEqual(M.historyMatching(b,['different'],['alex']),[]);
});
