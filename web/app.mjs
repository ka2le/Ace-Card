import * as M from './model.mjs';
import {openStore} from './storage.mjs';
import {planUDisc} from './udisc.mjs';
const $=s=>document.querySelector(s), main=$('#main');
const esc=s=>String(s??'').replace(/[&<>"']/g,c=>({'&':'&amp;','<':'&lt;','>':'&gt;','"':'&quot;',"'":'&#39;'}[c]));
const attr=(key,value)=>`${key}="${esc(value)}"`;
const button=(text,action,options='')=>`<button type="button" data-action="${action}" ${options}>${text}</button>`;
const primary=(text,action,options='')=>button(`${text}<span class="disc" aria-hidden="true"></span>`,action,`class="primary" ${options}`);
const field=(label,value,type,options='')=>`<label><span class="field-label">${label}</span><input type="${type}" value="${esc(value)}" ${options}></label>`;
const date=n=>new Intl.DateTimeFormat(undefined,{dateStyle:'medium',timeStyle:'short'}).format(n);
const colors=['#dce7ef','#f1e6d3','#dde9d9','#f1deda','#e7e1ef','#eae7d1'];
const holes=['#c9d8c5','#e3d3bc','#c4d3dc','#d9c6c0','#cfd6b8','#d2cadc','#e2dab0','#bfd3cf','#dccab5','#c8cfda','#d6d9c2','#e0c9c4','#c2d5c2','#d8d0be','#c6d6e0','#ddd2c9','#cbd3be','#d3cdd8'];
let ui;try{ui=JSON.parse(localStorage.getItem('acecard-web-ui-v1'))||{};}catch{ui={};}
ui={view:'courses',query:'',open:{},...ui};
let store, snapshot, book, queue=Promise.resolve(), undo, review, importFailure='', failure='', notice='', offline='Preparing offline files…';
function saveUI(){try{localStorage.setItem('acecard-web-ui-v1',JSON.stringify(ui));}catch{/* Book storage is checked separately. */}}
function notify(message){notice=message;showNotice();}
function showNotice(){const n=$('#notice');n.hidden=!notice;n.innerHTML=notice?`<span>${esc(notice)}</span>${undo?button('Undo','undo'):''}${button('Dismiss','dismiss','aria-label="Dismiss message"')}`:'';}
function showError(message){failure=message;$('#error').hidden=!message;$('#error').innerHTML=message?`${esc(message)} ${button('Reload saved scores','reload')}`:'';}
function change(fn,{render:rerender=true,undoLabel}={}) {
  queue=queue.then(async()=>{
    const before=M.clone(snapshot), next=M.clone(snapshot);
    try{
      await fn(next.book,next);
      M.validateBook(next.book);
      next.revision=(snapshot.revision||0)+1;
      await store.write(next,snapshot.revision||0);
      snapshot=next;book=next.book;undo=undoLabel?before:null;notice=undoLabel||'';
      showError('');showNotice();
      if(rerender)render();
      return true;
    }catch(e){showError(e.message);if(rerender)render();return false;}
  });return queue;
}
function navigate(view){ui.view=view;ui.editScore=null;saveUI();if(location.hash.slice(1)!==view)location.hash=view;else render();window.scrollTo(0,0);}
function playerName(p){return book.players.find(x=>x.id===p)?.name||'Unnamed player';}
function avatar(p,index){const name=playerName(p), words=name.trim().split(/\s+/), initials=words.length>1?words[0][0]+words[1][0]:name.slice(0,2);return `<span class="avatar" style="background:${colors[index%colors.length]}">${esc(initials.toUpperCase())}</span>`;}
function mark(s,p){return `<span class="scoremark ${M.result(s,p)}" aria-label="${s} throws, ${M.relative(s-p)} to par">${s}</span>`;}
function stepper(r,p,h,scope='live',context=scope){
  const s=M.score(r,p,h), data=`data-player="${esc(p)}" data-hole="${h}" data-round="${esc(r.id)}" data-scope="${scope}"`;
  return `<div class="stepper">${button('−','score',`${data} data-delta="-1" data-focus="step-${context}-${esc(r.id)}-${esc(p)}-${h}-minus" aria-label="Subtract a throw for ${esc(playerName(p))}, hole ${h+1}" ${s<=1?'disabled':''}`)}${mark(s,r.course.pars[h])}${button('+','score',`${data} data-delta="1" data-focus="step-${context}-${esc(r.id)}-${esc(p)}-${h}-plus" aria-label="Add a throw for ${esc(playerName(p))}, hole ${h+1}" ${s>=30?'disabled':''}`)}</div>`;
}
function summary(b){return `${b.rounds.length} saved round${b.rounds.length===1?'':'s'} (${b.rounds.filter(r=>!r.finished).length} partial), ${b.courses.length} courses, ${b.players.length} players${b.active?`, active round on ${b.active.course.name}`:''}${b.draft?', one course draft':''}${b.images.length?`, ${b.images.length} draft photos`:''}.`;}
function courseEditor(c,isDraft=false){
  const cid=isDraft?'draft':c.id, ref=isDraft?'draft':`saved-${c.id}`;
  return `<div class="editor">
    <div class="editor-tools">${field('Layout name',c.layout,'text',`data-field="layout-name" data-course="${esc(cid)}" data-draft="${isDraft}" data-focus="layout-${esc(ref)}" maxlength="200"`)}${field('Holes',c.pars.length,'number',`data-field="holes" data-course="${esc(cid)}" data-draft="${isDraft}" data-focus="holes-${esc(ref)}" min="1" max="36" inputmode="numeric"`)}</div>
    <div class="pars">${c.pars.map((p,h)=>`<label><span>${h+1}</span><input type="number" value="${p}" min="1" max="9" inputmode="numeric" aria-label="Par for hole ${h+1}" data-field="par" data-course="${esc(cid)}" data-draft="${isDraft}" data-hole="${h}" data-focus="par-${esc(ref)}-${h}"></label>`).join('')}</div>
    <p class="quiet">${c.pars.length} holes · Par ${M.sum(c.pars)}${book.active?.course.id===c.id?' · Changes apply to future rounds. The current scorecard keeps its layout.':''}</p>
    ${!c.parsVerified?button('Use these pars','verify',`data-course="${esc(cid)}" data-draft="${isDraft}"`):''}
    <div class="row">${!isDraft?button('Add layout','add-layout',`data-course="${esc(cid)}" data-draft="${isDraft}"`):''}${!isDraft&&M.layouts(c).length>1?button('Delete this layout','delete-layout',`class="link danger" data-course="${esc(cid)}" data-draft="${isDraft}" aria-label="Delete layout ${esc(c.layout)}"`):''}${isDraft?primary('Add to courses','save-course'):''}</div>
    <div class="row">${!isDraft?`${button('Move up','move-course',`data-course="${esc(cid)}" data-draft="${isDraft}" data-direction="-1" ${book.courses[0].id===c.id?'disabled':''}`)}${button('Move down','move-course',`data-course="${esc(cid)}" data-draft="${isDraft}" data-direction="1" ${book.courses.at(-1).id===c.id?'disabled':''}`)}`:''}${button(isDraft?'Discard draft':'Delete course',isDraft?'discard-draft':'delete-course',`class="link danger" data-course="${esc(cid)}" data-draft="${isDraft}" ${!isDraft&&book.active?.course.id===c.id?'disabled aria-description="End this course’s active round first"':''}`)}</div>
  </div>`;
}
function layoutChoice(c, label='Layout') {
  const options=M.layouts(c);
  return options.length>1?`<label class="field-label">${label}<select class="layout-select" data-field="layout" data-course="${esc(c.id)}" data-focus="layout-select-saved-${esc(c.id)}" aria-label="${label} for ${esc(c.name)}">${options.map(l=>`<option value="${esc(l.id)}" ${l.id===c.layoutId?'selected':''}>${esc(l.name)} · ${l.pars.length} holes · Par ${M.sum(l.pars)}</option>`).join('')}</select></label>`:`<div class="meta">${esc(c.layout)} · ${c.pars.length} holes · Par ${M.sum(c.pars)}</div>`;
}
function courseRow(c,isDraft=false){
  const cid=isDraft?'draft':c.id, ref=isDraft?'draft':`saved-${c.id}`, active=book.active?.course.id===c.id&&!isDraft;
  const displayed=active?book.active.course:c;
  return `<article class="course ${active?'active':''} ${isDraft?'draft':''}" style="${active?`--hole:${holes[book.active.hole%holes.length]}`:''}">
    <div class="course-line"><div class="grow"><input class="title-input" value="${esc(c.name)}" placeholder="Course name" aria-label="${isDraft?'New course name':`Course name: ${esc(c.name)}`}" data-field="course-name" data-course="${esc(cid)}" data-draft="${isDraft}" data-focus="course-${esc(ref)}" maxlength="200">${!isDraft?`<div class="meta quiet">${esc(c.area)}</div>`:''}</div>${!isDraft?button(c.starred?'★':'☆','star',`class="star" aria-label="Favourite ${esc(c.name)}" aria-pressed="${c.starred}" data-course="${esc(cid)}" data-draft="${isDraft}"`):''}</div>
    ${isDraft?courseEditor(c,true):`${active?`<div class="meta">${esc(displayed.layout)} · ${displayed.pars.length} holes · Par ${M.sum(displayed.pars)}</div>`:layoutChoice(c)}
    <div class="par-profile" aria-hidden="true">${displayed.pars.map(p=>`<i style="height:${p*4}px"></i>`).join('')}</div>
    <div class="course-bottom"><span class="quiet">${active?`In play · Hole ${book.active.hole+1}`:!c.parsVerified?'Check pars before playing':''}</span>${active?primary('Continue','continue'):primary(book.active?'Start new':'Start','start',`data-course="${esc(cid)}" data-draft="${isDraft}" ${!c.parsVerified?'disabled aria-description="Open Course options and check the pars first"':''}`)}</div>
    <details class="course-options" data-key="course-options-${esc(cid)}"><summary>Course options</summary>${active&&M.layouts(c).length>1?layoutChoice(c,'Layout for next round'):''}${courseEditor(c)}${/^https?:/.test(c.source)?`<a href="${esc(c.source)}" target="_blank" rel="noopener">Course source</a>`:''}</details>`}
  </article>`;
}
function coursesView(){
  const filtered=book.courses.filter(c=>`${c.name} ${c.area} ${M.layouts(c).map(l=>l.name).join(' ')}`.toLowerCase().includes(ui.query.toLowerCase()));
  const personal=c=>c.starred||!c.bundled||book.active?.course.id===c.id||book.rounds.some(r=>r.course.id===c.id);
  const mine=filtered.filter(personal), explore=filtered.filter(c=>!personal(c));
  return `<div class="page-head"><h1>Courses</h1>${book.draft?button('Go to draft','focus-draft'):button('+ Add course','new-course')}</div><input class="search" type="search" placeholder="Find a course or layout" aria-label="Find a course or layout" value="${esc(ui.query)}" data-field="query" data-focus="course-search">
    <div class="course-grid">${book.draft?courseRow(book.draft,true):''}${mine.map(c=>courseRow(c)).join('')}${mine.length&&explore.length?'<h2 class="section-title">Explore courses</h2>':''}${explore.map(c=>courseRow(c)).join('')}</div>${!filtered.length?`<div class="empty"><p>${book.courses.length?'No courses match this search.':'Add your first course and set its hole pars to start a round.'}</p>${ui.query?button('Clear search','clear-search'):''}</div>`:''}`;
}
function roundLink(r){return `<div class="history-row"><button class="history-open" data-action="open-card" data-round="${esc(r.id)}"><strong>${esc(r.course.name)}</strong><span>${esc(r.course.layout)} · ${esc(date(r.started))}</span><br><span class="${r.finished?'quiet':'partial'}">${r.finished?'Finished':`Partial · ${r.recorded.length}/${r.course.pars.length} holes recorded`}</span><div class="history-scores">${r.players.map(p=>`<span>${esc(playerName(p))}<b class="fig">${M.total(r,p)} (${M.relative(M.delta(r,p))})</b></span>`).join('')}</div></button></div>`;}
function playersView(){
  const roster=book.players.filter(p=>!p.removed);
  return `<div class="page-head"><h1>Players</h1></div><form class="inline-create" data-form="player"><input name="name" placeholder="Player name" aria-label="New player name" maxlength="200" required value="${esc(ui.newPlayer||'')}" data-field="new-player" data-focus="new-player">${button('+ Add player','submit-player')}</form>
  ${!roster.length?'<div class="empty"><p>Add the people you play with. Choose your group when starting a round.</p></div>':''}
  <div class="player-list">${roster.map((p,i)=>{
    const rounds=book.rounds.filter(r=>r.finished&&r.players.includes(p.id)), played=book.rounds.filter(r=>r.players.includes(p.id));
    const ds=rounds.flatMap(r=>r.course.pars.map((par,h)=>M.score(r,p.id,h)-par));
    return `<article class="player"><div class="row">${avatar(p.id,i)}<input class="player-name grow" value="${esc(p.name)}" aria-label="Player name: ${esc(p.name)}" maxlength="200" data-field="player-name" data-player="${esc(p.id)}" data-focus="player-${esc(p.id)}">${button('Me','me',`class="me" aria-pressed="${book.me===p.id}" data-player="${esc(p.id)}"`)}</div>
    <details data-key="player-${esc(p.id)}"><summary>History & options</summary>${rounds.length?`<div class="stats"><span><strong>${rounds.length}</strong>Finished rounds</span><span><strong>${M.relative(Math.min(...rounds.map(r=>M.delta(r,p.id))))}</strong>Best to par</span><span><strong>${(M.sum(rounds.map(r=>M.total(r,p.id)))/rounds.length).toFixed(1)}</strong>Average throws</span></div><p class="quiet">${ds.filter(d=>d<=-2).length} eagles+ · ${ds.filter(d=>d===-1).length} birdies · ${ds.filter(d=>d===0).length} pars · ${ds.filter(d=>d>0).length} bogeys+</p>`:'<p class="quiet">Finished rounds will build this player’s statistics. Partial rounds remain in their history below.</p>'}<div class="player-history">${played.slice().reverse().map(roundLink).join('')}</div><div class="row">${button('Move up','move-player',`data-player="${esc(p.id)}" data-direction="-1" ${i===0?'disabled':''}`)}${button('Move down','move-player',`data-player="${esc(p.id)}" data-direction="1" ${i===roster.length-1?'disabled':''}`)}${button('Delete player','delete-player',`class="link danger" data-player="${esc(p.id)}"`)}</div></details></article>`;
  }).join('')}</div>`;
}
function historyView(){
  const courseIds=[...new Set(book.rounds.map(r=>r.course.id))],playerIds=[...new Set(book.rounds.flatMap(r=>r.players))];
  const rounds=book.rounds.filter(r=>(!ui.historyCourse||r.course.id===ui.historyCourse)&&(!ui.historyPlayer||r.players.includes(ui.historyPlayer))).slice().reverse();
  return `<div class="page-head"><h1>History</h1><a href="#scorebook">Import UDisc CSV</a></div>${book.rounds.length?`<div class="history-filter"><label><span class="field-label">Course</span><select data-field="history-course" data-focus="history-course"><option value="">All courses</option>${courseIds.map(cid=>`<option value="${esc(cid)}" ${cid===ui.historyCourse?'selected':''}>${esc(book.courses.find(c=>c.id===cid)?.name||book.rounds.find(r=>r.course.id===cid).course.name)}</option>`).join('')}</select></label><label><span class="field-label">Player</span><select data-field="history-player" data-focus="history-player"><option value="">All players</option>${playerIds.map(p=>`<option value="${esc(p)}" ${p===ui.historyPlayer?'selected':''}>${esc(playerName(p))}</option>`).join('')}</select></label></div>`:''}${rounds.map(roundLink).join('')}${!rounds.length?`<div class="empty"><p>${book.rounds.length?'No rounds match these filters.':'Finished and partial rounds appear here. Start a round from Courses, or bring your history from a scorebook or UDisc CSV.'}</p>${book.rounds.length?button('Clear filters','clear-filters'):'<a href="#courses">Choose a course</a>'}</div>`:''}`;
}
function groupEditor(r){
  const roster=book.players.filter(p=>!p.removed);
  return `<details class="group-editor" data-key="group-${esc(r.id)}" ${r.players.length?'':'open'}><summary>${r.players.length?'Add & edit players':'Choose your group'}</summary>${r.players.length?`<div>${r.players.map((p,i)=>`<div class="roster-slot"><select aria-label="Player in position ${i+1}" data-field="roster-replace" data-index="${i}" data-focus="roster-${i}">${book.players.filter(x=>!x.removed||x.id===p).map(x=>`<option value="${esc(x.id)}" ${x.id===p?'selected':''}>${esc(x.name||'Unnamed player')}</option>`).join('')}</select>${button('↑','roster-move',`data-player="${esc(p)}" data-direction="-1" aria-label="Move ${esc(playerName(p))} earlier" ${i===0?'disabled':''}`)}${button('↓','roster-move',`data-player="${esc(p)}" data-direction="1" aria-label="Move ${esc(playerName(p))} later" ${i===r.players.length-1?'disabled':''}`)}${button('Remove','roster-remove',`class="link danger" data-player="${esc(p)}"`)}</div>`).join('')}</div>`:''}
  <div class="roster-options">${roster.filter(p=>!r.players.includes(p.id)).map(p=>button(`+ ${esc(p.name||'Unnamed player')}`,'roster-add',`data-player="${esc(p.id)}"`)).join('')}</div>
  <form class="inline-create" data-form="round-player"><input name="name" placeholder="New player name" aria-label="New player name" required maxlength="200" value="${esc(ui.roundPlayer||'')}" data-field="round-player" data-focus="round-player">${button('+ Add to group','submit-round-player')}</form>${r.recorded.length?'<p class="quiet">New players start on par for recorded holes. Replacing a name keeps that slot’s scores; choosing someone already playing swaps the order.</p>':''}</details>`;
}
function scorecard(r,scope='saved'){
  const live=scope==='live';let editor='';
  if(ui.editScore?.round===r.id&&r.players.includes(ui.editScore.player)) {
    const {player:p,hole:h}=ui.editScore;
    editor=`<div class="score-editor"><div class="row spread"><p><strong>${esc(playerName(p))}</strong> · Hole ${h+1} · Par ${r.course.pars[h]}</p>${button('Done','close-score')}</div>${stepper(r,p,h,scope,'card-editor')}${r.scores[p]?.[h]==null?button('Record par','record-par',`data-player="${esc(p)}" data-hole="${h}" data-round="${esc(r.id)}" data-scope="${scope}"`):''}</div>`;
  }
  return `<div class="scorecard-section"><div class="card-scroll" role="region" aria-label="Scorecard; scroll horizontally for more holes" tabindex="0"><table><thead><tr><th scope="col">Player / Hole</th>${r.course.pars.map((_,h)=>`<th scope="col">${live?button(String(h+1),'jump',`data-hole="${h}" aria-label="Play hole ${h+1}" ${h===r.hole?'aria-current="true" style="border-radius:50%;background:#f7b500"':''}`):h+1}</th>`).join('')}<th scope="col">Total</th></tr><tr class="par-row"><th scope="row">Par</th>${r.course.pars.map(p=>`<td>${p}</td>`).join('')}<td>${M.sum(r.course.pars)}</td></tr></thead><tbody>${r.players.map((p,i)=>`<tr><th scope="row" style="background:${colors[i%colors.length]}">${esc(playerName(p))}<span class="card-total">${M.total(r,p)} · ${M.relative(M.delta(r,p))}</span></th>${r.course.pars.map((par,h)=>`<td>${button(r.scores[p]?.[h]!=null||r.recorded.includes(h)?mark(M.score(r,p,h),par):(live&&r.assumeCurrentPar!==false&&h===r.hole?mark(par,par):'<span class="quiet">·</span>'),'edit-score',`data-round="${esc(r.id)}" data-player="${esc(p)}" data-hole="${h}" data-focus="cell-${esc(r.id)}-${esc(p)}-${h}" aria-label="${esc(playerName(p))}, hole ${h+1}: ${r.scores[p]?.[h]??(r.recorded.includes(h)?M.score(r,p,h):'unplayed')}. Edit score"`)}</td>`).join('')}<td class="card-total">${M.total(r,p)}<br><small>${M.relative(M.delta(r,p))}</small></td></tr>${ui.editScore?.round===r.id&&ui.editScore.player===p?`<tr class="score-editor-row"><td class="score-editor-cell" colspan="${r.course.pars.length+2}">${editor}</td></tr>`:''}`).join('')}</tbody></table></div><div class="legend"><span><i style="--result:#c2daf4"></i>Ace</span><span><i style="--result:#a9ddcb"></i>Eagle+</span><span><i style="--result:#cde8c2"></i>Birdie</span><span><i style="--result:#e8e7e2;border-radius:2px"></i>Par</span><span><i style="--result:#f5cdc8;border-radius:0"></i>Bogey</span><span><i style="--result:#ddcfef;border-radius:0"></i>Double</span><span><i style="--result:#e2cfba;border-radius:0"></i>Triple+</span></div>${live?'<p class="quiet">Totals include the displayed hole at par and any entered scores. Dots are unplayed. Tap a score to correct it, or a hole number to jump.</p>':'<p class="quiet">Tap a score to correct it. Dots are unplayed; partial totals include only entered scores.</p>'}</div>`;
}
function roundView(){
  const r=book.active;if(!r)return '<div class="empty"><h1>No round in progress</h1><p><a href="#courses">Choose a course</a> to start.</p></div>';
  const complete=new Set([...r.recorded,r.hole]).size===r.course.pars.length, last=r.hole===r.course.pars.length-1;
  return `<div class="round-layout-grid"><section><div class="round-head" style="--hole:${holes[r.hole%holes.length]}"><div><div class="eyebrow">Hole</div><div class="hole-number">${r.hole+1}</div></div><div class="grow"><div class="round-course">${esc(r.course.name)}</div><div class="round-layout">${esc(r.course.layout)}</div><div class="row spread"><div class="par">Par ${r.course.pars[r.hole]}</div>${button('Scorecard','live-card')}</div></div></div>
  <div class="hole-ruler" aria-label="Holes">${r.course.pars.map((_,h)=>button(String(h+1),'jump',`data-hole="${h}" class="${h===r.hole?'current':''} ${r.recorded.includes(h)?'played':''}" ${h===r.hole?'aria-current="true"':''} aria-label="Hole ${h+1}${r.recorded.includes(h)?', recorded':''}"`)).join('')}</div>
  ${r.players.length>=7?`<div class="live-totals" aria-label="Current totals">${r.players.map(p=>`<span>${esc(playerName(p))}<strong>${M.total(r,p)} (${M.relative(M.delta(r,p))})</strong></span>`).join('')}</div>`:''}
  <div class="scoring-list">${r.players.map((p,i)=>`<article class="score-player"><div class="who">${avatar(p,i)}<strong>${esc(playerName(p))}</strong><span class="running">${M.total(r,p)} · ${M.relative(M.delta(r,p))}</span></div>${stepper(r,p,r.hole)}</article>`).join('')}</div>
  ${groupEditor(r)}<div class="round-bottom">${button('‹','previous',`aria-label="Previous hole" ${r.hole===0?'disabled':''}`)}${primary(last&&complete?'Finish round':last?'Next unplayed hole':'Next hole',last&&complete?'finish':'next',`${!r.players.length?'disabled aria-description="Choose your group first"':''}`)}</div>
  <details class="round-settings" data-key="round-options"><summary>Round options</summary><div class="row"><a href="#courses">Courses</a>${button('End & keep scores','end','class="link"')}</div><p class="quiet">End & keep scores records this hole and keeps a partial scorecard in History.</p></details></section><aside class="card-aside"><h2>Scorecard</h2>${scorecard(r,'live')}</aside></div>`;
}
function savedCardView(){
  const live=ui.view==='live-card',r=live?book.active:book.rounds.find(r=>r.id===ui.cardId);
  if(!r)return '<p>This round is no longer available. <a href="#history">Open History</a></p>';
  return `<div class="page-head scorecard-head"><div><h1>${esc(r.course.name)}</h1><p class="quiet">${esc(r.course.layout)} · ${esc(date(r.started))}<br>${live?'In progress':r.finished?'Finished':`Partial · ${r.recorded.length}/${r.course.pars.length} holes recorded`}</p></div>${button(live?'Back to hole':'Back to history',live?'continue':'back-history')}</div>${scorecard(r,live?'live':'saved')}${!live?`<div class="row">${!r.finished?button(book.active?'Resume & keep current scores':'Resume round','resume',`data-round="${esc(r.id)}"`):''}${button('Delete round','delete-round',`class="link danger" data-round="${esc(r.id)}"`)}</div>`:''}`;
}
function scorebookView(){
  return `<div class="scorebook"><div class="page-head"><h1>Scorebook</h1></div><p>Scores stay in this browser on this device. Export a backup to keep them when clearing browser data or moving to another device. Transfers are manual; there is no automatic phone sync.</p><section class="transfer"><h2>Portable backup</h2><p>${esc(summary(book))}</p><div class="row">${button('Export scorebook','export')}<label class="file-label">Restore scorebook…<input type="file" accept=".json,application/json" data-file="archive" aria-label="Restore scorebook"></label></div><p class="quiet">Compatible with Ace Card’s Android scorebook archive. Includes current scores, courses, layouts, players and imported draft photos. Archives are unencrypted. Up to 24 MB.</p></section>
  <section class="transfer"><h2>Bring your UDisc history</h2><p>Choose UDisc’s round / scorecard CSV export. Review courses, players and rounds before merging. Existing rounds and the round in play stay in place.</p><label class="file-label">Choose UDisc CSV…<input type="file" accept=".csv,text/csv,text/plain" data-file="udisc" aria-label="Choose UDisc CSV"></label><details data-key="csv-help"><summary>CSV format & limits</summary><p class="quiet">UTF-8, comma or semicolon separated, with PlayerName, CourseName, LayoutName, Date, Total and consecutive Hole1–HoleN columns. Include the Par row for new layouts. Blank, zero and dash scores remain unplayed. Up to 8 MB / 50,000 rows. Local timestamps use this browser’s timezone. Matching names reuse saved players and layouts; identical course, layout and start time identify duplicates.</p></details></section>
  ${importFailure?`<p class="danger" role="alert">${esc(importFailure)}</p>`:''}${review?reviewView():''}
  ${book.images.length?`<section class="transfer"><h2>Course draft photos</h2><p class="quiet">Preserved from your Android archive. AI reading is unavailable on this static website.</p><div class="photo-drafts">${book.images.map(n=>`<a href="data:image/jpeg;base64,${snapshot.photos[n]}" download="${esc(n)}"><img src="data:image/jpeg;base64,${snapshot.photos[n]}" alt="Draft course photo ${esc(n)}"></a>`).join('')}</div><p>${esc(book.note)}</p>${button('Remove draft photos','clear-photos','class="link danger"')}</section>`:''}
  <section class="transfer"><h2>Offline & display</h2><p class="quiet" id="offline-state">${esc(offline)}</p><p class="quiet">The course catalog, fonts and scoring need no account. Your browser may evict local data; exported backups remain your portable copy. Fullscreen is at the top of the page. On touch devices, use the onscreen Exit fullscreen control; on a keyboard, Esc exits.</p><p class="quiet">Optional location, maps and photo AI are omitted in this version. Manual courses and scoring work without them.</p></section></div>`;
}
function reviewView(){
  if(review.type==='archive')return `<section class="review" role="region" aria-label="Review scorebook replacement"><h2>Replace this scorebook?</h2><p>In this browser: ${esc(summary(book))}</p><p>From file: ${esc(summary(review.archive.book))}</p><p>Players: ${esc(review.archive.book.players.map(p=>p.name||'Unnamed player').join(', ')||'none')}</p><p>Courses: ${esc(review.archive.book.courses.map(c=>c.name).join(', ')||'none')}</p><details data-key="review-rounds"><summary>Round details</summary>${review.archive.book.rounds.map(r=>`<p>${esc(r.course.name)} · ${esc(r.course.layout)} · ${esc(date(r.started))} · ${r.finished?'Finished':'Partial'}</p>`).join('')||'<p>No saved rounds.</p>'}</details><p>Replaces all data here, including the active round and drafts. Undo is available until your next scorebook edit.</p><div class="row">${button('Replace scorebook','apply-import','class="primary"')}${button('Cancel','cancel-import')}</div></section>`;
  const p=review.plan;
  return `<section class="review" role="region" aria-label="Review UDisc import"><h2>UDisc import review</h2><p>${p.rounds.length} rounds to add · ${p.duplicates} already imported · ${p.newCourses} new courses · ${p.newPlayers} new players</p>${p.rounds.map(r=>`<p>${esc(r.course.name)} · ${esc(r.course.layout)} · ${esc(date(r.started))} · ${r.finished?'Finished':`${r.recorded.length}/${r.course.pars.length} holes recorded`}</p>`).join('')}${p.problems.length?`<h3>Could not import</h3><ul>${p.problems.map(p=>`<li>${esc(p)}</li>`).join('')}</ul>`:''}<div class="row">${p.rounds.length?button(`Import ${p.rounds.length} rounds`,'apply-import','class="primary"'):''}${button('Cancel','cancel-import')}</div></section>`;
}
function render(){
  if(!book)return;
  const focused=document.activeElement,focusKey=focused?.dataset.focus,selection=focused?.selectionStart;
  main.querySelectorAll('details[data-key]').forEach(d=>ui.open[d.dataset.key]=d.open);
  const scrolls=[...main.querySelectorAll('.card-scroll,.hole-ruler')].map(e=>[e.className,e.scrollLeft]);
  document.body.classList.toggle('round-view',ui.view==='round');
  main.innerHTML=ui.view==='courses'?coursesView():ui.view==='players'?playersView():ui.view==='history'?historyView():ui.view==='round'?roundView():ui.view==='scorebook'?scorebookView():savedCardView();
  main.querySelectorAll('details[data-key]').forEach(d=>{if(ui.open[d.dataset.key]!==undefined)d.open=ui.open[d.dataset.key];});
  main.querySelectorAll('input[data-focus]').forEach(el=>{if(Object.hasOwn(ui.draftFields||{},el.dataset.focus))el.value=ui.draftFields[el.dataset.focus];});
  scrolls.forEach(([cls,x])=>main.querySelectorAll(`.${cls}`).forEach(e=>e.scrollLeft=x));
  if(focusKey){const target=[...main.querySelectorAll('[data-focus]')].find(e=>e.dataset.focus===focusKey);if(target){target.focus({preventScroll:true});try{target.setSelectionRange(selection,selection);}catch{}}}
  document.querySelectorAll('#navigation a').forEach(a=>{const current=a.hash.slice(1)===ui.view||(a.hash==='#courses'&&['round','live-card'].includes(ui.view))||(a.hash==='#history'&&ui.view==='card');if(current)a.setAttribute('aria-current','page');else a.removeAttribute('aria-current');});
  saveUI();
}
function download(raw,name,type='application/json'){
  const url=URL.createObjectURL(new Blob([raw],{type})),a=document.createElement('a');a.href=url;a.download=name;a.click();setTimeout(()=>URL.revokeObjectURL(url),2000);
}
function focus(key){requestAnimationFrame(()=>[...main.querySelectorAll('[data-focus]')].find(e=>e.dataset.focus===key)?.focus());}
function closeGroup(rid){const group=[...main.querySelectorAll('details[data-key]')].find(el=>el.dataset.key===`group-${rid}`);if(group)group.open=false;ui.open[`group-${rid}`]=false;saveUI();}
function moving(array,from,to){if(from<0||to<0||to>=array.length)return;array.splice(to,0,array.splice(from,1)[0]);}
function targetCourse(b,key,isDraft=false){const c=isDraft?b.draft:b.courses.find(c=>c.id===key);if(!c)throw Error('This course is no longer available.');return c;}
function editCourseNumber(c,key,value,hole){
  // Retain truncated pars while entering a multi-digit hole count (e.g. 9 → 18).
  const bufferKey=JSON.stringify([c.id,c.layoutId]);ui.parBuffers ||= {};
  const buffer=ui.parBuffers[bufferKey] ||= [...c.pars];
  c.pars.forEach((par,h)=>buffer[h]=par);
  if(key==='holes')c.pars=Array.from({length:value},(_,h)=>buffer[h]??3);
  else {c.pars[hole]=value;buffer[hole]=value;}
  saveUI();
}
document.addEventListener('click',async event=>{
  const el=event.target.closest('[data-action]');if(!el)return;
  const {action,course:cid,player:p,hole,round:rid,direction}=el.dataset,h=+hole;
  try{
    if(action==='reload'){location.reload();return;}
    if(action==='dismiss'){notice='';showNotice();return;}
    if(action==='undo'){
      const before=undo;if(before&&await change((_,s)=>{s.book=M.clone(before.book);s.photos=M.clone(before.photos);}))notify('Previous scorebook restored.');return;
    }
    if(action==='new-course'){await change(b=>{b.draft ||= M.newCourse();});focus('course-draft');return;}
    if(action==='focus-draft'){focus('course-draft');return;}
    if(action==='clear-search'){ui.query='';render();return;}
    if(action==='clear-filters'){ui.historyCourse='';ui.historyPlayer='';render();return;}
    if(action==='star'){await change(b=>{const c=targetCourse(b,cid,el.dataset.draft==='true');c.starred=!c.starred;});return;}
    if(action==='verify'){await change(b=>targetCourse(b,cid,el.dataset.draft==='true').parsVerified=true);return;}
    if(action==='save-course'){
      if(await change(b=>{if(!b.draft?.name.trim())throw Error('Give this course a name.');b.draft.name=b.draft.name.trim();b.courses.unshift(b.draft);delete b.draft;}))notify('Course added.');return;
    }
    if(action==='discard-draft'){await change(b=>delete b.draft,{undoLabel:'Course draft discarded.'});return;}
    if(action==='delete-course'){await change(b=>{if(b.active?.course.id===cid)throw Error('End this course’s round before deleting it.');b.courses=b.courses.filter(c=>c.id!==cid);if(b.lastCourse===cid)delete b.lastCourse;},{undoLabel:'Course deleted. Saved scorecards kept their layout.'});return;}
    if(action==='add-layout'){
      await change(b=>{const c=targetCourse(b,cid,el.dataset.draft==='true'),options=M.layouts(c),l={id:M.id(),name:'New layout',pars:Array(9).fill(3),source:'',parsVerified:true};Object.assign(c,M.selectLayout({...c,layouts:[...options,l]},l.id));});focus(`layout-saved-${cid}`);return;
    }
    if(action==='delete-layout'){
      await change(b=>{const c=targetCourse(b,cid,el.dataset.draft==='true'),options=M.layouts(c).filter(l=>l.id!==c.layoutId);if(!options.length)throw Error('Keep at least one layout on this course.');const next=M.selectLayout(c,options[0].id);next.layouts=options;Object.assign(c,next);},{undoLabel:'Layout deleted. Saved scorecards kept their layout.'});return;
    }
    if(action==='move-course'){await change(b=>moving(b.courses,b.courses.findIndex(c=>c.id===cid),b.courses.findIndex(c=>c.id===cid)+ +direction));return;}
    if(action==='start'){if(await change(b=>M.startRound(b,targetCourse(b,cid,el.dataset.draft==='true'))))navigate('round');return;}
    if(action==='continue'){navigate('round');return;}
    if(action==='live-card'){navigate('live-card');return;}
    if(action==='back-history'){navigate('history');return;}
    if(action==='submit-player'||action==='submit-round-player'){el.closest('form').requestSubmit();return;}
    if(action==='me'){await change(b=>{if(b.me===p)delete b.me;else b.me=p;});return;}
    if(action==='move-player'){
      await change(b=>{const visible=b.players.filter(p=>!p.removed),index=visible.findIndex(x=>x.id===p);moving(visible,index,index+ +direction);let i=0;b.players=b.players.map(x=>x.removed?x:visible[i++]);});return;
    }
    if(action==='delete-player'){
      await change(b=>{const person=b.players.find(x=>x.id===p);if(person)person.removed=true;b.lastPlayers=b.lastPlayers.filter(x=>x!==p);if(b.me===p)delete b.me;if(b.active&&!b.active.recorded.length&&Object.values(b.active.scores).every(row=>row.every(s=>s===null)))M.removePlayer(b.active,p);},{undoLabel:'Player deleted. Historical names and scores kept.'});return;
    }
    if(action==='roster-add'){await change(b=>M.addPlayer(b.active,p));return;}
    if(action==='roster-remove'){await change(b=>M.removePlayer(b.active,p),{undoLabel:'Player removed from this round.'});return;}
    if(action==='roster-move'){await change(b=>{const i=b.active.players.indexOf(p);moving(b.active.players,i,i+ +direction);});return;}
    if(action==='score'||action==='record-par'){
      const changed=await change(b=>{const r=b.active?.id===rid?b.active:b.rounds.find(x=>x.id===rid);if(!r)throw Error('This round is no longer available.');M.setScore(r,p,h,action==='record-par'?r.course.pars[h]:Math.max(1,Math.min(30,M.score(r,p,h)+ +el.dataset.delta)));if(r!==b.active&&!r.finished&&r.recorded.length===r.course.pars.length)r.finished=Date.now();});if(changed&&book.active?.id===rid)closeGroup(rid);return;
    }
    if(action==='next'){if(await change(b=>M.nextHole(b.active)))closeGroup(book.active.id);return;}
    if(action==='previous'||action==='jump'){
      if(await change(b=>{const r=b.active;r.hole=action==='previous'?Math.max(0,r.hole-1):h;delete r.joinHole;delete r.joining;})){
        ui.editScore=null;closeGroup(book.active.id);if(ui.view==='live-card')navigate('round');else render();
      }return;
    }
    if(action==='end'||action==='finish'){
      const roundId=book.active?.id;
      if(await change(b=>{M.endRound(b);},{undoLabel:action==='finish'?'Round finished.':'Round kept in History.'})){
        if(book.rounds.some(r=>r.id===roundId)){ui.cardId=roundId;navigate('card');}else navigate('courses');
      }return;
    }
    if(action==='open-card'){ui.cardId=rid;navigate('card');return;}
    if(action==='edit-score'){ui.editScore={round:rid,player:p,hole:h};render();main.querySelector('.score-editor')?.scrollIntoView({block:'nearest'});focus(`step-card-editor-${rid}-${p}-${h}-plus`);return;}
    if(action==='close-score'){const selected=ui.editScore;ui.editScore=null;render();if(selected)focus(`cell-${selected.round}-${selected.player}-${selected.hole}`);return;}
    if(action==='delete-round'){
      if(await change(b=>b.rounds=b.rounds.filter(r=>r.id!==rid),{undoLabel:'Round deleted.'}))navigate('history');return;
    }
    if(action==='resume'){
      if(await change(b=>{const r=b.rounds.find(r=>r.id===rid);if(!r||r.finished)throw Error('Choose a partial round.');M.endRound(b);b.rounds=b.rounds.filter(r=>r.id!==rid);b.active=r;r.hole=r.course.pars.findIndex((_,h)=>!r.recorded.includes(h));if(r.hole<0)r.hole=0;r.assumeCurrentPar=true;b.lastCourse=r.course.id;}))navigate('round');return;
    }
    if(action==='export'){await queue;download(M.encodeArchive(book,snapshot.photos),`AceCard-scorebook-${new Date().toISOString().slice(0,10)}.json`);notify('Scorebook exported. Keep the downloaded file as your backup.');return;}
    if(action==='cancel-import'){review=null;importFailure='';render();return;}
    if(action==='apply-import'){
      const plan=review;if(!plan)return;
      const ok=await change((_,s)=>{
        if(s.revision!==plan.revision)throw Error('Scores changed during review. Cancel and choose the file again.');
        s.book=M.clone(plan.type==='archive'?plan.archive.book:plan.plan.after);
        if(plan.type==='archive')s.photos=M.clone(plan.archive.photos);
      },{undoLabel:plan.type==='archive'?'Scorebook replaced.':'UDisc rounds imported.'});
      if(ok){review=null;importFailure='';ui.historyCourse='';ui.historyPlayer='';if(plan.type==='archive'){ui.draftFields={};ui.parBuffers={};ui.editScore=null;}render();}return;
    }
    if(action==='clear-photos'){await change((b,s)=>{b.images=[];b.note='';s.photos={};},{undoLabel:'Draft photos removed.'});return;}
  }catch(e){showError(e.message);}
});
document.addEventListener('submit',async event=>{
  const form=event.target.closest('form[data-form]');if(!form)return;event.preventDefault();
  const input=form.elements.name,name=input.value.trim();if(!name){input.focus();return;}
  const round=form.dataset.form==='round-player';
  if(await change(b=>{const p={id:M.id(),name};b.players.push(p);if(round){if(!b.active)throw Error('Start a round before adding to its group.');M.addPlayer(b.active,p.id);}})){
    if(round)ui.roundPlayer='';else ui.newPlayer='';saveUI();render();focus(round?'round-player':'new-player');
  }
});
let numericRenderTimer;
document.addEventListener('input',event=>{
  const el=event.target,key=el.dataset.field;if(!key)return;
  if(['new-player','round-player'].includes(key)){ui[key==='new-player'?'newPlayer':'roundPlayer']=el.value;saveUI();return;}
  if(key==='query'){ui.query=el.value;render();return;}
  if(['holes','par','course-name','layout-name','player-name'].includes(key)){ui.draftFields ||= {};ui.draftFields[el.dataset.focus]=el.value;saveUI();}
  if(key==='holes'||key==='par'){
    const value=+el.value,max=key==='holes'?36:9;
    clearTimeout(numericRenderTimer);
    if(Number.isInteger(value)&&value>=1&&value<=max){
      const course=el.dataset.course,isDraft=el.dataset.draft==='true',hole=+el.dataset.hole;
      change(b=>editCourseNumber(targetCourse(b,course,isDraft),key,value,hole),{render:false});
      numericRenderTimer=setTimeout(()=>queue.then(()=>render()),250);
    }
    return;
  }
  if(['course-name','layout-name','player-name'].includes(key)){
    if(key!=='player-name'&&key==='course-name'&&el.dataset.draft!=='true'&&!el.value.trim())return;
    const value=el.value;
    change(b=>{if(key==='player-name')b.players.find(p=>p.id===el.dataset.player).name=value;else targetCourse(b,el.dataset.course,el.dataset.draft==='true')[key==='course-name'?'name':'layout']=value;},{render:false});
  }
});
document.addEventListener('change',async event=>{
  const el=event.target,key=el.dataset.field;
  if(el.dataset.file){
    const file=el.files[0];if(!file)return;
    const type=el.dataset.file;review=null;importFailure='';
    try{
      const limit=(type==='archive'?24:8)*1024*1024;if(file.size>limit)throw Error(`File exceeds the ${type==='archive'?24:8} MB limit.`);
      const raw=new TextDecoder('utf-8',{fatal:true}).decode(await file.arrayBuffer());await queue;
      review=type==='archive'?{type,archive:M.decodeArchive(raw),revision:snapshot.revision}:{type,plan:planUDisc(raw,book),revision:snapshot.revision};
    }catch(e){importFailure=e.message;}render();main.querySelector('.review')?.scrollIntoView({block:'start'});return;
  }
  if(!key)return;
  if(key==='history-course'||key==='history-player'){ui[key==='history-course'?'historyCourse':'historyPlayer']=el.value;render();return;}
  if(['course-name','layout-name','player-name'].includes(key)){
    await queue;if(key==='course-name'&&el.dataset.draft!=='true'&&!el.value.trim()){showError('A saved course needs a name. The previous name was kept.');}else {delete ui.draftFields?.[el.dataset.focus];saveUI();}return;
  }
  if(key==='layout'){await change(b=>{const c=targetCourse(b,el.dataset.course,el.dataset.draft==='true');Object.assign(c,M.selectLayout(c,el.value));});return;}
  if(key==='roster-replace'){await change(b=>M.replacePlayer(b.active,+el.dataset.index,el.value));return;}
  if(key==='holes'||key==='par'){
    clearTimeout(numericRenderTimer);
    const value=+el.value,max=key==='holes'?36:9;
    if(!Number.isInteger(value)||value<1||value>max){showError(`Use a whole number from 1 to ${max}.`);render();return;}
    delete ui.draftFields?.[el.dataset.focus];saveUI();
    await change(b=>editCourseNumber(targetCourse(b,el.dataset.course,el.dataset.draft==='true'),key,value,+el.dataset.hole));
  }
});
window.addEventListener('hashchange',()=>{
  const view=location.hash.slice(1);if(['courses','players','history','round','card','live-card','scorebook'].includes(view)){ui.view=view;ui.editScore=null;render();}
});
const fullButton=$('#fullscreen'),fullHelp=$('#fullscreen-help');
function fullscreenState(){
  const active=!!document.fullscreenElement;
  fullButton.textContent=active?'Exit fullscreen':'Enter fullscreen';fullButton.setAttribute('aria-pressed',String(active));
  document.querySelector('.screen-help summary').textContent=active?'Exit fullscreen':'Fullscreen';
}
if(!document.fullscreenEnabled){fullButton.disabled=true;fullHelp.textContent='Fullscreen is unavailable in this browser. You can use its display controls or add Ace Card to your home screen where supported. Scoring and resizing still work.';}
fullButton.addEventListener('click',async()=>{
  try{if(document.fullscreenElement)await document.exitFullscreen();else await document.documentElement.requestFullscreen();fullscreenState();}
  catch(e){fullHelp.textContent=`Fullscreen could not open: ${e.message}. Try the browser’s fullscreen controls. Scores stay in place.`;}
});
document.addEventListener('fullscreenchange',fullscreenState);
document.addEventListener('fullscreenerror',()=>{fullHelp.textContent='The browser refused fullscreen. Use its display controls; your scores stay in place.';});
fullscreenState();
async function offlineSetup(){
  if(!('serviceWorker' in navigator)){offline='Offline caching is unavailable in this browser. Keep this page open while playing.';return;}
  try{
    await navigator.serviceWorker.register('./sw.js',{scope:'./'});
    await navigator.serviceWorker.ready;
    offline='Offline files are ready on this browser. Reopen this same site address to score without a connection.';
  }catch{offline='Offline files could not be cached. Keep this page open while playing, or reload while connected.';}
  if($('#offline-state'))$('#offline-state').textContent=offline;
}
try{
  store=await openStore();snapshot=await store.read();
  if(snapshot){M.validateBook(snapshot.book);snapshot.photos ||= {};book=snapshot.book;}
  else{const response=await fetch('./catalog.json');if(!response.ok)throw Error('Bundled courses could not load. Reconnect and reload.');book=M.newBook(await response.json());snapshot={book,photos:{},revision:1};await store.write(snapshot,0);}
  const hash=location.hash.slice(1);if(['courses','players','history','round','card','live-card','scorebook'].includes(hash))ui.view=hash;
  render();offlineSetup();
}catch(e){main.innerHTML=`<div class="empty"><h1>Scorebook unavailable</h1><p>${esc(e.message)}</p><p>Allow browser storage for this site and reload. Existing saved data has not been replaced.</p>${button('Retry opening scorebook','reload')}</div>`;}
