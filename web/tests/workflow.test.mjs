import {test} from 'node:test';
import assert from 'node:assert/strict';
import * as M from '../model.mjs';
import {planUDisc} from '../udisc.mjs';

function fixture(){
  const c={...M.newCourse(),name:'Pine Ridge',layout:'North',pars:[3,4,3]};
  const b=M.newBook([c]);
  b.players=[{id:'a',name:'Alex Berg'},{id:'b',name:'Alex Bergstrom'}];
  b.lastPlayers=['a','b'];
  M.startRound(b,c);
  return b;
}

test('only entered scores count on the card and only visited gaps are flagged',()=>{
  const b=fixture(),r=b.active;
  M.nextHole(r);
  assert.equal(M.total(r,'a'),7);
  assert.equal(M.recordedTotal(r,'a'),3);
  assert.ok(M.estimatesPar(r,'a'));
  M.jump(r,2);
  assert.ok(M.incomplete(r,1));
  assert.ok(!M.incomplete(r,2));
  M.jump(r,1);M.setScore(r,'a',1,3);
  assert.ok(!M.estimatesPar(r,'a'));
  assert.ok(M.incomplete(r,1));
  M.commitHole(r);
  assert.deepEqual(r.skipped,[2]);
  assert.deepEqual(M.decodeArchive(M.encodeArchive(b)).book,b);
});

test('undo restores the cleared score without reverting independent corrections',()=>{
  const b=fixture();M.endRound(b);
  const r=b.rounds[0],undo=M.clearScore(r,'a',0);
  assert.equal(M.total(r,'a'),0);
  assert.equal(M.total(r,'b'),3);
  assert.deepEqual(r.recorded,[]);
  assert.ok(M.incomplete(r,0));
  M.setScore(r,'b',0,4);M.applyScore(b,undo);
  assert.equal(M.total(r,'b'),4);
  assert.deepEqual(r.recorded,[0]);
  assert.ok(!M.incomplete(r,0));
  assert.throws(()=>M.applyScore(b,undo));
});

test('switching course fills only missing scores on the current hole when requested',()=>{
  for(const fill of [true,false]){
    const b=fixture(),r=b.active;
    M.nextHole(r);M.setScore(r,'a',1,2);
    M.startRound(b,{...M.newCourse(),name:'Meadow'},fill);
    assert.equal(r.scores.a[1],2);
    assert.equal(r.scores.b[1],fill?4:null);
    assert.equal(M.total(r,'b'),fill?7:3);
    assert.equal(r.recorded.length,fill?2:1);
    assert.throws(()=>M.resumeRound(b,r.id));
    M.validateBook(b);
  }
});

test('resumed history preserves the original roster, layout and chronological position',()=>{
  const b=fixture(),r=b.active;
  r.started=100;
  M.nextHole(r);M.jump(r,2);M.endRound(b);
  b.rounds.push({...M.clone(r),started:200,id:'later'});
  b.players[0].removed=true;
  M.resumeRound(b,r.id);
  assert.equal(b.active.hole,1);
  assert.ok(b.active.resumed);
  M.openDraft(b,b.courses[0]);b.draft.pars=[5,4,3];M.applyCourseDraft(b,true);
  assert.equal(b.active.course.pars[0],3);
  assert.equal(b.courses[0].pars[0],5);
  assert.deepEqual(M.decodeArchive(M.encodeArchive(b)).book,b);
  M.endRound(b);
  assert.deepEqual(b.rounds.map(r=>r.id),[r.id,'later']);
  assert.deepEqual(b.rounds[0].players,['a','b']);
  assert.ok(b.rounds[0].finished);
  assert.throws(()=>M.clearScore(r,'a',0));
  assert.throws(()=>M.resumeRound(b,r.id));
  M.validateBook(b);
});

test('comparison groups finished shared cards by layout and exact pars',()=>{
  const b=fixture(),pair=['a','b'];
  for(let i=0;i<5;i++){
    if(!b.active)M.startRound(b,b.courses[0]);
    const r=b.active;r.started=i+1;
    if(i===3)r.course.pars=[4,3,3];
    if(i===4)r.course.layoutId='east';
    M.setScore(r,'a',0,[3,4,3,4,3][i]);
    M.setScore(r,'b',0,[6,3,3,4,3][i]);
    M.nextHole(r);M.nextHole(r);M.endRound(b);
  }
  M.startRound(b,b.courses[0]);M.endRound(b);
  M.startRound(b,b.courses[0]);M.removePlayer(b.active,'a');M.endRound(b);
  assert.equal(M.historyMatching(b,[],pair).length,7);
  assert.equal(M.historyMatching(b,[],pair,true).length,6);
  const series=M.comparePlayers(b,[],pair);
  assert.equal(series.length,3);
  const north=series.find(s=>s.matches.length>1);
  assert.deepEqual(north.wins,[1,1]);
  assert.equal(north.ties,1);
  assert.deepEqual(north.matches.map(m=>m.margin),[0,-1,3]);
  assert.deepEqual(north.matches.map(m=>m.swing),[1,-4,undefined]);
  assert.deepEqual(M.comparePlayers(b,['other'],pair),[]);
});

test('matching names and initials retain distinct labels and colours after reordering',()=>{
  const b=fixture();
  b.players.push({id:'c',name:'Robin Lindberg Andersson'},{id:'d',name:'Robin Lindberg Axelsson'},{id:'e',name:'Alex Berg'});
  const labels=M.playerLabels(b.players);
  for(const field of ['code','full'])assert.equal(new Set([...labels.values()].map(l=>l[field])).size,b.players.length);
  M.anchorPlayerTints(b.players);b.players.reverse();
  assert.deepEqual(M.playerLabels(M.decodeArchive(M.encodeArchive(b)).book.players),labels);
  assert.equal(M.playerLabels(b.players,['a','c']).get('c').slot,labels.get('c').slot);
});

test('independent drafts keep their own photos and notes in Android version 1 archives',()=>{
  const b=fixture(),photos={'sign.jpg':btoa('sign'),'other.jpg':btoa('other')};
  M.openDraft(b);b.draft.name='New park';b.note='North sign';b.images=['sign.jpg'];
  const first=b.draft.id;
  M.openDraft(b,b.courses[0]);b.draft.name='';b.note='Other sign';b.images=['other.jpg'];
  assert.deepEqual(M.decodeArchive(M.encodeArchive(b,photos)).book,b);
  assert.throws(()=>M.encodeArchive(b,{'other.jpg':photos['other.jpg']}));
  M.openDraft(b);assert.equal(b.draft.id,first);assert.equal(b.note,'North sign');
  M.applyCourseDraft(b,true);
  assert.equal(b.draft.name,'');assert.equal(b.note,'Other sign');
  assert.deepEqual(M.allImages(b),['other.jpg']);
});

test('archive validation rejects overlapping skips, invalid resumed state and duplicate photos',()=>{
  const b=fixture();M.endRound(b);
  const r=b.rounds[0];r.skipped=[0];
  assert.throws(()=>M.encodeArchive(b));
  r.skipped=[1];r.resumed=true;
  assert.throws(()=>M.encodeArchive(b));
  delete r.resumed;
  b.images=['sign.jpg'];b.otherDrafts=[{course:M.newCourse(),images:['sign.jpg'],note:''}];
  assert.throws(()=>M.encodeArchive(b,{'sign.jpg':btoa('sign')}));
});

test('a resumed UDisc card still prevents a duplicate import',()=>{
  const csv='PlayerName,CourseName,LayoutName,Date,Total,Hole1,Hole2,Hole3\n'+
    'Par,Meadow,Main,2026-12-01 0930,10,3,4,3\nAlex,Meadow,Main,2026-12-01 0930,6,2,4,0';
  const b=planUDisc(csv,M.newBook([])).after;
  M.resumeRound(b,b.rounds[0].id);
  const plan=planUDisc(csv,b);
  assert.equal(plan.duplicates,1);
  assert.equal(plan.rounds.length,0);
});
