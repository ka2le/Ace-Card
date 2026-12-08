import * as M from './model.mjs';
import {openStore} from './storage.mjs';
import {planUDisc} from './udisc.mjs';
const $=s=>document.querySelector(s), main=$('#main');
const esc=s=>String(s??'').replace(/[&<>"']/g,c=>({'&':'&amp;','<':'&lt;','>':'&gt;','"':'&quot;',"'":'&#39;'}[c]));
const attr=(key,value)=>`${key}="${esc(value)}"`;
const button=(text,action,options='')=>`<button type="button" data-action="${action}" ${options}>${text}</button>`;
const primary=(text,action,options='')=>button(`${text}<span class="disc" aria-hidden="true"></span>`,action,`class="primary" ${options}`);
const field=(label,value,type,options='')=>`<label><span class="field-label">${label}</span><input type="${type}" value="${esc(value)}" ${options}></label>`;
const date=n=>{const d=new Date(n);return `${d.getDate()} ${d.toLocaleDateString(undefined,{month:'short'})} ${d.getFullYear()}`;};
const colors=['#dce7ef','#f1e6d3','#dde9d9','#f1deda','#e7e1ef','#eae7d1'];
const holes=['#c9d8c5','#e3d3bc','#c4d3dc','#d9c6c0','#cfd6b8','#d2cadc','#e2dab0','#bfd3cf','#dccab5','#c8cfda','#d6d9c2','#e0c9c4','#c2d5c2','#d8d0be','#c6d6e0','#ddd2c9','#cbd3be','#d3cdd8'];
let ui;try{ui=JSON.parse(localStorage.getItem('acecard-web-ui-v1'))||{};}catch{ui={};}
ui={view:'courses',query:'',open:{},...ui};
ui.historyCourses ||= ui.historyCourse?[ui.historyCourse]:[];
ui.historyPlayers ||= ui.historyPlayer?[ui.historyPlayer]:[];
let store, snapshot, book, queue=Promise.resolve(), undo, review, udiscPicked=false, importFailure='', failure='', notice='', offline='Preparing offline files…';
function saveUI(){try{localStorage.setItem('acecard-web-ui-v1',JSON.stringify(ui));}catch{/* Book storage is checked separately. */}}
function notify(message){notice=message;showNotice();}
function showNotice(){const n=$('#notice');n.hidden=!notice;n.innerHTML=notice?`<span>${esc(notice)}</span>${undo?button('Undo','undo'):''}${button('Dismiss','dismiss','aria-label="Dismiss message"')}`:'';}
function showError(message){failure=message;$('#error').hidden=!message;$('#error').innerHTML=message?`${esc(message)} ${button('Reload saved scores','reload')}`:'';}
function change(fn,{render:rerender=true,undoLabel}={}) {
  queue=queue.then(async()=>{
    const before=M.clone(snapshot), next=M.clone(snapshot);
    try{
      await fn(next.book,next);
      if(ui.view==='edit-course'&&ui.editorDraft)M.applyCourseDraft(next.book);
      // CourseEditor saves valid existing-course edits directly into the active layout.
      if(ui.view==='edit-course'&&ui.editorId!=='draft'&&next.book.active){
        const c=next.book.courses.find(c=>c.id===ui.editorId),previous=snapshot.book.courses.find(c=>c.id===ui.editorId);
        if(c&&previous&&JSON.stringify(c)!==JSON.stringify(previous)&&c.id===next.book.active.course.id&&c.layoutId===next.book.active.course.layoutId)M.reviseCourse(next.book.active,c);
      }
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
function navigate(view){ui.scroll ||= {};ui.scroll[ui.view]=scrollY;ui.view=view;ui.editScore=null;saveUI();if(location.hash.slice(1)!==view)history.pushState(null,'',`#${view}`);render();window.scrollTo(0,ui.scroll[view]||0);}
function playerName(p){return book.players.find(x=>x.id===p)?.name||'Unnamed player';}
function initials(name){const words=name.trim().split(/\s+/);return (words.length>1?words[0][0]+words[1][0]:words[0].slice(0,2)||'?').toUpperCase();}
function avatar(p,index){return `<span class="avatar ${book.me===p?'is-me':''}" style="background:${colors[index%colors.length]}">${esc(initials(playerName(p)))}</span>`;}
function mark(s,p){return `<span class="scoremark ${M.result(s,p)}" aria-label="${s} throws, ${M.relative(s-p)} to par">${s}</span>`;}
function stepper(r,p,h,scope='live',context=scope){
  const s=M.score(r,p,h), data=`data-player="${esc(p)}" data-hole="${h}" data-round="${esc(r.id)}" data-scope="${scope}"`;
  return `<div class="stepper ${M.result(s,r.course.pars[h])}">${button('−','score',`${data} data-delta="-1" data-focus="step-${context}-${esc(r.id)}-${esc(p)}-${h}-minus" aria-label="Subtract a throw for ${esc(playerName(p))}, hole ${h+1}" ${s<=1?'disabled':''}`)}<div class="score-cell">${mark(s,r.course.pars[h])}</div>${button('+','score',`${data} data-delta="1" data-focus="step-${context}-${esc(r.id)}-${esc(p)}-${h}-plus" aria-label="Add a throw for ${esc(playerName(p))}, hole ${h+1}" ${s>=30?'disabled':''}`)}</div>`;
}
function summary(b){return `${b.rounds.length} saved round${b.rounds.length===1?'':'s'} (${b.rounds.filter(r=>!r.finished).length} partial), ${b.courses.length} courses, ${b.players.length} players${b.active?`, active round on ${b.active.course.name}`:''}${b.draft?', one course draft':''}${b.images.length?`, ${b.images.length} draft photos`:''}.`;}

const icons={star:'<path d="m12 3 2.8 5.7 6.3.9-4.55 4.4 1.07 6.2L12 17.3 6.38 20.2l1.07-6.2L2.9 9.6l6.3-.9Z"/>','star-filled':'<path fill="currentColor" d="m12 3 2.8 5.7 6.3.9-4.55 4.4 1.07 6.2L12 17.3 6.38 20.2l1.07-6.2L2.9 9.6l6.3-.9Z"/>',grid:'<rect x="3.5" y="5" width="17" height="14" rx="2.5"/><path d="M3.5 9.6h17M9.2 5v14m5.6-14v14"/>',settings:'<path d="M3 8h9.4m5.2 0H21M3 16h3.4m5.2 0H21"/><circle cx="15" cy="8" r="2.6"/><circle cx="9" cy="16" r="2.6"/>',more:'<ellipse cx="12" cy="6.5" rx="3.4" ry="1.4" fill="currentColor" stroke="none"/><ellipse cx="12" cy="12" rx="3.4" ry="1.4" fill="currentColor" stroke="none"/><ellipse cx="12" cy="17.5" rx="3.4" ry="1.4" fill="currentColor" stroke="none"/>',back:'<path d="m14.5 5.5-6.5 6.5 6.5 6.5"/>',close:'<path d="m6 6 12 12M6 18 18 6"/>',fullscreen:'<path d="M8 3H3v5m13-5h5v5M3 16v5h5m13-5v5h-5"/>'};
function glyph(name){return `<svg viewBox="0 0 24 24" aria-hidden="true" fill="none" stroke="currentColor" stroke-width="1.7" stroke-linecap="round" stroke-linejoin="round">${icons[name]||icons.settings}</svg>`;}
function tool(name,label,action,attrs=''){return button(glyph(name),action,`class="tool" aria-label="${esc(label)}" data-help="${esc(label)}" data-focus="tool-${esc(action)}-${esc(label)}" ${attrs}`);}
function fullAction(){return button(`${glyph('fullscreen')}<span>${document.fullscreenElement?'Exit fullscreen':'Fullscreen'}</span>`,'fullscreen',`class="fullscreen-action" aria-pressed="${!!document.fullscreenElement}"`);}
function keepAwakeAction(){return button('Keep screen on<span class="screen-switch" aria-hidden="true"></span>','keep-awake',`role="switch" aria-checked="${!!wakeSentinel&&!wakeSentinel.released}" ${'wakeLock' in navigator?'':'aria-description="This browser cannot keep the screen on."'}`);}
function menu(label,items){return `<details class="context-menu"><summary class="tool" aria-label="${esc(label)}" data-help="${esc(label)}" data-focus="menu-${esc(label)}">${glyph('settings')}</summary><div class="menu-items">${items}${fullAction()}</div></details>`;}
function pageHeader(title,back,actions=''){return `<div class="page-head">${back?tool('back','Back',back):''}<h1>${esc(title)}</h1>${actions}</div>`;}
function overviewHeader(title,actions=''){return pageHeader(title,null,actions+tool('settings','Settings','settings'));}
function courseEditor(c,isDraft=false){
 const cid=isDraft?'draft':c.id,ref=isDraft?'draft':`saved-${c.id}`,data=`data-course="${esc(cid)}" data-draft="${isDraft}"`;
 return `<div class="editor"><input class="course-name" value="${esc(c.name)}" placeholder="Course name" aria-label="Course name" data-field="course-name" ${data} data-focus="course-${esc(ref)}" maxlength="200"><input class="layout-name" value="${esc(c.layout)}" placeholder="Layout name" aria-label="Layout name" data-field="layout-name" ${data} data-focus="layout-${esc(ref)}" maxlength="200">${M.layouts(c).length>1?layoutChoice(c,isDraft):''}${button('Add layout','add-layout',`class="link" ${data}`)}
 ${/^https?:/.test(c.source)?`<a class="source-link" href="${esc(c.source)}" target="_blank" rel="noopener">Course source & map</a>`:''}
 ${!c.parsVerified?'<p>These pars have not been verified. Each hole starts at par 3; check and adjust them before playing.</p>':''}
 <div class="row spread"><strong>Holes</strong><strong class="fig">Par ${M.sum(c.pars)}</strong></div><div class="hole-count">${[9,18,27].map(n=>button(n,'hole-count',`${data} data-count="${n}" data-focus="hole-count-${cid}-${n}" aria-pressed="${c.pars.length===n}"`)).join('')}<label><span class="sr-only">Other hole count</span><select data-field="holes-choice" ${data} aria-label="Other hole count"><option value="" ${[9,18,27].includes(c.pars.length)?'selected':''}>Other</option>${Array.from({length:36},(_,i)=>i+1).filter(n=>![9,18,27].includes(n)).map(n=>`<option value="${n}" ${n===c.pars.length?'selected':''}>${n}</option>`).join('')}</select></label></div>
 <div class="par-blocks">${Array.from({length:Math.ceil(c.pars.length/9)},(_,block)=>{const first=block*9,pars=c.pars.slice(first,first+9);return `<div><div class="pars">${pars.map((par,j)=>{const h=first+j;return `<div class="par-cell"><span class="hole-label" style="background:${holes[h%holes.length]}">${h+1}</span>${button('+','par-step',`${data} data-hole="${h}" data-delta="1" data-focus="par-${cid}-${h}-plus" aria-label="Increase par for hole ${h+1}" ${par>=9?'disabled':''}`)}<span class="fig par-value">${par}</span>${button('−','par-step',`${data} data-hole="${h}" data-delta="-1" data-focus="par-${cid}-${h}-minus" aria-label="Decrease par for hole ${h+1}" ${par<=1?'disabled':''}`)}</div>`;}).join('')}</div><div class="row spread block-subtotal"><span>Holes ${first+1}–${first+pars.length}</span><span>Par <b class="fig">${M.sum(pars)}</b></span></div></div>`;}).join('')}</div>
 ${M.courseDraftProblem(book)?`<p class="danger" role="alert">${esc(M.courseDraftProblem(book))}</p>`:''}${primary(!c.parsVerified?'Use these pars':isDraft&&!book.courses.some(saved=>saved.id===c.id)?'Add course':'Done','done-course',`${data} ${!c.name.trim()||M.courseDraftProblem(book)?'disabled':''}`)}</div>`;
}
function courseEditView(){const draft=ui.editorDraft||ui.editorId==='draft',c=draft?book.draft:book.courses.find(c=>c.id===ui.editorId);if(!c)return pageHeader('Course layout','back-editor');const existing=book.courses.some(saved=>saved.id===c.id),canDelete=existing&&book.active?.course.id!==c.id;return `${pageHeader(existing?'Course layout':'Add course','back-editor',canDelete?menu('Course settings',button('Delete course','delete-course',`class="link danger" data-course="${esc(c.id)}"`)):'')}<section class="course-editor">${courseEditor(c,draft)}</section>`;}
function layoutChoice(c,isDraft=false){const options=M.layouts(c);return options.length>1?`<details class="layout-menu context-menu"><summary aria-label="Layout for ${esc(c.name)}">${esc(c.layout)} · ${c.pars.length} holes · ${c.parsVerified?`par ${M.sum(c.pars)}`:'pars unverified'} <span aria-hidden="true">⌄</span></summary><div class="menu-items">${options.map(l=>button(`<span>${esc(l.name)}<small>${l.pars.length} holes · par ${M.sum(l.pars)}</small></span>${l.id===c.layoutId?'✓':''}`,'choose-layout',`data-course="${isDraft?'draft':esc(c.id)}" data-draft="${isDraft}" data-layout="${esc(l.id)}" aria-pressed="${l.id===c.layoutId}"`)).join('')}</div></details>`:`<div class="meta">${esc(c.layout)} · ${c.pars.length} holes · ${c.parsVerified?`par ${M.sum(c.pars)}`:'pars unverified'}</div>`;}
function personalCourse(c,b=book){return c.starred||!c.bundled||b.active?.course.id===c.id||b.rounds.some(r=>r.course.id===c.id);}
function reorderAttrs(group,id,label){return `data-reorder="${group}" data-reorder-id="${esc(id)}" tabindex="0" aria-keyshortcuts="Alt+ArrowUp Alt+ArrowDown" aria-description="Hold and drag to reorder ${esc(label)}. Or press Alt and an arrow key."`;}
function courseRow(c){const active=book.active?.course.id===c.id,r=book.active,shown=active?r.course:c;
 return `<article class="course ${active?'active':''}" ${!active&&!ui.query?reorderAttrs(personalCourse(c)?'courses-personal':'courses-explore',c.id,c.name):''} ${active?`style="--hole:${holes[r.hole%holes.length]}"`:''}><div class="course-content"><div class="course-line"><div class="grow">${active?'<div class="eyebrow">In play</div>':''}<h2>${esc(c.name)}</h2>${!active&&c.area?`<div class="meta quiet">${esc(c.area)}</div>`:''}</div>${button(glyph(c.starred?'star-filled':'star'),'star',`class="star" aria-label="${c.starred?'Unstar':'Star'} ${esc(c.name)}" aria-pressed="${c.starred}" data-course="${esc(c.id)}"`)}${tool('more',`Edit ${c.name}`,'edit-course',`data-course="${esc(c.id)}"`)}</div>${active?`<div class="meta">${esc(shown.layout)} · ${shown.pars.length} holes · par ${M.sum(shown.pars)}</div><div class="row spread active-hole"><span>Hole <b class="fig">${r.hole+1}</b>　Par <b class="fig">${shown.pars[r.hole]}</b></span>${button('End round','end-overview','class="link"')}</div>`:layoutChoice(c)+`<div class="course-bottom">${c.parsVerified?`<div class="par-profile" aria-hidden="true">${c.pars.map(p=>`<i style="height:${5+(p-2)*3}px"></i>`).join('')}</div>`:'<span class="grow"></span>'}${primary(!c.parsVerified?'Check pars':book.active?'Start new':'Start',!c.parsVerified?'edit-course':'start',`data-course="${esc(c.id)}"`)}</div>`}</div>${active?primary('Continue','continue','class="primary continue-course" aria-label="Continue round"'):''}</article>`;
}
function coursesView(){const filtered=book.courses.filter(c=>`${c.name} ${c.area} ${M.layouts(c).map(l=>l.name).join(' ')}`.toLowerCase().includes(ui.query.toLowerCase())),personal=c=>c.starred||!c.bundled||book.active?.course.id===c.id||book.rounds.some(r=>r.course.id===c.id),mine=filtered.filter(personal).sort((a,b)=>(book.active?.course.id===b.id?1:0)-(book.active?.course.id===a.id?1:0)),explore=filtered.filter(c=>!personal(c));return `${overviewHeader('Courses')}${book.courses.length>8||ui.query?`<input class="search" type="search" placeholder="Find course" aria-label="Find course" value="${esc(ui.query)}" data-field="query" data-focus="course-search">`:''}<div class="course-grid">${mine.map(c=>courseRow(c)).join('')}<div class="add-course-row">${button(`<span class="add-disc" aria-hidden="true">+</span>${book.draft?'Continue course setup':'Add course'}`,'new-course','class="add-row"')}</div>${explore.length?'<h2 class="section-title">Explore courses</h2>':''}${explore.map(c=>courseRow(c)).join('')}</div>${!filtered.length&&ui.query?`<p>No courses match “${esc(ui.query)}”</p>`:''}`;}

function roundLink(r,player=null){const day=new Date(r.started);return `<div class="history-row"><div class="history-date"><b class="fig">${day.getDate()}</b><span>${day.toLocaleDateString(undefined,{month:'short'})}</span></div><button class="history-open" data-action="open-card" data-round="${esc(r.id)}"><strong>${esc(r.course.name)}</strong><small class="quiet">${esc(r.course.layout)} · ${esc(date(r.started))}${!r.finished?` · ${r.recorded.length} of ${r.course.pars.length} holes`:''}</small><div class="history-scores">${(player?[player]:r.players).map(p=>`<span>${esc(playerName(p))}<b class="fig">${M.relative(M.delta(r,p))}</b></span>`).join('')}</div></button></div>`;}
function playersView(){const roster=book.players.filter(p=>!p.removed),query=ui.playerQuery||'';return `${overviewHeader('Players')}${roster.length>5?`<input class="search" type="search" placeholder="Find player" aria-label="Find player" data-field="player-query" data-focus="player-search" value="${esc(query)}">`:''}${!roster.length?'<div class="empty"><span class="disc"></span><h2>Who’s playing?</h2><p>Add the people you play with. Tick one as you, and rounds start with you.</p></div>':''}<div class="player-list">${roster.filter(p=>p.name.toLowerCase().includes(query.toLowerCase())).map((p,i)=>{const rounds=book.rounds.filter(r=>r.finished&&r.players.includes(p.id));return button(`${avatar(p.id,roster.findIndex(x=>x.id===p.id))}<span class="grow"><strong>${esc(p.name||'New player')}${book.me===p.id?'<small> Me</small>':''}</strong><small>${rounds.length?`${rounds.length} rounds · ${rounds.reduce((n,r)=>n+r.course.pars.filter((par,h)=>M.score(r,p.id,h)===par-1).length,0)} birdies`:'No finished rounds'}</small></span>${rounds.length?`<span class="best fig">${M.relative(Math.min(...rounds.map(r=>M.delta(r,p.id))))}<small>Best</small></span>`:''}`,'open-player',`class="player-row" data-player="${esc(p.id)}" ${!query?reorderAttrs('players',p.id,p.name):''}`);}).join('')}${button('<span class="add-disc" aria-hidden="true">+</span>Add player','create-player','class="add-row"')}</div>`;}
function profileView(){const p=book.players.find(p=>p.id===ui.playerId);if(!p)return playersView();const rounds=book.rounds.filter(r=>r.finished&&r.players.includes(p.id)),played=book.rounds.filter(r=>r.players.includes(p.id)),ds=rounds.flatMap(r=>r.course.pars.map((par,h)=>M.score(r,p.id,h)-par));return `${pageHeader('Players','back-profile',menu('Player settings',`${button('Delete player','delete-player',`class="link danger" data-player="${esc(p.id)}"`)}`))}<section class="profile"><div class="profile-name">${avatar(p.id,book.players.filter(x=>!x.removed).findIndex(x=>x.id===p.id))}<input class="player-name grow" value="${esc(p.name)}" placeholder="Player name" aria-label="Player name" data-field="player-name" data-player="${esc(p.id)}" data-focus="player-${esc(p.id)}" maxlength="200">${button('Me','me',`class="me" aria-pressed="${book.me===p.id}" data-player="${esc(p.id)}"`)}</div><div class="profile-stats"><div class="stats"><span><strong>${rounds.length}</strong>Finished</span><span><strong>${rounds.length?(M.sum(rounds.map(r=>M.total(r,p.id)))/rounds.length).toFixed(1):'—'}</strong>Avg. strokes</span><span><strong>${rounds.length?M.relative(Math.min(...rounds.map(r=>M.delta(r,p.id)))):'—'}</strong>Best to par</span></div><div class="result-counts">${[[ds.filter(d=>d<=-2).length,'Eagles+','#a9ddcb'],[ds.filter(d=>d===-1).length,'Birdies','#cde8c2'],[ds.filter(d=>d===0).length,'Pars','#e8e7e2'],[ds.filter(d=>d>0).length,'Bogeys+','#f5cdc8']].map(([n,label,color])=>`<span style="background:${color}"><b class="fig">${n}</b>${label}</span>`).join('')}</div></div>${played.length?played.slice().reverse().map(r=>roundLink(r,p.id)).join(''):'<p class="quiet">Finished rounds will appear here.</p>'}</section>`;}

function historyView(){
  const rounds=M.historyMatching(book,ui.historyCourses,ui.historyPlayers);
  return `${overviewHeader('History',button('Import UDisc CSV','udisc','class="link"'))}${book.rounds.length?`<div class="history-filter">${historyFilter('courses')}${historyFilter('players')}</div>`:''}${rounds.map(r=>roundLink(r)).join('')}${!rounds.length?`<div class="empty"><h2>${book.rounds.length?'No matching rounds':'No rounds yet'}</h2><p>${book.rounds.length?'Try another course, layout or player.':'Finished and ended rounds land here, newest first.'}</p></div>`:''}`;
}
function historyFilter(type){
  const title=type==='courses'?'Courses':'Players',key=type==='courses'?'historyCourses':'historyPlayers',selected=ui[key],choices=M.historyChoices(book,type),query=ui[`${key}Search`]||'',matching=choices.filter(c=>(c.searchable||`${c.name} ${c.detail}`).toLowerCase().includes(query.trim().toLowerCase()));
  return `<details class="history-choice context-menu" data-key="filter-${type}"><summary class="${selected.length?'has-selection':''}" aria-label="Filter ${title}: ${esc(choices.filter(c=>selected.includes(c.id)).map(c=>c.name).join(', ')||'All')}"><span>${title}${selected.length?` (${selected.length})`:''}</span><span aria-hidden="true">⌄</span></summary><div class="menu-items"><input class="filter-search" type="search" placeholder="Search ${type}" aria-label="Search ${type}" value="${esc(query)}" data-field="history-search" data-type="${type}" data-focus="filter-search-${type}"><div class="filter-choices">${matching.map(c=>`<label class="filter-choice"><input type="checkbox" ${selected.includes(c.id)?'checked':''} data-field="history-choice" data-type="${type}" value="${esc(c.id)}" data-focus="filter-${type}-${esc(c.id)}"><span>${esc(c.name)}${c.detail?`<small>${esc(c.detail)}</small>`:''}</span></label>`).join('')||'<p class="quiet">No matches</p>'}</div><div class="filter-footer">${selected.length?button(`Clear ${type}`,'clear-history-filter',`class="link" data-type="${type}"`):'<span></span>'}${button('Done','close-history-filter',`class="link" data-type="${type}"`)}</div></div></details>`;
}

function rosterOpen(r){return !r.recorded.length&&Object.values(r.scores).every(row=>row.every(v=>v==null));}
function playerChoice(r,p,index){if(p&&ui.renamePlayer===p)return `<input class="rename-player" value="${esc(playerName(p))}" aria-label="Player name" data-field="player-name" data-player="${esc(p)}" data-focus="player-${esc(p)}" maxlength="200">${button('Done','done-rename','class="link"')}`;
 const roster=book.players.filter(x=>!x.removed&&(p||!r.players.includes(x.id)));return `<details class="player-choice context-menu"><summary aria-label="${p?`Change ${esc(playerName(p))}`:'Add player'}">${p?esc(playerName(p)):'<span class="add-disc" aria-hidden="true">+</span>+ Add player'} <span aria-hidden="true">⌄</span></summary><div class="menu-items">${roster.map(x=>button(`${esc(x.name||'Unnamed player')}${x.id===p?'　✎':r.players.includes(x.id)?'<small>Swap</small>':''}`,x.id===p?'rename-player':'choose-player',`data-player="${esc(x.id)}" data-index="${index}"`)).join('')}<hr>${button('+ New player','new-round-player',`data-index="${index}"`)}${p?button('Delete','roster-remove',`class="danger" data-player="${esc(p)}"`):''}</div></details>`;}
function groupEditor(r){if(!rosterOpen(r)&&!r.joinHole&&r.joinHole!==0)return '';return `<div class="group-editor"><div class="row spread">${playerChoice(r,null,r.players.length)}${r.joinHole!=null?button('Done','done-roster','class="link"'):r.players.length?button('Clear players','clear-roster','class="link"'):''}</div>${!r.players.length?'<p class="quiet">Choose who’s playing.</p>':''}${r.joinHole!=null?'<p class="quiet">Swap a name to fix it; the scores stay with the spot. New players start on par for the holes already played.</p>':''}</div>`;}


function scorecard(r,scope='saved'){
 const live=scope==='live',blocks=Array.from({length:Math.ceil(r.course.pars.length/9)},(_,b)=>Array.from({length:Math.min(9,r.course.pars.length-b*9)},(_,i)=>b*9+i));
 return `<section class="scorecard-section"><div class="card-player-totals">${r.players.map((p,i)=>`<div><span><i style="background:${colors[i%colors.length]}"></i>${esc(playerName(p))}</span><b class="fig">${M.relative(M.delta(r,p))}</b> <small class="fig">${M.total(r,p)}</small></div>`).join('')}</div><div class="score-blocks">${blocks.map(block=>`<div class="score-block"><div class="score-grid grid-head"><span>Hole</span>${block.map(h=>live?button(String(h+1),'jump',`data-hole="${h}" aria-label="Open hole ${h+1}" ${h===r.hole?'aria-current="true"':''}`):`<span>${h+1}</span>`).join('')}${'<span></span>'.repeat(9-block.length)}<span>Tot</span></div><div class="score-grid grid-par"><span>Par</span>${block.map(h=>`<span class="${r.parChanges[h]!=null?'par-changed':''}" ${r.parChanges[h]!=null?`aria-label="Hole ${h+1}: par changed from ${r.parChanges[h]} to ${r.course.pars[h]}"`:''}>${r.course.pars[h]}${r.parChanges[h]!=null?'*':''}</span>`).join('')}${'<span></span>'.repeat(9-block.length)}<span>${M.sum(block.map(h=>r.course.pars[h]))}</span></div>${r.players.map((p,i)=>{const selected=ui.editScore?.round===r.id&&ui.editScore.player===p&&block.includes(ui.editScore.hole),h=ui.editScore?.hole;return `<div class="score-grid grid-scores" style="background:${colors[i%colors.length]}"><span class="fig" title="${esc(playerName(p))}">${esc(initials(playerName(p)))}</span>${block.map(h=>button(r.scores[p]?.[h]!=null?mark(M.score(r,p,h),r.course.pars[h]):'<span class="unplayed">·</span>','edit-score',`class="${selected&&h===ui.editScore.hole?'selected':''} ${r.parChanges[h]!=null&&r.scores[p]?.[h]!=null?'par-changed-score':''}" data-round="${esc(r.id)}" data-player="${esc(p)}" data-hole="${h}" data-focus="cell-${esc(r.id)}-${esc(p)}-${h}" aria-label="${esc(playerName(p))}, hole ${h+1}: ${r.scores[p]?.[h]??'unplayed'}. Edit score"`)).join('')}${'<span></span>'.repeat(9-block.length)}<b class="fig">${M.sum(block.map(h=>M.counts(r,p,h)?M.score(r,p,h):0))}</b></div>${selected?`<div class="score-editor"><div class="row spread"><div><strong>${esc(playerName(p))}</strong><div class="quiet">Hole ${h+1} · par ${r.course.pars[h]}${r.scores[p]?.[h]!=null?` · ${{ace:'Ace',eagle:'Eagle',birdie:'Birdie',par:'Par',bogey:'Bogey',double:'Double',triple:'Triple+'}[M.result(r.scores[p][h],r.course.pars[h])]}`:''}${r.parChanges[h]!=null?`<br>Par ${r.parChanges[h]} → ${r.course.pars[h]} · score kept relative to par`:''}</div></div>${tool('close','Close score adjustment','close-score')}</div>${r.scores[p]?.[h]==null?button('Record par','record-par',`class="link" data-player="${esc(p)}" data-hole="${h}" data-round="${esc(r.id)}"`):''}${stepper(r,p,h,scope,'card-editor')}</div>`:''}`;}).join('')}</div>`).join('')}</div><div class="legend">${[['Ace','#c2daf4'],['Eagle','#a9ddcb'],['Birdie','#cde8c2'],['Par','#e8e7e2'],['Bogey','#f5cdc8'],['Double','#ddcfef'],['Triple+','#e2cfba']].map(([name,color])=>`<span><i style="--result:${color};border-radius:${['Ace','Eagle','Birdie'].includes(name)?'50%':name==='Par'?'4px':'0'}"></i>${name}</span>`).join('')}</div>${Object.keys(r.parChanges).length?'<p class="quiet">* Par changed during this round; entered scores stay relative to par.</p>':''}<p class="quiet">${live?`Totals include hole ${r.hole+1}. Tap a hole number to play it, a score to adjust it.`:'Tap a score to adjust it. Dots are unplayed; partial totals include only entered scores.'}</p></section>`;
}


function roundView(){const r=book.active;if(!r)return '<p>No round in progress. <a href="#courses">Choose a course</a></p>';const last=r.hole===r.course.pars.length-1,complete=new Set([...r.recorded,r.hole]).size===r.course.pars.length,editable=rosterOpen(r)||r.joinHole!=null;
 return `<section class="live-round ${r.players.length<=2?'small-group':''} ${r.players.length<=4?'stacked-group':''}"><div class="round-head" style="--hole:${holes[r.hole%holes.length]}"><div class="hole-identity"><span class="eyebrow">Hole</span><div class="hole-number">${r.hole+1}</div></div><div class="round-heading grow"><div class="row"><div class="grow"><strong class="round-course">${esc(r.course.name)}</strong><div class="round-layout">${esc(r.course.layout)}</div></div>${menu('Round settings',`${keepAwakeAction()}<hr>${button('Courses','courses','class="link"')}${button('Edit course','edit-course',`data-course="${esc(r.course.id)}" data-from="round"`)}${!editable?button('Add & edit players','edit-roster'):''}${button(r.players.length?'End & keep scores':'Close empty round','end','class="link"')}`)}</div><div class="row spread round-par">${button(`${glyph('grid')}<span>Scorecard</span>`,'live-card','class="scorecard-pill"')}<span><span class="eyebrow">Par</span> <b class="fig">${r.course.pars[r.hole]}</b></span></div></div><div class="hole-ruler" aria-label="Holes">${r.course.pars.map((_,h)=>button(h===r.hole?'<span class="disc"></span>':'<i></i>','jump',`data-hole="${h}" class="${h===r.hole?'current':''} ${r.recorded.includes(h)?'played':''}" ${h===r.hole?'aria-current="true"':''} aria-label="Hole ${h+1}${h===r.hole?', current':r.recorded.includes(h)?', recorded':''}"`)).join('')}</div></div>${r.players.length>=7?`<div class="live-totals">${r.players.map(p=>`<span>${esc(playerName(p))}<b class="fig">${M.relative(M.delta(r,p))}</b></span>`).join('')}</div>`:''}<div class="round-players"><div class="scoring-list">${r.players.map((p,i)=>`<article class="score-player" ${reorderAttrs('round',p,playerName(p))}><div class="who">${editable?playerChoice(r,p,i):`<strong class="grow">${esc(playerName(p))}</strong>`}<span class="running"><b>${M.relative(M.delta(r,p))}</b> <small>${M.total(r,p)}</small></span></div>${stepper(r,p,r.hole)}</article>`).join('')}</div>${groupEditor(r)}</div><div class="round-bottom">${r.hole>0?tool('back','Previous hole','previous'):''}${primary((last&&complete?'Finish round':last?'Next unplayed hole':'Next hole')+(!last?`<span class="next-number fig" aria-hidden="true">${r.hole+2}</span>`:''),last&&complete?'finish':'next',`${!r.players.length?'disabled':''}`)}</div></section>`;
}


function savedCardView(){const live=ui.view==='live-card',r=live?book.active:book.rounds.find(r=>r.id===ui.cardId);if(!r)return '<p>This round is no longer available. <a href="#history">Open History</a></p>';return `${pageHeader(r.course.name,live?'continue':'back-history',!live?menu('Round settings',`${!r.finished?button('Resume round','resume',`data-round="${esc(r.id)}"`):''}${button('Delete round','delete-round',`class="link danger" data-round="${esc(r.id)}"`)}`):'')}<p class="card-subtitle">${esc(r.course.layout)} · ${esc(date(r.started))}${!r.finished?` · ${r.recorded.length} of ${r.course.pars.length} holes${!live?' · partial round':' recorded'}`:''}</p>${scorecard(r,live?'live':'saved')}`;}


function scorebookView(){const importing=ui.view==='udisc';return `${pageHeader(importing?'Import UDisc CSV':'Settings','back-settings')}<div class="scorebook">${!importing?`${fullAction()}<p id="fullscreen-help" class="quiet"></p><section class="transfer"><h2>Scorebook</h2><p>Export rounds, layouts, players, active and partial scores, course drafts and their photos.</p><div class="stack">${button('Export scorebook','export','class="link"')}<label class="file-label">Restore scorebook…<input type="file" accept=".json,application/json" data-file="archive" aria-label="Restore scorebook"></label></div><details><summary>Storage & transfer</summary><p class="quiet">Scores stay in this browser. Transfers to Android are manual. Export a backup before clearing browser data. Archives are unencrypted. Up to 24 MB.</p><p class="quiet" id="offline-state">${esc(offline)}</p></details></section>`:`<section class="transfer"><p>Choose UDisc’s round / scorecard CSV export. Review courses, players and rounds before merging.</p><label class="file-label">Choose UDisc CSV…<input type="file" accept=".csv,text/csv,text/plain" data-file="udisc" aria-label="Choose UDisc CSV"></label><details><summary>CSV format & limits</summary><p class="quiet">UTF-8, comma or semicolon separated, with PlayerName, CourseName, LayoutName, Date, Total and consecutive Hole1–HoleN columns. Include the Par row for new layouts. Blank, zero and dash scores remain unplayed. Up to 8 MB / 50,000 rows.</p></details></section>`}${importFailure?`<p class="danger" role="alert">${esc(importFailure)}</p>`:''}${review?reviewView():''}${!importing&&book.images.length?`<section class="transfer"><h2>Course draft photos</h2><div class="photo-drafts">${book.images.map(n=>`<a href="data:image/jpeg;base64,${snapshot.photos[n]}" download="${esc(n)}"><img src="data:image/jpeg;base64,${snapshot.photos[n]}" alt="Draft course photo"></a>`).join('')}</div><p>${esc(book.note)}</p>${button('Remove draft photos','clear-photos','class="link danger"')}</section>`:''}</div>`;}

function reviewView(){
  if(review.type==='archive')return `<section class="review" role="region" aria-label="Review scorebook replacement"><h2>Replace this scorebook?</h2><p>In this browser: ${esc(summary(book))}</p><p>From file: ${esc(summary(review.archive.book))}</p><p>Players: ${esc(review.archive.book.players.map(p=>p.name||'Unnamed player').join(', ')||'none')}</p><p>Courses: ${esc(review.archive.book.courses.map(c=>c.name).join(', ')||'none')}</p><details data-key="review-rounds"><summary>Round details</summary>${review.archive.book.rounds.map(r=>`<p>${esc(r.course.name)} · ${esc(r.course.layout)} · ${esc(date(r.started))} · ${r.finished?'Finished':'Partial'}</p>`).join('')||'<p>No saved rounds.</p>'}</details><p>Replaces all data here, including the active round and drafts. Undo is available until your next scorebook edit.</p><div class="row">${button('Replace scorebook','apply-import','class="primary"')}${button('Cancel','cancel-import')}</div></section>`;
  const p=review.plan;
  return `<section class="review" role="region" aria-label="Review UDisc import"><h2>UDisc import review</h2><p>${p.rounds.length} rounds to add · ${p.duplicates} already imported · ${p.newCourses} new courses · ${p.newPlayers} new players</p>${p.rounds.map(r=>`<p>${esc(r.course.name)} · ${esc(r.course.layout)} · ${esc(date(r.started))} · ${r.finished?'Finished':`${r.recorded.length}/${r.course.pars.length} holes recorded`}</p>`).join('')}${p.problems.length?`<h3>Could not import</h3><ul>${p.problems.map(p=>`<li>${esc(p)}</li>`).join('')}</ul>`:''}<div class="row">${p.rounds.length?button(`Import ${p.rounds.length} rounds`,'apply-import','class="primary"'):''}${button('Cancel','cancel-import')}</div></section>`;
}
function render(){
  if(!book)return;
  hideToolHelp();
  const focused=document.activeElement,focusKey=focused?.dataset.focus,selection=focused?.selectionStart,selectionEnd=focused?.selectionEnd,selectionDirection=focused?.selectionDirection;
  main.querySelectorAll('details[data-key]').forEach(d=>ui.open[d.dataset.key]=d.open);
  const scrolls=[...main.querySelectorAll('.card-scroll,.hole-ruler')].map(e=>[e.className,e.scrollLeft]);
  document.body.classList.toggle('round-view',ui.view==='round');
  $('#navigation').hidden=!['courses','players','history'].includes(ui.view);
  main.innerHTML=ui.view==='edit-course'?courseEditView():ui.view==='profile'?profileView():ui.view==='udisc'?scorebookView():ui.view==='courses'?coursesView():ui.view==='players'?playersView():ui.view==='history'?historyView():ui.view==='round'?roundView():ui.view==='scorebook'?scorebookView():savedCardView();
  main.querySelectorAll('details[data-key]').forEach(d=>{if(ui.open[d.dataset.key]!==undefined)d.open=ui.open[d.dataset.key];});
  main.querySelectorAll('input[data-focus]').forEach(el=>{if(Object.hasOwn(ui.draftFields||{},el.dataset.focus))el.value=ui.draftFields[el.dataset.focus];});
  scrolls.forEach(([cls,x])=>main.querySelectorAll(`.${cls}`).forEach(e=>e.scrollLeft=x));
  if(focusKey){const target=[...main.querySelectorAll('[data-focus]')].find(e=>e.dataset.focus===focusKey);if(target){target.focus({preventScroll:true});try{target.setSelectionRange(selection,selectionEnd,selectionDirection);}catch{}}}
  document.querySelectorAll('#navigation a').forEach(a=>{const current=a.hash.slice(1)===ui.view||(a.hash==='#courses'&&['round','live-card'].includes(ui.view))||(a.hash==='#history'&&ui.view==='card');if(current)a.setAttribute('aria-current','page');else a.removeAttribute('aria-current');});
  saveUI();
  syncWakeLock();
}
function download(raw,name,type='application/json'){
  const url=URL.createObjectURL(new Blob([raw],{type})),a=document.createElement('a');a.href=url;a.download=name;a.click();setTimeout(()=>URL.revokeObjectURL(url),2000);
}
function focus(key){requestAnimationFrame(()=>[...main.querySelectorAll('[data-focus]')].find(e=>e.dataset.focus===key)?.focus());}
function closeGroup(rid){const group=[...main.querySelectorAll('details[data-key]')].find(el=>el.dataset.key===`group-${rid}`);if(group)group.open=false;ui.open[`group-${rid}`]=false;saveUI();}
function moving(array,from,to){if(from<0||to<0||to>=array.length)return;array.splice(to,0,array.splice(from,1)[0]);}
function targetCourse(b,key,isDraft=false){const c=isDraft?b.draft:b.courses.find(c=>c.id===key);if(!c)throw Error('This course is no longer available.');return c;}
function beginCourseEdit(b,c){
  if(c){if(b.draft?.id!==c.id||b.draft?.layoutId!==c.layoutId){
    b.draft=M.clone(c);
    // Keep an incomplete field entered with the earlier saved-course editor.
    for(const [field,key] of [['name','course'],['layout','layout']]){const oldKey=`${key}-saved-${c.id}`;if(Object.hasOwn(ui.draftFields||{},oldKey)){b.draft[field]=ui.draftFields[oldKey];delete ui.draftFields[oldKey];}}
  }}
  else b.draft ||= M.newCourse();
  ui.editorId=b.draft.id;ui.editorDraft=true;
  // Field buffers belong to this editing context, never a previously opened course.
  if(c){delete ui.draftFields?.['course-draft'];delete ui.draftFields?.['layout-draft'];}
}
function confirmDelete(kind,name,trigger){
  const owner=trigger.closest('details'),returnFocus=owner?.querySelector('summary')||trigger;
  if(owner)owner.open=false;
  const dialog=document.createElement('dialog');dialog.className='delete-confirm';
  dialog.setAttribute('aria-labelledby','delete-title');dialog.setAttribute('aria-describedby','delete-description');
  dialog.innerHTML=`<form method="dialog"><h2 id="delete-title">Delete ${esc(name)}?</h2><p id="delete-description">${kind==='course'?'Played rounds keep their scorecards and this layout.':'They leave the Players list. Rounds they played keep their scores.'}</p><div class="row"><button value="cancel" autofocus>Cancel</button><button value="delete" class="danger">Delete</button></div></form>`;
  document.body.append(dialog);dialog.showModal();
  dialog.addEventListener('click',event=>{const r=dialog.getBoundingClientRect();if(event.target===dialog&&(event.clientX<r.left||event.clientX>r.right||event.clientY<r.top||event.clientY>r.bottom))dialog.close('cancel');});
  return new Promise(resolve=>dialog.addEventListener('close',()=>{const accepted=dialog.returnValue==='delete';dialog.remove();if(returnFocus.isConnected)returnFocus.focus({preventScroll:true});resolve(accepted);},{once:true}));
}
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
    if(action==='clear-history-filter'){ui[el.dataset.type==='courses'?'historyCourses':'historyPlayers']=[];render();return;}
    if(action==='close-history-filter'){const menu=el.closest('details');menu.open=false;ui.open[`filter-${el.dataset.type}`]=false;menu.querySelector('summary').focus();saveUI();return;}
    if(action==='fullscreen'){await toggleFullscreen();return;}
    if(action==='keep-awake'){ui.keepAwake=!wakeSentinel;saveUI();await syncWakeLock(true);return;}
    if(action==='settings'){ui.settingsReturn=ui.view;navigate('scorebook');return;}
    if(action==='back-settings'){navigate(ui.settingsReturn||'courses');return;}
    if(action==='udisc'){ui.settingsReturn='history';review=null;importFailure='';udiscPicked=false;navigate('udisc');main.querySelector('[data-file="udisc"]').click();return;}
    if(action==='courses'){navigate('courses');return;}
    if(action==='edit-course'){if(!await change(b=>{const c=b.courses.find(c=>c.id===cid)||b.active?.course;if(!c||c.id!==cid)throw Error('This course is no longer available.');beginCourseEdit(b,c);} ,{render:false}))return;ui.editorReturn=el.dataset.from==='round'?'live-card':'courses';navigate('edit-course');return;}
    if(action==='back-editor'){if(ui.editorDraft&&book.draft?.name.trim()&&book.courses.some(c=>c.id===book.draft.id)&&!M.courseDraftProblem(book)){if(!await change(b=>M.applyCourseDraft(b,true),{render:false}))return;}navigate(ui.editorReturn||'courses');return;}
    if(action==='done-course'){
      const draft=el.dataset.draft==='true';
      if(await change(b=>{const c=targetCourse(b,cid,draft);if(!c.name.trim())throw Error('Enter a course name.');c.parsVerified=true;if(draft)M.applyCourseDraft(b,true);}))navigate(ui.editorReturn||'courses');return;
    }
    if(action==='choose-layout'){await change(b=>{const c=targetCourse(b,cid,el.dataset.draft==='true');Object.assign(c,M.selectLayout(c,el.dataset.layout));});return;}
    if(action==='hole-count'||action==='par-step'){await change(b=>{const c=targetCourse(b,cid,el.dataset.draft==='true');editCourseNumber(c,action==='hole-count'?'holes':'par',action==='hole-count'?+el.dataset.count:Math.max(1,Math.min(9,c.pars[h]+ +el.dataset.delta)),h);});return;}
    if(action==='open-player'){ui.playerId=p;navigate('profile');return;}
    if(action==='back-profile'){navigate('players');return;}
    if(action==='create-player'){let id;await change(b=>{id=M.id();b.players.push({id,name:'',removed:false});});ui.playerId=id;navigate('profile');focus(`player-${id}`);return;}
    if(action==='edit-roster'){await change(b=>{b.active.joinHole=b.active.hole;b.active.joining=[];});return;}
    if(action==='done-roster'){await change(b=>{delete b.active.joinHole;delete b.active.joining;});return;}
    if(action==='clear-roster'){await change(b=>{b.active.players=[];b.active.scores={};},{undoLabel:'Players cleared.'});return;}
    if(action==='choose-player'){await change(b=>{const i=+el.dataset.index;if(i===b.active.players.length)M.addPlayer(b.active,p);else M.replacePlayer(b.active,i,p);});return;}
    if(action==='new-round-player'){let id;await change(b=>{id=M.id();b.players.push({id,name:'',removed:false});const i=+el.dataset.index;if(i===b.active.players.length)M.addPlayer(b.active,id);else M.replacePlayer(b.active,i,id);});ui.renamePlayer=id;render();focus(`player-${id}`);return;}
    if(action==='rename-player'){ui.renamePlayer=p;render();focus(`player-${p}`);return;}
    if(action==='done-rename'){ui.renamePlayer=null;render();return;}
    if(action==='end-overview'){await change(b=>M.endRound(b),{undoLabel:'Round kept in History.'});return;}
    if(action==='reload'){location.reload();return;}
    if(action==='dismiss'){notice='';showNotice();return;}
    if(action==='undo'){
      const before=undo;if(before&&await change((_,s)=>{s.book=M.clone(before.book);s.photos=M.clone(before.photos);}))notify('Previous scorebook restored.');return;
    }
    if(action==='new-course'){if(!await change(b=>beginCourseEdit(b),{render:false}))return;ui.editorReturn='courses';navigate('edit-course');if(!book.draft.name.trim())focus('course-draft');return;}
    if(action==='focus-draft'){focus('course-draft');return;}
    if(action==='clear-search'){ui.query='';render();return;}
    if(action==='clear-filters'){ui.historyCourse='';ui.historyPlayer='';ui.historyCourses=[];ui.historyPlayers=[];render();return;}
    if(action==='star'){await change(b=>{const c=targetCourse(b,cid,el.dataset.draft==='true');c.starred=!c.starred;});return;}
    if(action==='verify'){await change(b=>targetCourse(b,cid,el.dataset.draft==='true').parsVerified=true);return;}
    if(action==='save-course'){
      if(await change(b=>{if(!b.draft?.name.trim())throw Error('Give this course a name.');b.draft.name=b.draft.name.trim();b.courses.unshift(b.draft);delete b.draft;}))notify('Course added.');return;
    }
    if(action==='discard-draft'){await change(b=>delete b.draft,{undoLabel:'Course draft discarded.'});return;}
    if(action==='delete-course'){const c=book.draft?.id===cid?book.draft:book.courses.find(c=>c.id===cid);if(!c||!await confirmDelete('course',c.name||'this course',el))return;if(await change(b=>{if(b.active?.course.id===cid)throw Error('End this course’s round before deleting it.');b.courses=b.courses.filter(c=>c.id!==cid);if(b.draft?.id===cid)delete b.draft;if(b.lastCourse===cid)delete b.lastCourse;},{undoLabel:'Course deleted. Saved scorecards kept their layout.'}))navigate('courses');return;}
    if(action==='add-layout'){
      await change(b=>{const c=targetCourse(b,cid,el.dataset.draft==='true'),options=M.layouts(c),l={id:M.id(),name:'New layout',pars:Array(9).fill(3),source:'',parsVerified:false};Object.assign(c,M.selectLayout({...c,layouts:[...options,l]},l.id));});focus(cid==='draft'?'layout-draft':`layout-saved-${cid}`);return;
    }
    if(action==='delete-layout'){
      await change(b=>{const c=targetCourse(b,cid,el.dataset.draft==='true'),options=M.layouts(c).filter(l=>l.id!==c.layoutId);if(!options.length)throw Error('Keep at least one layout on this course.');const next=M.selectLayout(c,options[0].id);next.layouts=options;Object.assign(c,next);},{undoLabel:'Layout deleted. Saved scorecards kept their layout.'});return;
    }
    if(action==='move-course'){await change(b=>moving(b.courses,b.courses.findIndex(c=>c.id===cid),b.courses.findIndex(c=>c.id===cid)+ +direction));return;}
    if(action==='start'){if(await change(b=>M.startRound(b,targetCourse(b,cid,el.dataset.draft==='true'))))navigate('round');return;}
    if(action==='continue'){navigate('round');return;}
    if(action==='live-card'){navigate('live-card');return;}
    if(action==='back-history'){navigate(ui.cardReturn||'history');return;}
    if(action==='submit-player'||action==='submit-round-player'){el.closest('form').requestSubmit();return;}
    if(action==='me'){await change(b=>{if(b.me===p)delete b.me;else b.me=p;});return;}
    if(action==='move-player'){
      await change(b=>{const visible=b.players.filter(p=>!p.removed),index=visible.findIndex(x=>x.id===p);moving(visible,index,index+ +direction);let i=0;b.players=b.players.map(x=>x.removed?x:visible[i++]);});return;
    }
    if(action==='delete-player'){
      const person=book.players.find(x=>x.id===p);if(!person||!await confirmDelete('player',person.name||'Player',el))return;
      if(await change(b=>{const person=b.players.find(x=>x.id===p);if(person)person.removed=true;b.lastPlayers=b.lastPlayers.filter(x=>x!==p);if(b.me===p)delete b.me;if(b.active&&!b.active.recorded.length&&Object.values(b.active.scores).every(row=>row.every(s=>s===null)))M.removePlayer(b.active,p);},{undoLabel:'Player deleted. Historical names and scores kept.'}))navigate('players');return;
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
        if(action==='finish'&&book.rounds.some(r=>r.id===roundId)){ui.cardId=roundId;ui.cardReturn='courses';navigate('card');}else navigate('courses');
      }return;
    }
    if(action==='open-card'){ui.cardId=rid;ui.cardReturn=ui.view;navigate('card');return;}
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
      if(ok){review=null;importFailure='';ui.historyCourse='';ui.historyPlayer='';ui.historyCourses=[];ui.historyPlayers=[];if(plan.type==='archive'){ui.draftFields={};ui.parBuffers={};ui.editScore=null;}render();}return;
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
  if(key==='history-search'){ui[el.dataset.type==='courses'?'historyCoursesSearch':'historyPlayersSearch']=el.value;render();return;}
  if(['new-player','round-player'].includes(key)){ui[key==='new-player'?'newPlayer':'roundPlayer']=el.value;saveUI();return;}
  if(key==='player-query'){ui.playerQuery=el.value;render();return;}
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
    if(key==='course-name'){const done=main.querySelector('[data-action="done-course"]');if(done)done.disabled=!value.trim();}
    change(b=>{if(key==='player-name')b.players.find(p=>p.id===el.dataset.player).name=value;else targetCourse(b,el.dataset.course,el.dataset.draft==='true')[key==='course-name'?'name':'layout']=value;},{render:false});
  }
});
document.addEventListener('change',async event=>{
  const el=event.target,key=el.dataset.field;
  if(el.dataset.file){
    const file=el.files[0];if(!file)return;
    const type=el.dataset.file;if(type==='udisc')udiscPicked=true;review=null;importFailure='';
    try{
      const limit=(type==='archive'?24:8)*1024*1024;if(file.size>limit)throw Error(`File exceeds the ${type==='archive'?24:8} MB limit.`);
      const raw=new TextDecoder('utf-8',{fatal:true}).decode(await file.arrayBuffer());await queue;
      review=type==='archive'?{type,archive:M.decodeArchive(raw),revision:snapshot.revision}:{type,plan:planUDisc(raw,book),revision:snapshot.revision};
    }catch(e){importFailure=e.message;}render();main.querySelector('.review')?.scrollIntoView({block:'start'});return;
  }
  if(!key)return;
  if(key==='history-choice'){const key=el.dataset.type==='courses'?'historyCourses':'historyPlayers';ui[key]=el.checked?[...ui[key],el.value]:ui[key].filter(id=>id!==el.value);render();return;}
  if(key==='holes-choice'&&el.value){await change(b=>editCourseNumber(targetCourse(b,el.dataset.course,el.dataset.draft==='true'),'holes',+el.value));return;}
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
document.addEventListener('cancel',event=>{if(event.target.dataset.file==='udisc'&&!udiscPicked&&!review)navigate('history');},true);
window.addEventListener('hashchange',()=>{
  const view=location.hash.slice(1);if(['courses','players','history','round','card','live-card','scorebook','edit-course','profile','udisc'].includes(view)){ui.view=view;ui.editScore=null;render();}
});

let wakeSentinel=null,wakePending=false;
function wakeLockState(){document.querySelectorAll('[data-action="keep-awake"]').forEach(b=>b.setAttribute('aria-checked',String(!!wakeSentinel&&!wakeSentinel.released)));}
async function syncWakeLock(interactive=false){
  const wanted=ui.view==='round'&&ui.keepAwake!==false&&document.visibilityState==='visible';
  if(!wanted){const previous=wakeSentinel;wakeSentinel=null;await previous?.release().catch(()=>{});wakeLockState();return;}
  if(!('wakeLock' in navigator)){if(interactive)notify('Keep screen on is unavailable in this browser.');return;}
  if(wakeSentinel&&!wakeSentinel.released||wakePending)return;
  wakePending=true;
  try{
    const sentinel=await navigator.wakeLock.request('screen');
    if(ui.view!=='round'||ui.keepAwake===false||document.visibilityState!=='visible'){await sentinel.release();return;}
    wakeSentinel=sentinel;
    sentinel.addEventListener('release',()=>{if(wakeSentinel===sentinel)wakeSentinel=null;wakeLockState();});
  }catch(e){if(interactive)notify(`Keep screen on: ${e.message}`);}
  finally{wakePending=false;wakeLockState();}
}
document.addEventListener('visibilitychange',()=>syncWakeLock());
function fullscreenState(){document.querySelectorAll('[data-action="fullscreen"]').forEach(b=>{b.innerHTML=`${glyph('fullscreen')}<span>${document.fullscreenElement?'Exit fullscreen':'Fullscreen'}</span>`;b.setAttribute('aria-pressed',String(!!document.fullscreenElement));});}
async function toggleFullscreen(){try{if(document.fullscreenElement)await document.exitFullscreen();else if(document.fullscreenEnabled&&document.documentElement.requestFullscreen)await document.documentElement.requestFullscreen();else throw Error('Fullscreen is unavailable in this browser');fullscreenState();}catch(e){notify(`Fullscreen: ${e.message}. Your scores and drafts are kept.`);}}
document.addEventListener('fullscreenchange',fullscreenState);
document.addEventListener('fullscreenerror',()=>notify('Fullscreen was refused by the browser. Your scores and drafts are kept.'));
document.addEventListener('click',event=>{
  document.querySelectorAll('.context-menu[open]').forEach(menu=>{if(event.target.isConnected&&!menu.contains(event.target))menu.open=false;});
});
// Theme.Tool: long press shows the name without executing. Hover and focus offer the same help.
const toolHelp=document.createElement('div');toolHelp.id='tool-help';toolHelp.className='tool-help';toolHelp.role='tooltip';toolHelp.hidden=true;document.body.append(toolHelp);
let helpAnchor,helpTimer,helpPress,suppressHelpClick;
function hideToolHelp(){if(helpAnchor)helpAnchor.removeAttribute('aria-describedby');helpAnchor=null;toolHelp.hidden=true;}
function showToolHelp(anchor){
  hideToolHelp();helpAnchor=anchor;anchor.setAttribute('aria-describedby',toolHelp.id);toolHelp.textContent=anchor.dataset.help;toolHelp.hidden=false;
  const r=anchor.getBoundingClientRect(),w=toolHelp.offsetWidth,h=toolHelp.offsetHeight;
  toolHelp.style.left=`${Math.max(8,Math.min(innerWidth-w-8,r.left+(r.width-w)/2))}px`;
  toolHelp.style.top=`${r.top>=h+12?r.top-h-8:Math.min(innerHeight-h-8,r.bottom+8)}px`;
}
document.addEventListener('pointerover',event=>{const anchor=event.target.closest('[data-help]');if(event.pointerType==='mouse'&&anchor&&!anchor.contains(event.relatedTarget))showToolHelp(anchor);});
document.addEventListener('pointerout',event=>{if(event.pointerType==='mouse'&&helpAnchor&&!helpAnchor.contains(event.relatedTarget))hideToolHelp();});
document.addEventListener('focusin',event=>{const anchor=event.target.closest('[data-help]');if(anchor)showToolHelp(anchor);else hideToolHelp();});
document.addEventListener('focusout',hideToolHelp);
document.addEventListener('pointerdown',event=>{
  clearTimeout(helpTimer);hideToolHelp();const anchor=event.target.closest('[data-help]');if(!anchor||event.button!==0)return;
  helpPress={anchor,x:event.clientX,y:event.clientY,id:event.pointerId};
  helpTimer=setTimeout(()=>{if(helpPress){suppressHelpClick=anchor;showToolHelp(anchor);helpPress=null;}},500);
});
document.addEventListener('pointermove',event=>{if(helpPress&&(Math.abs(event.clientX-helpPress.x)>10||Math.abs(event.clientY-helpPress.y)>10)){clearTimeout(helpTimer);helpPress=null;}});
document.addEventListener('pointerup',()=>{clearTimeout(helpTimer);helpPress=null;});
document.addEventListener('pointercancel',()=>{clearTimeout(helpTimer);helpPress=null;});
document.addEventListener('contextmenu',event=>{const anchor=event.target.closest('[data-help]');if(anchor){event.preventDefault();suppressHelpClick=anchor;showToolHelp(anchor);}});
document.addEventListener('click',event=>{const anchor=event.target.closest('[data-help]');if(anchor&&anchor===suppressHelpClick){event.preventDefault();event.stopImmediatePropagation();suppressHelpClick=null;}else {suppressHelpClick=null;hideToolHelp();}},{capture:true});
window.addEventListener('scroll',hideToolHelp,{passive:true});window.addEventListener('resize',hideToolHelp);
document.addEventListener('keydown',event=>{
  if(event.key==='Escape'){
    if(!toolHelp.hidden){hideToolHelp();event.preventDefault();return;}
    if(document.querySelector('dialog[open]'))return;
    const open=[...document.querySelectorAll('.context-menu[open]')].pop();
    if(open){event.preventDefault();open.open=false;open.querySelector('summary').focus();}
    else if(ui.renamePlayer){ui.renamePlayer=null;render();}
    else if(ui.editScore){const selected=ui.editScore;ui.editScore=null;render();focus(`cell-${selected.round}-${selected.player}-${selected.hole}`);}
  }
  if(event.key==='Enter'&&event.target.matches('[data-field="course-name"]')){event.preventDefault();main.querySelector('[data-field="layout-name"]')?.focus();}
  else if(event.key==='Enter'&&event.target.matches('[data-field="layout-name"],[data-field="player-name"]')){event.preventDefault();ui.renamePlayer=null;event.target.blur();if(ui.view==='round')render();}
});
let swipe;
main.addEventListener('pointerdown',event=>{if(ui.view==='round'&&!event.target.closest('button,input,summary,.context-menu'))swipe={x:event.clientX,y:event.clientY,id:event.pointerId};});
main.addEventListener('pointercancel',()=>{swipe=null;});
main.addEventListener('pointerup',async event=>{if(!swipe||swipe.id!==event.pointerId)return;const dx=event.clientX-swipe.x,dy=event.clientY-swipe.y;swipe=null;if(Math.abs(dx)>64&&Math.abs(dx)>Math.abs(dy)*1.5){if(dx>0)await change(b=>{b.active.hole=Math.max(0,b.active.hole-1);delete b.active.joinHole;delete b.active.joining;});else if(book.active.players.length)await change(b=>M.nextHole(b.active));}});

// Reorder.kt: hold, move within the displayed group, then keep the list in place.
function reorderKeys(group,b=book){
  if(group==='round')return [...(b.active?.players||[])];
  if(group==='players')return b.players.filter(p=>!p.removed).map(p=>p.id);
  return b.courses.filter(c=>c.id!==b.active?.course.id&&personalCourse(c,b)===(group==='courses-personal')).map(c=>c.id);
}
function applyOrder(b,group,ids){
  const allowed=reorderKeys(group,b);
  if(ids.length!==allowed.length||ids.some(id=>!allowed.includes(id)))return;
  if(group==='round'){b.active.players=[...ids];return;}
  const collection=group==='players'?'players':'courses',items=new Map(b[collection].map(item=>[item.id,item]));let next=0;
  b[collection]=b[collection].map(item=>allowed.includes(item.id)?items.get(ids[next++]):item);
}
let reorderDrag,suppressReorderClick=false;
function startReorder(target,x,y,touch){
  const row=target.closest('[data-reorder]'),control=target.closest('button,input,select,summary,a');
  if(!row||(control&&control!==row)||target.closest('.context-menu'))return;
  const pending={row,x,y,touch,active:false,group:row.dataset.reorder};
  pending.timer=setTimeout(()=>{if(reorderDrag!==pending)return;pending.active=true;swipe=null;row.classList.add('reorder-picked');document.body.classList.add('reordering');},450);
  reorderDrag=pending;
}
function moveReorder(x,y,event){
  const drag=reorderDrag;if(!drag)return;
  if(!drag.active){if(Math.hypot(x-drag.x,y-drag.y)>8){clearTimeout(drag.timer);reorderDrag=null;}return;}
  event.preventDefault();
  const rows=[...main.querySelectorAll('[data-reorder]')].filter(row=>row.dataset.reorder===drag.group),hit=rows.find(row=>{const r=row.getBoundingClientRect();return row!==drag.row&&x>=r.left&&x<=r.right&&y>=r.top&&y<=r.bottom;});
  if(hit){const before=rows.indexOf(hit)<rows.indexOf(drag.row);hit.parentNode.insertBefore(drag.row,before?hit:hit.nextSibling);}
}
async function endReorder(){
  const drag=reorderDrag;if(!drag)return;clearTimeout(drag.timer);reorderDrag=null;
  if(!drag.active)return;
  suppressReorderClick=true;setTimeout(()=>suppressReorderClick=false,100);
  drag.row.classList.remove('reorder-picked');document.body.classList.remove('reordering');
  const ids=[...main.querySelectorAll('[data-reorder]')].filter(row=>row.dataset.reorder===drag.group).map(row=>row.dataset.reorderId);
  await change(b=>applyOrder(b,drag.group,ids));
}
main.addEventListener('pointerdown',event=>{if(event.pointerType!=='touch'&&event.button===0)startReorder(event.target,event.clientX,event.clientY,false);});
window.addEventListener('pointermove',event=>{if(reorderDrag&&!reorderDrag.touch)moveReorder(event.clientX,event.clientY,event);});
window.addEventListener('pointerup',()=>{if(reorderDrag&&!reorderDrag.touch)endReorder();});
window.addEventListener('pointercancel',()=>{if(reorderDrag&&!reorderDrag.touch)endReorder();});
main.addEventListener('touchstart',event=>{if(event.touches.length===1){const t=event.touches[0];startReorder(event.target,t.clientX,t.clientY,true);}},{passive:true});
main.addEventListener('touchmove',event=>{if(reorderDrag?.touch&&event.touches.length===1){const t=event.touches[0];moveReorder(t.clientX,t.clientY,event);}},{passive:false});
main.addEventListener('touchend',()=>{if(reorderDrag?.touch)endReorder();});
main.addEventListener('touchcancel',()=>{if(reorderDrag?.touch)endReorder();});
main.addEventListener('contextmenu',event=>{if(reorderDrag?.active){event.preventDefault();}});
main.addEventListener('click',event=>{if(suppressReorderClick){event.preventDefault();event.stopImmediatePropagation();}},{capture:true});
main.addEventListener('keydown',async event=>{
  if(!event.altKey||!['ArrowUp','ArrowDown'].includes(event.key))return;
  const row=event.target.closest('[data-reorder]');if(!row||event.target!==row)return;
  event.preventDefault();const {reorder:group,reorderId:id}=row.dataset,ids=reorderKeys(group),index=ids.indexOf(id),to=index+(event.key==='ArrowUp'?-1:1);
  if(index<0||to<0||to>=ids.length)return;moving(ids,index,to);
  if(await change(b=>applyOrder(b,group,ids)))main.querySelector(`[data-reorder-id="${CSS.escape(id)}"]`)?.focus({preventScroll:true});
});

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
  const hash=location.hash.slice(1);if(['courses','players','history','round','card','live-card','scorebook','edit-course','profile','udisc'].includes(hash))ui.view=hash;
  // A reload can land between the completed draft transaction and its navigation.
  // Recover the saved course rather than leaving a now-empty draft editor open.
  if(ui.editorDraft&&!book.draft){
    ui.editorDraft=false;
    if(ui.view==='edit-course'&&!book.courses.some(c=>c.id===ui.editorId)){
      ui.view='courses';history.replaceState(null,'','#courses');
    }
    saveUI();
  }
  render();offlineSetup();
}catch(e){main.innerHTML=`<div class="empty"><h1>Scorebook unavailable</h1><p>${esc(e.message)}</p><p>Allow browser storage for this site and reload. Existing saved data has not been replaced.</p>${button('Retry opening scorebook','reload')}</div>`;}
