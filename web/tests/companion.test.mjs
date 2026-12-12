import test from 'node:test';
import assert from 'node:assert/strict';
import * as M from '../model.mjs';
import {displayLayout, useLanguage, t} from '../language.mjs';
import {nearby} from '../location.mjs';

function game(){
  const c={...M.newCourse(), name:'History', layout:'Main', id:'uppland-sigtuna', bundled:true};
  const b=M.newBook([c]);
  b.players=[{id:'a',name:'Settings'},{id:'b',name:'Courses'}];
  b.lastPlayers=['a','b'];M.startRound(b,c);
  return b;
}

test('Localized catalog names, choices and history never rewrite player data or archive identifiers',()=>{
  const b=game();M.endRound(b);
  const bytes=M.encodeArchive(b);
  try{
    useLanguage('sv');
    assert.equal(t('Settings'),'Inställningar');
    assert.equal(displayLayout(b.courses[0]),'Huvudslingan');
    assert.equal(displayLayout({...b.courses[0],bundled:false}),'Main');
    assert.equal(displayLayout(b.courses[0],{id:'custom',name:'Main'}),'Main');
    assert.equal(M.historyChoices(b,'courses')[0].detail,'Huvudslingan');
    assert.deepEqual(M.historyChoices(b,'players').map(p=>p.name),['Courses','Settings']);
    assert.equal(M.encodeArchive(b),bytes);
  }finally{useLanguage('en');}
  assert.equal(displayLayout(b.courses[0]),'Main');
});
test('Nearby uses the same one-kilometre range and accuracy cutoffs as native',()=>{
  const point={lat:59,lon:17};
  assert.ok(nearby(point,{...point,accuracy:1000}));
  assert.ok(!nearby(point,{...point,accuracy:1001}));
  assert.ok(!nearby(point,{...point,lat:59.01,accuracy:10}));
  assert.ok(!nearby({},point));
  assert.ok(!nearby(point,null));
});
test('Score dots omit current assumptions and gaps, and cover one player’s entered holes in course order',()=>{
  const {active:r}=game();
  assert.deepEqual(M.scoredHoles(r,'a'),[]);
  M.setScore(r,'a',6,2);
  assert.deepEqual(M.scoredHoles(r,'a'),[6]);
  assert.deepEqual(M.scoredHoles(r,'b'),[]);
  M.nextHole(r);
  assert.deepEqual(M.scoredHoles(r,'a'),[0,6]);
  assert.deepEqual(M.scoredHoles(r,'b'),[0]);
});
test('Retry belongs to the original score, round, player and par even across intervening edits',()=>{
  const b=game(),r=b.active;
  const edit={rid:r.id,p:'a',saved:false,h:2,par:3,original:null,intended:4};
  M.setScore(r,'b',2,5);
  r.course.pars[2]=4;
  assert.equal(M.scoreTarget(b,edit),null);
  r.course.pars[2]=3;
  M.applyScore(b,edit);
  assert.equal(M.score(r,'a',2),4);assert.equal(M.score(r,'b',2),5);
  assert.throws(()=>M.applyScore(b,edit));
  M.endRound(b);
  assert.equal(M.scoreTarget(b,{...edit,original:4}),null);
  M.applyScore(b,{...edit,saved:true,original:4,intended:3});
  assert.equal(M.score(r,'a',2),3);M.validateBook(b);
});
test('A mid-round replacement or removal keeps Android’s joining list valid',()=>{
  const b=game(),r=b.active;
  M.nextHole(r);r.joinHole=r.hole;r.joining=[];
  b.players.push({id:'c',name:'Kim'},{id:'d',name:'Robin'});
  M.addPlayer(r,'c');assert.deepEqual(r.joining,['c']);
  M.replacePlayer(r,2,'d');assert.deepEqual(r.joining,['d']);assert.equal(M.score(r,'d',0),3);
  M.removePlayer(r,'d');assert.deepEqual(r.joining,[]);
  M.decodeArchive(M.encodeArchive(b));
});
