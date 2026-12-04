import {test} from 'node:test';
import assert from 'node:assert/strict';
import {createHash} from 'node:crypto';
import {planUDisc,sourceId,timestamp,csv} from '../udisc.mjs';
import {newBook,validateBook,total} from '../model.mjs';
const header='PlayerName,CourseName,LayoutName,Date,Total,Hole1,Hole2,Hole3\n';
const sample=header+'Par,Meadow,Main,2026-12-01 0930,10,3,4,3\nAlex,Meadow,Main,2026-12-01 0930,9,2,4,3\nSam,Meadow,Main,2026-12-01 0930,11,3,4,4';
test('source IDs match native Java name UUID bytes, including UTF-8',()=>{
  for(const s of ['round\0meadow\0main\u00002026-12-01T09:30','Åke\0Ultuna','']){
    const hash=createHash('md5').update(s).digest();hash[6]=(hash[6]&15)|48;hash[8]=(hash[8]&63)|128;
    const h=hash.toString('hex');assert.equal(sourceId(s),`udisc-${h.slice(0,8)}-${h.slice(8,12)}-${h.slice(12,16)}-${h.slice(16,20)}-${h.slice(20)}`);
  }
});
test('UDisc merge preserves active scores, imports historical pars and skips edited duplicates',()=>{
  const before=newBook([]),plan=planUDisc(sample,before);assert.equal(plan.rounds.length,1);assert.equal(plan.newCourses,1);assert.equal(plan.newPlayers,2);assert.deepEqual(before.courses,[]);validateBook(plan.after);
  const r=plan.rounds[0];assert.ok(r.finished);assert.equal(total(r,r.players[0]),9);r.scores[r.players[0]][0]=5;
  const again=planUDisc(sample,plan.after);assert.equal(again.rounds.length,0);assert.equal(again.duplicates,1);
});
test('partial scores stay null, missing pars and total conflicts leave no orphan data',()=>{
  const partial=planUDisc(sample.replace('9,2,4,3','6,2,4,0'),newBook([]));assert.equal(partial.rounds[0].finished,undefined);assert.equal(partial.rounds[0].scores[partial.rounds[0].players[0]][2],null);validateBook(partial.after);
  for(const text of [sample.replace('9,2,4,3','99,2,4,3'),header+sample.split('\n').slice(2).join('\n')]){
    const p=planUDisc(text,newBook([]));assert.equal(p.rounds.length,0);assert.equal(p.after.courses.length,0);assert.equal(p.after.players.length,0);assert.equal(p.problems.length,1);
  }
});
test('RFC CSV quotes, BOM and semicolon exports are accepted',()=>{
  const p=planUDisc('\uFEFF'+sample.replaceAll(',',';').replaceAll('Meadow','"Meadow; Park"'),newBook([]));assert.equal(p.rounds.length,1);assert.equal(p.rounds[0].course.name,'Meadow; Park');
  assert.equal(csv('a,b\n"A\nB","a""b"')[1].cells[1],'a"b');assert.throws(()=>csv('a,b\n"unclosed'));
});
test('date canonicalization matches Java local and instant forms',()=>{
  assert.equal(timestamp('2026-12-01 0930').canonical,'2026-12-01T09:30');
  assert.equal(timestamp('2026-12-01T09:30:00.1').canonical,'2026-12-01T09:30:00.100');
  assert.equal(timestamp('2026-12-01T09:30:00+02:00').canonical,'2026-12-01T07:30:00Z');
  assert.throws(()=>timestamp('2026-02-31 0930'));
});
