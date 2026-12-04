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
test('mid-round replacement retains slot scores; new players start on recorded par',()=>{
  const b=fixture(),r=b.active;M.setScore(r,'alex',0,2);M.commitHole(r);
  b.players.push({id:'jo',name:'Jo'});M.replacePlayer(r,0,'jo');assert.equal(M.score(r,'jo',0),2);assert.equal(r.scores.alex,undefined);
  M.addPlayer(r,'alex');assert.equal(M.score(r,'alex',0),3);M.replacePlayer(r,0,'sam');assert.deepEqual(r.players,['sam','jo','alex']);assert.equal(M.score(r,'jo',0),2);M.validateBook(b);
});
test('archive round trip retains active, null scores, drafts and embedded photos',()=>{
  const b=fixture();b.draft=M.newCourse();b.images=['draft.jpg'];b.note='Pars on the sign';
  const a=M.decodeArchive(M.encodeArchive(b,{'draft.jpg':btoa('jpeg fixture')}));assert.deepEqual(a.book,b);assert.equal(a.photos['draft.jpg'],btoa('jpeg fixture'));
});
test('archive rejects corrupt score contracts before replacement',()=>{
  for(const corrupt of [b=>b.active.scores.alex=[3],b=>b.active.recorded=[0],b=>b.active.course.pars=[3.5],b=>b.active.players.push('unknown'),b=>b.active.finished=Date.now(),b=>b.players.push({id:'alex',name:'Duplicate'})]){
    const b=fixture();corrupt(b);assert.throws(()=>M.decodeArchive(JSON.stringify({format:'acecard-scorebook',version:1,book:b,photos:{}})));
  }
});
