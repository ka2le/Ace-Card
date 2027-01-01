import {useLanguage, t, locale, displayLayout} from './language.mjs';
import {locate, nearby, openPicker, coordinates} from './location.mjs';
import * as M from './model.mjs';
import {openStore} from './storage.mjs';
import {planUDisc} from './udisc.mjs';
const $=s=>document.querySelector(s), main=$('#main');
const esc=s=>String(s??'').replace(/[&<>"']/g,c=>({'&':'&amp;','<':'&lt;','>':'&gt;','"':'&quot;',"'":'&#39;'}[c]));
const attr=(key,value)=>`${key}="${esc(value)}"`;
const button=(text,action,options='')=>`<button type="button" data-action="${action}" ${options}>${text}</button>`;
const primary=(text,action,options='')=>button(`${text}<span class="disc" aria-hidden="true"></span>`,action,`class="primary" ${options}`);
const field=(label,value,type,options='')=>`<label><span class="field-label">${label}</span><input type="${type}" value="${esc(value)}" ${options}></label>`;
const date=n=>{const d=new Date(n);return `${d.getDate()} ${d.toLocaleDateString(locale(),{month:'short'})} ${d.getFullYear()}`;};
const colors=['#dce7ef','#f1e6d3','#dde9d9','#f1deda','#e7e1ef','#eae7d1'];
const holes=['#c9d8c5','#e3d3bc','#c4d3dc','#d9c6c0','#cfd6b8','#d2cadc','#e2dab0','#bfd3cf','#dccab5','#c8cfda','#d6d9c2','#e0c9c4','#c2d5c2','#d8d0be','#c6d6e0','#ddd2c9','#cbd3be','#d3cdd8'];
let ui;try{ui=JSON.parse(localStorage.getItem('acecard-web-ui-v1'))||{};}catch{ui={};}
ui={view:'courses',query:'',open:{},...ui};
function applyLanguage() {
  useLanguage(ui.language);
  document.documentElement.lang=ui.language==='sv'?'sv':'en';
  document.querySelectorAll('#navigation a').forEach((a,i)=>a.textContent=t(['Courses','Players','History'][i]));
  $('#navigation').setAttribute('aria-label',t('Scorebook'));
  $('.skip').textContent=t('Skip to scorebook');
}
applyLanguage();
ui.historyCourses ||= ui.historyCourse?[ui.historyCourse]:[];
ui.historyPlayers ||= ui.historyPlayer?[ui.historyPlayer]:[];
let store, snapshot, book, queue=Promise.resolve(), undo, review, udiscPicked=false, importFailure='', failure='', notice='', offline='Preparing offline files…';
function saveUI(){try{localStorage.setItem('acecard-web-ui-v1',JSON.stringify(ui));}catch{/* Book storage is checked separately. */}}
function notify(message){notice=message;showNotice();}
function showNotice(){const n=$('#notice');n.hidden=!notice;n.innerHTML=notice?`<span>${esc(t(notice))}</span>${undo?button(t('Undo'),'undo'):''}${button(t('Dismiss'),'dismiss',`aria-label="${t('Dismiss message')}"`)}`:'';}
function showError(message){failure=message;$('#error').hidden=!message;$('#error').innerHTML=message?`${esc(t(message))} ${button(t('Reload saved scores'),'reload')}`:'';}
let pendingScores=[];
function showPending(){
  let alert=$('#score-retry');
  if(!alert){alert=document.createElement('div');alert.id='score-retry';alert.setAttribute('role','alert');main.before(alert);}
  const edit=pendingScores.findLast(item=>item.saved?ui.view==='card'&&ui.cardId===item.rid:['live-card','round'].includes(ui.view));
  alert.hidden=!edit;
  if(!edit){alert.replaceChildren();return;}
  const name=playerName(edit.p);
  const message=t(`Could not save ${name}’s score of ${edit.intended} on hole ${edit.h+1}.`,
    `Det gick inte att spara resultatet för ${name}, ${edit.intended} kast på hål ${edit.h+1}.`);
  alert.innerHTML=`<span>${esc(message)}</span>${button(t('Retry saving'),'retry-score')}
    ${button(t('Discard change','Kasta ändring'),'discard-score')}<details><summary>${t('Details','Detaljer')}</summary>${esc(t(edit.reason))}</details>`;
  alert.querySelector('button').onclick=()=>saveScore({...edit},true);
  alert.querySelector('[data-action="discard-score"]').onclick=()=>{pendingScores=pendingScores.filter(item=>item!==edit);showPending();};
}
function sameScore(a,b){return a.rid===b.rid&&a.p===b.p&&a.h===b.h&&a.saved===b.saved;}
function saveScore(edit,retry=false){
  return change(b=>{
    const r=edit.saved?b.rounds.find(x=>x.id===edit.rid):b.active;
    if(!r||r.id!==edit.rid)throw Error(t('This round is no longer available.'));
    if(!retry){
      edit.original=r.scores[edit.p]?.[edit.h]??null;
      edit.par=r.course.pars[edit.h];
      edit.intended=edit.delta===0?edit.par:Math.max(1,Math.min(30,M.score(r,edit.p,edit.h)+edit.delta));
    }
    M.applyScore(b,edit);
  },{scoreEdit:edit});
}
function incorporatePending(b,hole){
  for(const edit of pendingScores){
    if(!edit.saved&&(hole==null||edit.h===hole)&&M.scoreTarget(b,edit))M.applyScore(b,edit);
  }
}
function change(fn,{render:rerender=true,undoLabel,scoreEdit,replace=false,cleared,ending=false,advance=false}={}) {
  queue=queue.then(async()=>{
    const before=M.clone(snapshot), next=M.clone(snapshot);
    try{
      if(ending||advance){
        incorporatePending(next.book,advance?next.book.active?.hole:null);
        if(ending)before.book=M.clone(next.book);
      }
      await fn(next.book,next);
      if(ui.view==='edit-course'&&ui.editorDraft&&next.book.draft?.id===ui.editorId){
        M.applyCourseDraft(next.book,false,originalPars.get(next.book.draft.layoutId));
      }
      const keptPhotos=new Set(M.allImages(next.book));
      for(const name of Object.keys(next.photos))if(!keptPhotos.has(name))delete next.photos[name];
      // CourseEditor saves valid existing-course edits directly into the active layout.
      if(ui.view==='edit-course'&&!ui.editorDraft&&next.book.active){
        const c=next.book.courses.find(c=>c.id===ui.editorId),previous=snapshot.book.courses.find(c=>c.id===ui.editorId);
        if(c&&previous&&JSON.stringify(c)!==JSON.stringify(previous)&&M.usesLayout(next.book,c))M.reviseCourse(next.book.active,c);
      }
      M.validateBook(next.book);
      next.revision=(snapshot.revision||0)+1;
      try{await store.write(next,snapshot.revision||0);}
      catch(error){
        if(!scoreEdit||error.name==='ConflictError')throw error;
        pendingScores=pendingScores.filter(item=>!sameScore(item,scoreEdit));
        pendingScores.push({...scoreEdit,reason:error.message});
        showError('');showPending();return false;
      }
      pendingScores=replace?[]:pendingScores.filter(item=>(!scoreEdit||!sameScore(item,scoreEdit))&&M.scoreTarget(next.book,item));
      const keepClear=!replace&&!undoLabel&&undo?.cell&&M.scoreTarget(next.book,undo.cell)&&!pendingScores.some(e=>sameScore(e,undo.cell));
      snapshot=next;book=next.book;
      if(!keepClear){
        undo=cleared?{cell:cleared}:undoLabel?{...before,ending}:null;
        notice=undoLabel||'';
      }
      showError('');showNotice();showPending();
      if(rerender)render();
      return true;
    }catch(e){showError(e.message);if(rerender)render();return false;}
  });return queue;
}
function navigate(view){
  resetLocationRequest(); photoFailure='';review=null;importFailure='';
  ui.scroll ||= {};ui.scroll[ui.view]=scrollY;ui.view=view;ui.editScore=null;saveUI();if(location.hash.slice(1)!==view)history.pushState(null,'',`#${view}`);render();window.scrollTo(0,ui.scroll[view]||0);}
let labels;
function playerName(p){return labels.get(p)?.full||t('Unnamed player');}
function tint(p){return colors[(labels.get(p)?.slot||0)%colors.length];}
function nameLabel(p,codeOnly=false){
  const {full,code,compact}=labels.get(p);
  return button(esc(codeOnly?code:full),'reveal',`class="player-label ${codeOnly?'code fig':'fit-name'}" data-help="${esc(full)}" data-compact="${esc(compact)}" data-code="${esc(code)}" aria-label="${esc(full)}"`);
}
function fitNames(){
  const nodes=main.querySelectorAll('.fit-name');
  for(const node of nodes)node.textContent=node.dataset.help;
  for(const key of ['compact','code']){
    const short=[...nodes].filter(node=>node.scrollWidth>node.clientWidth+1);
    for(const node of short)node.textContent=node.dataset[key];
  }
  for(const node of nodes){
    const shortened=node.textContent!==node.dataset.help;
    node.disabled=!shortened;
    if(!shortened)node.tabIndex=-1;else node.removeAttribute('tabindex');
  }
}
function avatar(p){return `<span class="avatar ${book.me===p?'is-me':''}" style="background:${tint(p)}">${esc(labels.get(p).code)}</span>`;}
function mark(s,p){return `<span class="scoremark ${M.result(s,p)}" aria-label="${s} ${t('throws','kast')}, ${M.relative(s-p)} ${t('to par','mot par')}">${s}</span>`;}
function stepper(r,p,h,scope='live',context=scope){
  const s=M.score(r,p,h), data=`data-player="${esc(p)}" data-hole="${h}" data-round="${esc(r.id)}" data-scope="${scope}"`;
  return `<div class="stepper ${M.result(s,r.course.pars[h])} ${r.scores[p]?.[h]==null?'assumed':''}">${button('−','score',`${data} data-delta="-1" data-focus="step-${context}-${esc(r.id)}-${esc(p)}-${h}-minus" aria-label="${t('Subtract a throw for','Färre kast för')} ${esc(playerName(p))}, ${t('hole','hål')} ${h+1}" ${s<=1?'disabled':''}`)}<div class="score-cell">${mark(s,r.course.pars[h])}</div>${button('+','score',`${data} data-delta="1" data-focus="step-${context}-${esc(r.id)}-${esc(p)}-${h}-plus" aria-label="${t('Add a throw for','Fler kast för')} ${esc(playerName(p))}, ${t('hole','hål')} ${h+1}" ${s>=30?'disabled':''}`)}</div>`;
}
function summary(b){
  const photos=M.allImages(b).length,drafts=M.drafts(b).length,layouts=M.sum(b.courses.map(c=>M.layouts(c).length));
  if(ui.language==='sv')return `Sparade rundor: ${b.rounds.length} (${b.rounds.filter(r=>!r.finished).length} avbrutna), banor: ${b.courses.length}, spelare: ${b.players.length}${b.active?`, pågående runda på ${b.active.course.name}`:''}, slingor ${layouts}, banutkast ${drafts}, utkastbilder ${photos}.`;
  return `${b.rounds.length} saved round${b.rounds.length===1?'':'s'} (${b.rounds.filter(r=>!r.finished).length} partial), ${b.courses.length} courses, ${b.players.length} players${b.active?`, active round on ${b.active.course.name}`:''}, ${layouts} layouts, ${drafts} course draft${drafts===1?'':'s'}, ${photos} draft photos.`;}

const icons={pin:'<path d="M20 10c0 6-8 12-8 12S4 16 4 10a8 8 0 1 1 16 0Z"/><circle cx="12" cy="10" r="3"/>',star:`<path d="m12 3 2.8 5.7 6.3.9-4.55 4.4 1.07 6.2L12 17.3 6.38 20.2l1.07-6.2L2.9 9.6l6.3-.9Z"/>`,'star-filled':`<path fill="currentColor" d="m12 3 2.8 5.7 6.3.9-4.55 4.4 1.07 6.2L12 17.3 6.38 20.2l1.07-6.2L2.9 9.6l6.3-.9Z"/>`,grid:`<rect x="3.5" y="5" width="17" height="14" rx="2.5"/><path d="M3.5 9.6h17M9.2 5v14m5.6-14v14"/>`,settings:`<path d="M3 8h9.4m5.2 0H21M3 16h3.4m5.2 0H21"/><circle cx="15" cy="8" r="2.6"/><circle cx="9" cy="16" r="2.6"/>`,more:`<ellipse cx="12" cy="6.5" rx="3.4" ry="1.4" fill="currentColor" stroke="none"/><ellipse cx="12" cy="12" rx="3.4" ry="1.4" fill="currentColor" stroke="none"/><ellipse cx="12" cy="17.5" rx="3.4" ry="1.4" fill="currentColor" stroke="none"/>`,back:`<path d="m14.5 5.5-6.5 6.5 6.5 6.5"/>`,close:`<path d="m6 6 12 12M6 18 18 6"/>`,fullscreen:`<path d="M8 3H3v5m13-5h5v5M3 16v5h5m13-5v5h-5"/>`};
function glyph(name){return `<svg viewBox="0 0 24 24" aria-hidden="true" fill="none" stroke="currentColor" stroke-width="1.7" stroke-linecap="round" stroke-linejoin="round">${icons[name]||icons.settings}</svg>`;}
function tool(name,label,action,attrs=''){return button(glyph(name),action,`class="tool" aria-label="${esc(label)}" data-help="${esc(label)}" data-focus="tool-${esc(action)}-${esc(label)}" ${attrs}`);}
function fullAction(){return button(`${glyph('fullscreen')}<span>${document.fullscreenElement?t('Exit fullscreen'):t('Fullscreen')}</span>`,'fullscreen',`class="fullscreen-action" aria-pressed="${!!document.fullscreenElement}"`);}
function keepAwakeAction(){return button(`${t('Keep screen on')}<span class="screen-switch" aria-hidden="true"></span>`,'keep-awake',`role="switch" aria-checked="${!!wakeSentinel&&!wakeSentinel.released}" ${'wakeLock' in navigator?'':`aria-description="${t('This browser cannot keep the screen on.')}"`}`);}
function menu(label,items){return `<details class="context-menu"><summary class="tool" aria-label="${esc(label)}" data-help="${esc(label)}" data-focus="menu-${esc(label)}">${glyph('settings')}</summary><div class="menu-items">${items}${fullAction()}</div></details>`;}
function pageHeader(title,back,actions=''){return `<div class="page-head">${back?tool('back',t('Back'),back):''}<h1>${esc(title)}</h1>${actions}</div>`;}
function overviewHeader(title,actions=''){return pageHeader(title,null,actions+tool('settings',t('Settings'),'settings'));}
let fix, locating=false, locationMessage='', locationRequest=0;
function resetLocationRequest(){
  locationRequest++; locating=false; locationMessage='';
}
function locationPanel(c){
  return `<section class="course-location">
    <strong>${glyph('pin')}<span class="${c.lat==null?'':'fig'}">${c.lat==null?t('Course location'):coordinates(c)}</span></strong>
    <div class="row">${button(locating?t('Locating…'):t('Use current location'),'locate',`class="link" ${locating?'disabled':''}`)}
      ${button(t('Pick on map'),'map','class="link"')}</div>
    ${locationMessage?`<div role="alert" class="danger">${esc(t(locationMessage))}</div>`:''}
  </section>`;
}
async function setLocation(id,point) {
  resetLocationRequest();
  await change(b=>{
    const c=targetCourse(b,ui.editorId,ui.editorDraft);
    if(ui.view!=='edit-course'||id!==c.id)throw Error(t('This course is no longer available.'));
    c.lat=point.lat; c.lon=point.lon;
  });
}
async function findLocation(){
  const request=++locationRequest, id=ui.view==='edit-course'?ui.editorId:null;
  locating=true;locationMessage='';if(!id)fix=null;render();
  try{
    const point=await locate(id?1200:1000);
    if(request!==locationRequest)return;
    fix=point;
    if(id)await setLocation(id,point);
    else if(!book.courses.some(c=>nearby(c,fix)))locationMessage=t('No courses within 1 km.', 'Inga banor inom 1 km.');
  }catch(e){if(request===locationRequest)locationMessage=e.message;}
  finally{if(request===locationRequest){locating=false;render();}}
}
// Photos and notes follow the course draft, across all of its layouts.
let photoFailure='';
function photoTray(){
  const label=t('Add images','Lägg till bilder');
  return `<details class="course-photos" data-key="photos-${esc(book.draft?.id)}" ${book.images.length||book.note?'open':''}>
    <summary>${t('Course draft photos')}${book.images.length?` (${book.images.length})`:''}</summary>
    <p class="quiet">${t('These images stay with this draft until you finish setup. Export the scorebook to read them in Android.', 'Bilderna sparas med utkastet tills du är klar. Exportera resultatboken för att läsa av dem i Android.')}</p>
    ${book.images.map((name,i)=>`<div class="row"><a href="data:image/jpeg;base64,${snapshot.photos[name]}" download="${esc(name)}">
      <img src="data:image/jpeg;base64,${snapshot.photos[name]}" alt="${t('Draft course photo')} ${i+1}"></a>
      <span class="grow">${t('Image','Bild')} ${i+1}</span>${tool('close',`${t('Remove image','Ta bort bild')} ${i+1}`,'remove-photo',`data-name="${esc(name)}"`)}</div>`).join('')}
    ${book.images.length<4?`<label class="file-label">${label}<input type="file" accept="image/jpeg,image/png,image/webp" multiple data-file="photo" aria-label="${label}"></label>`:''}
    ${photoFailure?`<p role="alert" class="danger">${esc(t(photoFailure))}</p>`:''}
    ${book.images.length||book.note?`<textarea data-field="photo-note" data-focus="photo-note" aria-label="${t('Optional note','Valfri anteckning')}" placeholder="${t('Optional note, e.g. blue tees','Valfri anteckning, t.ex. blå utkastplatser')}">${esc(book.note)}</textarea>`:''}
  </details>`;
}
async function draftJpeg(file){
  if(!['image/jpeg','image/webp','image/png'].includes(file.type))throw Error(t('Choose a JPEG, PNG or WebP image.', 'Välj en JPEG-, PNG- eller WebP-bild.'));
  const bitmap=await createImageBitmap(file);
  const canvas=document.createElement('canvas'),scale=Math.min(1,2048/Math.max(bitmap.width,bitmap.height));
  canvas.width=Math.max(1,Math.round(bitmap.width*scale)); canvas.height=Math.max(1,Math.round(bitmap.height*scale));
  const ctx=canvas.getContext('2d',{alpha:false});
  ctx.fillStyle='white';ctx.fillRect(0,0,canvas.width,canvas.height);
  ctx.drawImage(bitmap,0,0,canvas.width,canvas.height);
  bitmap.close();
  const data=canvas.toDataURL('image/jpeg',.9).split(',')[1];
  if(!data||atob(data).length>4*1024*1024)throw Error(t('Choose a smaller photo. The JPEG limit is 4 MB.', 'Välj en mindre bild. Gränsen för JPEG är 4 MB.'));
  return data;
}
async function addDraftImages(input){
  const files=[...input.files],photos={};
  if(!files.length)return;
  input.disabled=true;photoFailure='';
  try{
    if(files.length+book.images.length>4)throw Error(t('Choose up to four images in total.', 'Välj högst fyra bilder totalt.'));
    for(const file of files)photos[`${M.id()}.jpg`]=await draftJpeg(file);
    if(!input.isConnected)return;
    await change((b,s)=>{
      b.images.push(...Object.keys(photos));Object.assign(s.photos,photos);
      M.encodeArchive(b,s.photos);
    });
  }catch(e){
    if(!input.isConnected)return;
    photoFailure=`${t('Course draft photos')}: ${e.message}`;render();
  }
}


function courseEditor(c,isDraft=false){
 const cid=isDraft?'draft':c.id,ref=isDraft?'draft':`saved-${c.id}`,data=`data-course="${esc(cid)}" data-draft="${isDraft}"`;
 return `<div class="editor"><input class="course-name" value="${esc(c.name)}" placeholder="${t('Course name')}" aria-label="${t('Course name')}" data-field="course-name" ${data} data-focus="course-${esc(ref)}" maxlength="200"><input class="layout-name" value="${esc(displayLayout(c))}" placeholder="${t('Layout name')}" aria-label="${t('Layout name')}" data-field="layout-name" ${data} data-focus="layout-${esc(ref)}" maxlength="200">${M.layouts(c).length>1?layoutChoice(c,isDraft):''}${button(t('Add layout'),'add-layout',`class="link" ${data} ${!c.name.trim()||M.courseDraftProblem(book)?'disabled':''}`)}
 ${photoTray()}
 ${locationPanel(c)}
 ${/^https?:/.test(c.source)?`<a class="source-link" href="${esc(c.source)}" target="_blank" rel="noopener">${t('Course source & map')}</a>`:''}
 ${!c.parsVerified?`<p>${t('These pars have not been verified. Each hole starts at par 3; check and adjust them before playing.')}</p>`:''}
 <div class="row spread"><strong>${t('Holes')}</strong><strong class="fig">Par ${M.sum(c.pars)}</strong></div>${M.usesLayout(book,c)&&Object.values(book.active.scores).some(row=>row.some(v=>v!=null))?`<p class="quiet">${t('Changing par adjusts recorded throws to keep scores relative to par.','Om du ändrar par justeras registrerade kast så att resultatet mot par behålls.')}</p>`:''}<div class="hole-count">${[9,18,27].map(n=>button(n,'hole-count',`${data} data-count="${n}" data-focus="hole-count-${cid}-${n}" aria-pressed="${c.pars.length===n}"`)).join('')}<label><span class="sr-only">${t('Other hole count')}</span><select data-field="holes-choice" ${data} aria-label="${t('Other hole count')}"><option value="" ${[9,18,27].includes(c.pars.length)?'selected':''}>${t('Other')}</option>${Array.from({length:36},(_,i)=>i+1).filter(n=>![9,18,27].includes(n)).map(n=>`<option value="${n}" ${n===c.pars.length?'selected':''}>${n}</option>`).join('')}</select></label></div>
 <div class="par-blocks">${Array.from({length:Math.ceil(c.pars.length/9)},(_,block)=>{const first=block*9,pars=c.pars.slice(first,first+9);return `<div><div class="pars">${pars.map((par,j)=>{const h=first+j;return `<div class="par-cell"><span class="hole-label" style="background:${holes[h%holes.length]}">${h+1}</span>${button('+','par-step',`${data} data-hole="${h}" data-delta="1" data-focus="par-${cid}-${h}-plus" aria-label="${t('Increase par for hole','Höj par för hål')} ${h+1}" ${par>=9?'disabled':''}`)}<span class="fig par-value">${par}</span>${button('−','par-step',`${data} data-hole="${h}" data-delta="-1" data-focus="par-${cid}-${h}-minus" aria-label="${t('Decrease par for hole','Sänk par för hål')} ${h+1}" ${par<=1?'disabled':''}`)}</div>`;}).join('')}</div><div class="row spread block-subtotal"><span>${t('Holes')} ${first+1}–${first+pars.length}</span><span>Par <b class="fig">${M.sum(pars)}</b></span></div></div>`;}).join('')}</div>
 ${M.courseDraftProblem(book)?`<p class="danger" role="alert">${esc(t(M.courseDraftProblem(book)))}</p>`:''}<p class="quiet" id="name-hint" ${c.name.trim()?'hidden':''}>${t('Enter a course name to add it.','Ange ett namn för att lägga till banan.')}</p>${primary(!c.parsVerified?t('Use these pars'):isDraft&&!book.courses.some(saved=>saved.id===c.id)?t('Add course'):t('Done'),'done-course',`${data} ${!c.name.trim()||M.courseDraftProblem(book)?'disabled':''}`)}</div>`;
}
function courseEditView(){const draft=ui.editorDraft||ui.editorId==='draft',c=draft?book.draft:book.courses.find(c=>c.id===ui.editorId);if(!c)return pageHeader(t('Course layout'),'back-editor');const existing=book.courses.some(saved=>saved.id===c.id),canDelete=existing&&book.active?.course.id!==c.id;return `${pageHeader(existing?t('Course layout'):t('Add course'),'back-editor',canDelete?menu(t('Course settings'),button(t('Delete course'),'delete-course',`class="link danger" data-course="${esc(c.id)}"`)):'')}<section class="course-editor">${courseEditor(c,draft)}</section>`;}
function layoutChoice(c,isDraft=false){const options=M.layouts(c);return options.length>1?`<details class="layout-menu context-menu"><summary aria-label="${t('Layout for','Slinga på')} ${esc(c.name)}">${esc(displayLayout(c))} · ${c.pars.length} ${t("holes","hål")} · ${c.parsVerified?`par ${M.sum(c.pars)}`:t('pars unverified')} <span aria-hidden="true">⌄</span></summary><div class="menu-items">${options.map(l=>button(`<span>${esc(displayLayout(c,l))}<small>${l.pars.length} ${t("holes","hål")} · par ${M.sum(l.pars)}</small></span>${l.id===c.layoutId?'✓':''}`,'choose-layout',`data-course="${isDraft?'draft':esc(c.id)}" data-draft="${isDraft}" data-layout="${esc(l.id)}" aria-pressed="${l.id===c.layoutId}"`)).join('')}</div></details>`:`<div class="meta">${esc(displayLayout(c))} · ${c.pars.length} ${t("holes","hål")} · ${c.parsVerified?`par ${M.sum(c.pars)}`:t('pars unverified')}</div>`;}
function personalCourse(c,b=book){return nearby(c,fix)||c.starred||!c.bundled||b.active?.course.id===c.id||b.rounds.some(r=>r.course.id===c.id);}
function reorderAttrs(group,id,label){return `data-reorder="${group}" data-reorder-id="${esc(id)}" tabindex="0" aria-keyshortcuts="Alt+ArrowUp Alt+ArrowDown" aria-description="${t('Hold and drag to reorder','Håll och dra för att flytta')} ${esc(label)}. ${t('Or press Alt and an arrow key.', 'Eller tryck på Alt och en piltangent.')}"`;}
function courseRow(c){const active=book.active?.course.id===c.id,r=book.active,shown=active?r.course:c;
 return `<article class="course ${active?'active':''}" ${!active&&!ui.query?reorderAttrs(personalCourse(c)?'courses-personal':'courses-explore',c.id,c.name):''} ${active?`style="--hole:${holes[r.hole%holes.length]}"`:''}><div class="course-content"><div class="course-line"><div class="grow">${active?`<div class="eyebrow">${t('In play')}</div>`:''}<h2>${esc(shown.name)}</h2>${!active&&(c.area||nearby(c,fix))?`<div class="meta quiet">${[esc(c.area),nearby(c,fix)?t('Nearby'):''].filter(Boolean).join(' · ')}</div>`:''}</div>${active&&r.resumed&&!book.courses.some(saved=>saved.id===c.id)?'':button(glyph(c.starred?'star-filled':'star'),'star',`class="star" aria-label="${t(`${c.starred?'Unstar':'Star'} ${esc(c.name)}`,`${c.starred?'Ta bort':'Lägg till'} ${esc(c.name)} ${c.starred?'från':'i'} favoriter`)}" aria-pressed="${c.starred}" data-course="${esc(c.id)}"`)}${active&&r.resumed&&!book.courses.some(saved=>saved.id===c.id)?'':tool('more',`${t('Edit','Redigera')} ${c.name}`,'edit-course',`data-course="${esc(c.id)}"`)}</div>${active?`<div class="meta">${esc(displayLayout(shown))} · ${shown.pars.length} ${t("holes","hål")} · par ${M.sum(shown.pars)}</div><div class="row spread active-hole"><span>${t('Hole')} <b class="fig">${r.hole+1}</b>　Par <b class="fig">${shown.pars[r.hole]}</b></span>${button(t('End round'),'end-overview','class="link"')}</div>`:layoutChoice(c)+`<div class="course-bottom">${c.parsVerified?`<div class="par-profile" aria-hidden="true">${c.pars.map(p=>`<i style="height:${5+(p-2)*3}px"></i>`).join('')}</div>`:`<span class="grow"></span>`}${primary(!c.parsVerified?t('Check pars'):book.active?t('Start new'):t('Start'),!c.parsVerified?'edit-course':'start',`data-course="${esc(c.id)}"`)}</div>`}</div>${active?primary(t('Continue'),'continue',`class="primary continue-course" aria-label="${t('Continue round')}"`):''}</article>`;
}
function coursesView(){const known=book.active?.resumed&&!book.courses.some(c=>c.id===book.active.course.id)?[book.active.course,...book.courses]:book.courses,filtered=known.filter(c=>`${c.name} ${c.area} ${M.layouts(c).map(l=>l.name+' '+displayLayout(c,l)).join(' ')}`.toLowerCase().includes(ui.query.toLowerCase())),personal=c=>personalCourse(c),mine=filtered.filter(personal).sort((a,b)=>(book.active?.course.id===b.id?1:0)-(book.active?.course.id===a.id?1:0)),explore=filtered.filter(c=>!personal(c));return `${overviewHeader(t('Courses'),locating?`<span role="status">${t('Locating…')}</span>`:tool('pin',t('Find nearby courses'),'locate'))}${locationMessage?`<p role="status">${esc(locationMessage)}</p>`:''}${book.courses.length>8||ui.query?`<input class="search" type="search" placeholder="${t('Find course')}" aria-label="${t('Find course')}" value="${esc(ui.query)}" data-field="query" data-focus="course-search">`:''}<div class="course-grid">${mine.map(c=>courseRow(c)).join('')}<div class="add-course-row">${button(`<span class="add-disc" aria-hidden="true">+</span>${M.drafts(book).some(d=>!book.courses.some(c=>c.id===d.course.id))?t('Continue course setup'):t('Add course')}`,'new-course','class="add-row"')}</div>${explore.length?`<h2 class="section-title">${t('Explore courses')}</h2>`:''}${explore.map(c=>courseRow(c)).join('')}</div>${!filtered.length&&ui.query?`<p>${t('No courses match “','Inga banor matchar ”')}${esc(ui.query)}”</p>`:''}`;}

function historyRows(rounds,player=null){
  const key=c=>JSON.stringify([c.name,displayLayout(c)]),pars=new Map();
  for(const {course:c} of rounds){
    if(!pars.has(key(c)))pars.set(key(c),new Set());
    pars.get(key(c)).add(M.sum(c.pars));
  }
  return rounds.map(r=>{
    const day=new Date(r.started),c=r.course;
    const people=player?[player]:[...r.players].sort((a,b)=>M.recordedTotal(r,a)-M.recordedTotal(r,b));
    return `<div class="history-row">
      <div class="history-date"><span>${day.toLocaleDateString(locale(),{month:'short'})}</span><b class="fig">${day.getDate()}</b></div>
      <button class="history-open" data-action="open-card" data-round="${esc(r.id)}">
        <strong>${esc(c.name)}</strong>
        <small class="quiet">${esc(displayLayout(c))}${pars.get(key(c)).size>1?' · par '+M.sum(c.pars):''} · ${day.getFullYear()}</small>
        ${r.finished==null?`<small>${r.recorded.length}/${c.pars.length} ${t('holes','hål')}</small>`:''}
        <div class="history-scores">${people.map(p=>{
          const count=M.scoredHoles(r,p).length;
          return `<span>${player?'':esc(playerName(p))}<b class="fig">${M.relative(M.delta(r,p))}</b>
            ${r.finished==null&&count!==r.recorded.length?`<small>(${count} ${t('holes','hål')})</small>`:''}
            ${player?`<small>${M.recordedTotal(r,p)} ${t('total','totalt')}</small>`:''}</span>`;
        }).join('')}</div>
      </button></div>`;
  }).join('');
}
function playersView(){const roster=book.players.filter(p=>!p.removed),query=ui.playerQuery||'';return `${overviewHeader(t('Players'))}${roster.length>5?`<input class="search" type="search" placeholder="${t('Find player')}" aria-label="${t('Find player')}" data-field="player-query" data-focus="player-search" value="${esc(query)}">`:''}${!roster.length?`<div class="empty"><span class="disc"></span><h2>${t('Who’s playing?')}</h2><p>${t('Add the people you play with. Tick one as you, and rounds start with you.')}</p></div>`:''}<div class="player-list">${roster.filter(p=>p.name.toLowerCase().includes(query.toLowerCase())).map((p,i)=>{const rounds=book.rounds.filter(r=>r.finished&&r.players.includes(p.id));return button(`${avatar(p.id)}<span class="grow"><strong>${esc(p.name?playerName(p.id):t('New player'))}${book.me===p.id?`<small> ${t('Me')}</small>`:''}</strong><small>${rounds.length?`${rounds.length} ${t("rounds",rounds.length===1?"runda":"rundor")} · ${rounds.reduce((n,r)=>n+r.course.pars.filter((par,h)=>M.score(r,p.id,h)===par-1).length,0)} birdies`:t('No finished rounds')}</small></span>${rounds.length?`<span class="best fig">${M.relative(Math.min(...rounds.map(r=>M.delta(r,p.id))))}<small>${t('Best')}</small></span>`:''}`,'open-player',`class="player-row" data-player="${esc(p.id)}" ${!query?reorderAttrs('players',p.id,p.name):''}`);}).join('')}${button(`<span class="add-disc" aria-hidden="true">+</span>${t('Add player')}`,'create-player','class="add-row"')}</div>`;}
function profileView(){const p=book.players.find(p=>p.id===ui.playerId);if(!p)return playersView();const rounds=book.rounds.filter(r=>r.finished&&r.players.includes(p.id)),played=book.rounds.filter(r=>r.players.includes(p.id)),ds=rounds.flatMap(r=>r.course.pars.map((par,h)=>M.score(r,p.id,h)-par));return `${pageHeader(t('Players'),'back-profile',menu(t('Player settings'),`${button(t('Delete player'),'delete-player',`class="link danger" data-player="${esc(p.id)}"`)}`))}<section class="profile"><div class="profile-name">${avatar(p.id)}<input class="player-name grow" value="${esc(p.name)}" placeholder="${t('Player name')}" aria-label="${t('Player name')}" data-field="player-name" data-player="${esc(p.id)}" data-focus="player-${esc(p.id)}" maxlength="200">${button(t('Me'),'me',`class="me" aria-pressed="${book.me===p.id}" data-player="${esc(p.id)}"`)}</div><div class="profile-stats"><div class="stats"><span><strong>${rounds.length}</strong>${t('Finished')}</span><span><strong>${rounds.length?(M.sum(rounds.map(r=>M.total(r,p.id)))/rounds.length).toLocaleString(locale(),{minimumFractionDigits:1,maximumFractionDigits:1}):'—'}</strong>${t('Avg. strokes')}</span><span><strong>${rounds.length?M.relative(Math.min(...rounds.map(r=>M.delta(r,p.id)))):'—'}</strong>${t('Best to par')}</span></div><div class="result-counts">${[[ds.filter(d=>d<=-2).length,'Eagles+','#a9ddcb'],[ds.filter(d=>d===-1).length,'Birdies','#cde8c2'],[ds.filter(d=>d===0).length,t('Pars'),'#e8e7e2'],[ds.filter(d=>d>0).length,'Bogeys+','#f5cdc8']].map(([n,label,color])=>`<span style="background:${color}"><b class="fig">${n}</b>${label}</span>`).join('')}</div></div>${played.length?historyRows(played.slice().reverse(),p.id):`<p class="quiet">${t('Finished rounds will appear here.')}</p>`}</section>`;}

function comparison(pair){
  const series=M.comparePlayers(book,ui.historyCourses,pair);
  if(!series.length)return `<div class="empty"><h2>${t('No finished rounds together','Inga färdigspelade rundor tillsammans')}</h2>
    <p>${t('Try another course or turn off Compare to see partial rounds.','Prova en annan bana eller stäng av Jämför för att visa avbrutna rundor.')}</p></div>`;
  return `<div class="comparisons">${series.map(({course:c,matches,wins,ties})=>{
    const versions=series.filter(s=>s.course.id===c.id&&s.course.layoutId===c.layoutId);
    return `<section class="comparison"><div class="match-summary">
      <h2>${esc(c.name)} · ${esc(displayLayout(c))}</h2>
      <div class="quiet">${c.pars.length} ${t('holes','hål')} · par ${M.sum(c.pars)}</div>
      ${versions.length>1?`<small class="quiet">${c.pars.join(' · ')}</small>`:''}
      ${pair.map((id,i)=>`<div class="match-wins"><i style="background:${tint(id)}"></i><strong>${esc(playerName(id))}</strong>
        <span>${wins[i]} ${wins[i]===1?t('win','seger'):t('wins','segrar')}</span></div>`).join('')}
      ${ties?`<div>${ties} ${ties===1?t('tie','oavgjord'):t('ties','oavgjorda')}</div>`:''}
    </div>${matches.map(({round,scores,margin,swing})=>{
      const winner=esc(playerName(pair[margin>0?0:1])),improved=esc(playerName(pair[swing>0?0:1]));
      return button(`<span class="row spread">${date(round.started)}<b class="fig">${scores.join(' – ')}</b></span>
        <strong>${!margin?t('Tie','Oavgjort'):`${winner} ${t('won by','vann med')} ${Math.abs(margin)}`}</strong>
        ${swing?`<small class="quiet">${t('Swing since last round','Förändring sedan förra rundan')} · ${Math.abs(swing)} ${t('to','till')} ${improved}</small>`:''}`,
        'open-card',`class="match" data-round="${esc(round.id)}"`);
    }).join('')}</section>`;
  }).join('')}</div>`;
}
function historyView(){
  const n=ui.historyPlayers.length;
  if(n<2)ui.together=false;
  if(n!==2)ui.comparing=false;
  const rounds=M.historyMatching(book,ui.historyCourses,ui.historyPlayers,ui.together);
  const modes=n>1?`<div class="history-modes">
    ${button(t('Together','Tillsammans'),'together',`aria-pressed="${!!ui.together&&!ui.comparing}" data-focus="together"`)}
    ${n===2?button(t('Compare','Jämför'),'compare',`aria-pressed="${!!ui.comparing}" data-focus="compare"`):''}</div>`:'';
  const content=ui.comparing?comparison(ui.historyPlayers):rounds.length?historyRows(rounds):
    `<div class="empty"><h2>${book.rounds.length?t('No matching rounds'):t('No rounds yet')}</h2>
    <p>${book.rounds.length?t('Try another course, layout or player.'):t('Finished and ended rounds land here, newest first.')}</p></div>`;
  return `${overviewHeader(t('History'),button(t('Import UDisc CSV'),'udisc','class="link"'))}
    ${book.rounds.length||n||ui.historyCourses.length?`<div class="history-filter">${historyFilter('courses')}${historyFilter('players')}</div>`:''}
    ${modes}${content}`;
}
function historyFilter(type){
  const title=type==='courses'?t('Courses'):t('Players'),key=type==='courses'?'historyCourses':'historyPlayers',selected=ui[key],choices=M.historyChoices(book,type),query=ui[`${key}Search`]||'',matching=choices.filter(c=>(c.searchable||`${c.name} ${c.detail}`).toLowerCase().includes(query.trim().toLowerCase()));
  return `<details class="history-choice context-menu" data-key="filter-${type}"><summary class="${selected.length?'has-selection':''}" aria-label="${t('Filter','Filtrera')} ${title}: ${esc(choices.filter(c=>selected.includes(c.id)).map(c=>c.name).join(', ')||t('All'))}"><span>${title}${type==='players'&&selected.length>1?`<small>${ui.together||ui.comparing?t('All','Alla'):t('Any of','Någon av')} ${selected.length}</small>`:selected.length?` (${selected.length})`:''}</span><span aria-hidden="true">⌄</span></summary><div class="menu-items"><input class="filter-search" type="search" placeholder="${t('Search','Sök')} ${title.toLowerCase()}" aria-label="${t('Search','Sök')} ${title.toLowerCase()}" value="${esc(query)}" data-field="history-search" data-type="${type}" data-focus="filter-search-${type}"><div class="filter-choices">${matching.map(c=>`<label class="filter-choice"><input type="checkbox" ${selected.includes(c.id)?'checked':''} data-field="history-choice" data-type="${type}" value="${esc(c.id)}" data-focus="filter-${type}-${esc(c.id)}"><span>${esc(c.name)}${c.detail?`<small>${esc(c.detail)}</small>`:''}</span></label>`).join('')||`<p class="quiet">${t('No matches')}</p>`}</div><div class="filter-footer">${selected.length?button(`${t('Clear','Rensa')} ${title.toLowerCase()}`,'clear-history-filter',`class="link" data-type="${type}"`):`<span></span>`}${button(t('Done'),'close-history-filter',`class="link" data-type="${type}"`)}</div></div></details>`;
}

function rosterOpen(r){return !r.resumed&&!r.recorded.length&&Object.values(r.scores).every(row=>row.every(v=>v==null));}
function playerChoice(r,p,index){if(p&&ui.renamePlayer===p)return `<input class="rename-player" value="${esc(book.players.find(x=>x.id===p)?.name)}" aria-label="${t('Player name')}" data-field="player-name" data-player="${esc(p)}" data-focus="player-${esc(p)}" maxlength="200">${button(t('Done'),'done-rename','class="link"')}`;
 const roster=book.players.filter(x=>!x.removed&&(p||!r.players.includes(x.id)));return `<details class="player-choice context-menu"><summary aria-label="${p?`${t('Change','Byt')} ${esc(playerName(p))}`:t('Add player')}">${p?esc(playerName(p)):`<span class="add-disc" aria-hidden="true">+</span>${t('Add player')}`} <span aria-hidden="true">⌄</span></summary><div class="menu-items">${roster.map(x=>button(`${esc(playerName(x.id))}${x.id===p?'　✎':r.players.includes(x.id)?`<small>${t('Swap')}</small>`:''}`,x.id===p?'rename-player':'choose-player',`data-player="${esc(x.id)}" data-index="${index}"`)).join('')}<hr>${button(`+ ${t('New player')}`,'new-round-player',`data-index="${index}"`)}${p&&!(r.resumed&&r.players.length===1)?button(t('Delete'),'roster-remove',`class="danger" data-player="${esc(p)}"`):''}</div></details>`;}
function groupEditor(r){
  if(ui.entry?.rid===r.id&&(rosterOpen(r)||r.joinHole!=null)){
    const {replace,name}=ui.entry;
    return `<form class="group-editor" data-form="round-player">
      ${replace?`<strong>${t('Replace','Ersätt')} ${esc(playerName(replace))}</strong>`:''}
      <div class="row"><input name="name" class="grow" type="text" maxlength="200" autocapitalize="words"
        placeholder="${t('Player name')}" aria-label="${t('Player name')}" value="${esc(name)}" data-field="round-player" data-focus="round-player">
        ${tool('close',t('Cancel'),'cancel-entry')}</div>
      <div class="entry-actions row spread" ${!name.trim()?'hidden':''}>
        <button class="link" type="submit" value="more">${t('Add another','Lägg till en till')}</button>
        <button class="link" type="submit" value="done">${t('Done')}</button>
      </div>
    </form>`;
  }
  if(!rosterOpen(r)&&!r.joinHole&&r.joinHole!==0)return '';return `<div class="group-editor"><div class="row spread">${playerChoice(r,null,r.players.length)}${r.joinHole!=null?button(t('Done'),'done-roster','class="link"'):r.players.length?button(t('Clear players'),'clear-roster','class="link"'):''}</div>${!r.players.length?`<p class="quiet">${t('Choose who’s playing.')}</p>`:''}${r.joinHole!=null?`<p class="quiet">${t('Swap a name to fix it; the scores stay with the spot. New players start on par for the holes already played.')}</p>`:''}</div>`;}


function cardEditor(r,p,h,scope){
  const par=r.course.pars[h],entered=r.scores[p]?.[h],old=r.parChanges[h];
  const attrs=`class="link" data-player="${esc(p)}" data-hole="${h}" data-round="${esc(r.id)}"`;
  return `<div class="score-editor">
    <div class="row spread"><div><strong>${esc(playerName(p))}</strong>
      <div class="quiet">${t('Hole')} ${h+1} · par ${old!=null?old+' → ':''}${par}</div>
    </div>${tool('close',t('Close score adjustment'),'close-score')}</div>
    ${stepper(r,p,h,scope,'card-editor')}
    <div class="row spread score-actions">
      <div>${entered==null?button(t('Record par'),'record-par',attrs):t(resultLabels[M.result(entered,par)])}</div>
      <div>${scope==='saved'&&entered!=null&&r.finished==null?button(t('Clear score','Rensa resultat'),'clear-score',attrs):''}</div>
    </div>
  </div>`;
}
function scorecard(r,scope='saved'){
 const live=scope==='live',blocks=Array.from({length:Math.ceil(r.course.pars.length/9)},(_,b)=>Array.from({length:Math.min(9,r.course.pars.length-b*9)},(_,i)=>b*9+i));
 const totals=r.players.map(p=>`<div style="background:${tint(p)}">${nameLabel(p)}
    <div><b class="fig">${M.relative(M.delta(r,p))}</b> <small class="fig">${M.recordedTotal(r,p)}</small></div></div>`).join('');
 const grids=blocks.map(block=>{
    const blank='<span></span>'.repeat(9-block.length);
    const heading=block.map(h=>live?button(String(h+1),'jump',`data-hole="${h}" aria-label="${t('Open hole','Öppna hål')} ${h+1}" ${h===r.hole?'aria-current="true"':''}`):`<span>${h+1}</span>`).join('');
    const pars=block.map(h=>{
      const old=r.parChanges[h],par=r.course.pars[h];
      return old!=null?`<span class="par-changed" aria-label="${t('Hole')} ${h+1}, par ${old} → ${par}">${par}*</span>`:`<span>${par}</span>`;
    }).join('');
    const rows=r.players.map(p=>{
      const edit=ui.editScore,open=edit?.round===r.id&&edit.player===p&&block.includes(edit.hole);
      const scores=block.map(h=>{
        const s=r.scores[p]?.[h],par=r.course.pars[h],selected=open&&edit.hole===h;
        const description=s==null?t('unplayed','inte spelat'):`${s}, ${t(resultLabels[M.result(s,par)])}`;
        return button(s==null?'<span class="unplayed">·</span>':mark(s,par),'edit-score',
          `class="${selected?'selected':''} ${r.parChanges[h]!=null&&s!=null?'par-changed-score':''}" aria-expanded="${!!selected}"
          data-round="${esc(r.id)}" data-player="${esc(p)}" data-hole="${h}" data-focus="cell-${esc(r.id)}-${esc(p)}-${h}"
          aria-label="${esc(playerName(p))}, ${t('hole','hål')} ${h+1}, ${description}. ${t('Edit score','Ändra resultat')}"`);
      }).join('');
      return `<div class="score-grid grid-scores" style="background:${tint(p)}">${nameLabel(p,true)}${scores}${blank}
        <b class="fig">${M.sum(block.map(h=>r.scores[p]?.[h]??0))}</b></div>${open?cardEditor(r,p,edit.hole,scope):''}`;
    }).join('');
    return `<div class="score-block"><div class="score-grid grid-head"><span>${t('Hole')}</span>${heading}${blank}<span>Tot</span></div>
      <div class="score-grid grid-par"><span>Par</span>${pars}${blank}<span>${M.sum(block.map(h=>r.course.pars[h]))}</span></div>${rows}</div>`;
 }).join('');
 const legend=Object.entries(resultLabels).map(([result,label])=>`<span><i class="scoremark ${result}"></i>${t(label)}</span>`).join('');
 return `<section class="scorecard-section"><div class="card-player-totals" style="--players:${Math.max(1,Math.min(4,r.players.length))}">${totals}</div>
    <div class="score-blocks">${grids}</div><div class="legend">${legend}</div>
    ${Object.keys(r.parChanges).length?`<p class="quiet">${t('* Par changed during this round. Entered scores stay relative to par.', '* Par ändrades under rundan. Resultaten i förhållande till par är oförändrade.')}</p>`:''}
    <p class="quiet">${live?t('Only recorded scores count here. Tap a hole number to play it, a score to adjust it.', 'Här räknas bara registrerade resultat. Tryck på ett hålnummer för att spela hålet eller på ett resultat för att justera det.'):t('Tap a score to adjust it.','Tryck på ett resultat för att justera det.')}</p></section>`;
}


const resultLabels={ace:'Ace',eagle:'Eagle',birdie:'Birdie',par:'Par',bogey:'Bogey',double:'Double',triple:'Triple+'};
function holeStrip(r){
  return `<div class="hole-ruler" role="group" aria-label="${t('Holes')}">${r.course.pars.map((par,h)=>{
    const current=h===r.hole,played=r.recorded.includes(h),gap=!current&&M.incomplete(r,h);
    const label=`${t('Hole')} ${h+1}, par ${par}${current?t(', current',', aktuellt'):played?t(', recorded',', registrerat'):gap?t(', incomplete',', ofullständigt'):''}`;
    const number=`<span class="hole-digit" style="--stretch:${1+Math.min(2,Math.max(0,par-3))*.4}">${h+1}</span>`;
    return button((current?'<span class="disc" aria-hidden="true"></span>':'')+number,'jump',
      `data-hole="${h}" data-focus="jump-${h}" class="${current?'current':''} ${played?'played':''} ${gap?'gap':''}" ${current?'aria-current="true"':''} aria-label="${label}"`);
  }).join('')}</div>`;
}
function scoreHistory(r,p){
  const entered=M.scoredHoles(r,p);
  if(!entered.length)return '';
  return `<div class="score-history" style="--results:${Math.min(entered.length,18)}">${entered.map(h=>{
    const s=M.score(r,p,h),result=M.result(s,r.course.pars[h]);
    const description=`${esc(playerName(p))}: ${t('hole','hål')} ${h+1}, ${s} ${t('strokes','kast')}, ${t(resultLabels[result])}`;
    return button(`<i class="${result}"></i>`,'jump',`aria-label="${description}" data-help="${description}" data-hole="${h}" data-focus="dot-${esc(p)}-${h}" ${r.hole===h?'aria-current="true"':''}`);
  }).join('')}</div>`;
}
function revealHole(root=main){
  const ruler=root.querySelector('.hole-ruler'),current=ruler?.querySelector('.current');
  if(!current)return;
  const box=ruler.getBoundingClientRect(),cell=current.getBoundingClientRect();
  if(cell.left<box.left)ruler.scrollLeft+=cell.left-box.left;
  else if(cell.right>box.right)ruler.scrollLeft+=cell.right-box.right;
}
window.addEventListener('resize',()=>{
  revealHole();fitNames();
  main.querySelector('.score-editor')?.scrollIntoView({block:'nearest'});
});
document.fonts.addEventListener('loadingdone',fitNames);
function liveStrokes(r,p){
  const total=M.total(r,p);
  if(!M.estimatesPar(r,p))return `<small>${total}</small>`;
  const count=M.recordedTotal(r,p),par=r.course.pars[r.hole];
  const detail=t(`${count} recorded + ${par} par`,`${count} ${count===1?'registrerat':'registrerade'} kast + ${par} för par`);
  return button(total,'reveal',`class="stroke-total" data-help="${detail}" aria-label="${esc(playerName(p))}, ${total}, ${detail}"`);
}
function roundView(r=book.active){if(!r)return `<p>${t('No round in progress.')} <a href="#courses">${t('Choose a course')}</a></p>`;const last=r.hole===r.course.pars.length-1,complete=new Set([...r.recorded,r.hole]).size===r.course.pars.length,editable=rosterOpen(r)||r.joinHole!=null;
 const settings=menu(t('Round settings'),`${keepAwakeAction()}<hr>${button(t('Courses'),'courses','class="link"')}
   ${r.resumed?`<p class="quiet">${t('Saved layout','Sparad slinga')}</p>`:button(t('Edit course'),'edit-course',`data-course="${esc(r.course.id)}" data-from="round"`)}
   ${!editable?button(t('Add & edit players'),'edit-roster'):''}<hr>
   ${button(r.players.length?t('End & keep scores'):t('Close empty round'),'end','class="link"')}`);
 return `<section class="live-round ${r.players.length<=2?'small-group':''} ${r.players.length<=4?'stacked-group':'large-group'} ${r.players.length===4?'four-players':''}">
    <div class="round-head" style="--hole:${holes[r.hole%holes.length]}">
      <div class="round-heading row"><div class="grow"><strong class="round-course">${esc(r.course.name)}</strong>
        <div class="round-layout">${esc(displayLayout(r.course))}</div></div>${settings}</div>
      <div class="round-readings">
        <div class="hole-identity"><span class="eyebrow">${t('Hole')}</span><div class="hole-number">${r.hole+1}</div></div>
        <div class="round-par"><span class="eyebrow">Par</span><b class="fig">${r.course.pars[r.hole]}</b></div>
        ${button(`${glyph('grid')}<span>${t('Scorecard')}</span>`,'live-card',`class="scorecard-pill" aria-label="${t('Scorecard')}" data-help="${t('Scorecard')}"`)}
      </div>${holeStrip(r)}
    </div>
    ${r.players.length>=7?`<div class="live-totals">${r.players.map(p=>`<span>${nameLabel(p)}<b class="fig">${M.relative(M.delta(r,p))}</b></span>`).join('')}</div>`:''}
    <div class="round-players"><div class="scoring-list">${r.players.map((p,i)=>`<article class="score-player" ${reorderAttrs('round',p,playerName(p))}>
      <div class="who">${editable?playerChoice(r,p,i):nameLabel(p)}${scoreHistory(r,p)}
        <span class="running"><b>${M.relative(M.delta(r,p))}</b> ${liveStrokes(r,p)}</span></div>
      ${stepper(r,p,r.hole)}</article>`).join('')}</div>${groupEditor(r)}</div>
    <div class="round-bottom">${r.hole>0?tool('back',t('Previous hole'),'previous'):''}
      ${primary((last&&complete?t('Finish round'):last?t('Next unplayed hole'):t('Next hole'))+(!last?`<span class="next-number fig" aria-hidden="true">${r.hole+2}</span>`:''),last&&complete?'finish':'next',`${!r.players.length?'disabled':''}`)}
    </div></section>`;
}


function savedCardView(){
  const live=ui.view==='live-card',r=live?book.active:book.rounds.find(r=>r.id===ui.cardId);
  if(!r)return `<p>${t('This round is no longer available.')} <a href="#history">${t('Open History')}</a></p>`;
  const actions=live?'':menu(t('Round settings'),button(t('Delete round'),'delete-round',`class="link danger" data-round="${esc(r.id)}"`));
  const progress=r.finished==null||ui.editScore?.partial?` · ${r.recorded.length} ${t('of','av')} ${r.course.pars.length} ${t('holes','hål')}`:'';
  let resume='';
  if(!live&&!ui.editScore&&r.finished==null&&r.players.length&&M.frontier(r)>=0){
    const h=M.frontier(r)+1;
    resume=book.active?`<p class="quiet">${t('Partial round. End','Avbruten runda. Avsluta')} ${esc(book.active.course.name)} ${t('before continuing here.','innan du fortsätter här.')} ${button(t('Courses'),'courses','class="link"')}</p>`:
      button(t(`Continue at hole ${h}`,`Fortsätt på hål ${h}`),'resume',`class="link resume" data-round="${esc(r.id)}"`);
  }
  return `${pageHeader(r.course.name,live?'continue':'back-history',actions)}<p class="card-subtitle">${esc(displayLayout(r.course))} · ${esc(date(r.started))}${progress}</p>${resume}${scorecard(r,live?'live':'saved')}`;
}


function languageSetting(){
  const sv=ui.language==='sv';
  return `<details class="language" data-key="language"><summary>${t('App language')}<span>${sv?'Svenska':'English'}</span></summary>
    <div role="radiogroup" aria-label="${t('App language')}">${['en','sv'].map(code=>`<label lang="${code}"><input type="radio" name="language" data-field="language" data-focus="language-${code}" value="${code}" ${(code==='sv')===sv?'checked':''}>${code==='sv'?'Svenska':'English'}</label>`).join('')}</div>
  </details>`;
}
function scorebookView(){const importing=ui.view==='udisc';return `${pageHeader(importing?t('Import UDisc CSV'):t('Settings'),'back-settings')}<div class="scorebook">${!importing?`${fullAction()}<section class="transfer"><h2>${t('Scorebook')}</h2><p>${t('Export rounds, layouts, players, active and partial scores, course drafts and their photos.')}</p><div class="stack">${button(t('Export scorebook'),'export','class="link"')}<label class="file-label">${t('Restore scorebook…')}<input type="file" accept=".json,application/json" data-file="archive" aria-label="${t('Restore scorebook')}"></label></div><details><summary>${t('Storage & transfer')}</summary><p class="quiet">${t('Scores stay in this browser. Transfers to Android are manual. Export a backup before clearing browser data. Archives are unencrypted. Up to 24 MB.')}</p><p class="quiet" id="offline-state">${esc(t(offline))}</p></details></section>`:`<section class="transfer"><p>${t('Choose UDisc’s round / scorecard CSV export. Review courses, players and rounds before merging.')}</p><label class="file-label">${t('Choose UDisc CSV…')}<input type="file" accept=".csv,text/csv,text/plain" data-file="udisc" aria-label="${t('Choose UDisc CSV')}"></label><details><summary>${t('CSV format & limits')}</summary><p class="quiet">${t('UTF-8, comma or semicolon separated, with PlayerName, CourseName, LayoutName, Date, Total and consecutive Hole1–HoleN columns. Include the Par row for new layouts. Blank, zero and dash scores remain unplayed. Up to 8 MB / 50,000 rows.')}</p></details></section>`}${importFailure?`<p class="danger" role="alert">${esc(t(importFailure))}</p>`:''}${review?reviewView():''}${!importing&&!book.draft&&(book.images.length||book.note)?`<section class="transfer"><h2>${t('Course draft photos')}</h2><div class="photo-drafts">${book.images.map(n=>`<a href="data:image/jpeg;base64,${snapshot.photos[n]}" download="${esc(n)}"><img src="data:image/jpeg;base64,${snapshot.photos[n]}" alt="${t('Draft course photo')}"></a>`).join('')}</div><p>${esc(book.note)}</p>${button(t('Remove photos and note','Ta bort bilder och anteckning'),'clear-photos','class="link danger"')}</section>`:''}${!importing?languageSetting():''}</div>`;}

function reviewRounds(b) {
  return b.rounds.slice().reverse().map(r=>`<p>${esc(r.course.name)} · ${esc(displayLayout(r.course))} · ${esc(date(r.started))} · ${r.finished?t('Finished','Färdigspelad'):t('Partial')}</p>`).join('')||`<p>${t('No saved rounds.')}</p>`;
}
function reviewView(){
  if(review.type==='archive')return `<section class="review" role="region" aria-label="${t('Review scorebook replacement')}"><h2>${t('Replace this scorebook?')}</h2><p>${t('In this browser')}: ${esc(summary(book))}</p><p>${t('From file')}: ${esc(summary(review.archive.book))}</p><p>${t('Players')}: ${esc(review.archive.book.players.map(p=>(p.name||t('Unnamed player'))+(p.removed?t(' (removed)',' (borttagen)'):'')).join(', ')||t('none'))}</p><p>${t('Courses')}: ${esc(review.archive.book.courses.map(c=>`${c.name} (${M.layouts(c).map(l=>displayLayout(c,l)).join(', ')})`).join(', ')||t('none'))}</p><details data-key="review-rounds"><summary>${t('Round details')}</summary><h3>${t('Replaced rounds','Rundor som ersätts')}</h3>${reviewRounds(book)}<h3>${t('Rounds from file','Rundor från filen')}</h3>${reviewRounds(review.archive.book)}</details><p>${t('Replaces all data here, including the active round and drafts. Undo is available until your next scorebook edit.')}</p><div class="row">${button(t('Replace scorebook'),'apply-import','class="primary"')}${button(t('Cancel'),'cancel-import')}</div></section>`;
  const p=review.plan;
  return `<section class="review" role="region" aria-label="${t('Review UDisc import')}"><h2>${t('UDisc import review')}</h2><p>${t(`${p.rounds.length} rounds to add · ${p.duplicates} already imported · ${p.newCourses} new courses · ${p.newPlayers} new players`,`Rundor att lägga till: ${p.rounds.length} · Redan importerade: ${p.duplicates} · Nya banor: ${p.newCourses} · Nya spelare: ${p.newPlayers}`)}</p>${p.rounds.map(r=>`<p>${esc(r.course.name)} · ${esc(displayLayout(r.course))} · ${esc(date(r.started))} · ${r.finished?t('Finished','Färdigspelad'):`${r.recorded.length}/${r.course.pars.length} ${t("holes recorded","hål registrerade")}`}</p>`).join('')}${p.problems.length?`<h3>${t('Could not import')}</h3><ul>${p.problems.map(p=>`<li>${esc(p)}</li>`).join('')}</ul>`:''}<div class="row">${p.rounds.length?button(`${t('Import','Importera')} ${p.rounds.length} ${t('rounds',p.rounds.length===1?'runda':'rundor')}`,'apply-import','class="primary"'):''}${button(t('Cancel'),'cancel-import')}</div></section>`;
}
function render(){
  if(!book)return;
  // A reload between committing Done and navigation must not expose another draft's photos.
  if(ui.view==='edit-course'&&(!book.draft||book.draft.id!==ui.editorId)){
    ui.view='courses';ui.editorDraft=false;history.replaceState(null,'','#courses');
  }
  labels=M.playerLabels(book.players);
  discardSwipe();showPending();hideToolHelp();
  const focused=document.activeElement,focusKey=focused?.dataset.focus,selection=focused?.selectionStart,selectionEnd=focused?.selectionEnd,selectionDirection=focused?.selectionDirection;
  const filterScroll=new Map();
  main.querySelectorAll('details[data-key]').forEach(d=>{
    ui.open[d.dataset.key]=d.open;
    const choices=d.querySelector('.filter-choices');
    if(choices)filterScroll.set(d.dataset.key,choices.scrollTop);
  });
  const scrolls=[...main.querySelectorAll('.card-scroll,.hole-ruler,.score-history')].map(e=>e.scrollLeft);
  document.body.classList.toggle('round-view',ui.view==='round');
  $('#navigation').hidden=!['courses','players','history'].includes(ui.view);
  main.innerHTML=ui.view==='edit-course'?courseEditView():ui.view==='profile'?profileView():ui.view==='udisc'?scorebookView():ui.view==='courses'?coursesView():ui.view==='players'?playersView():ui.view==='history'?historyView():ui.view==='round'?roundView():ui.view==='scorebook'?scorebookView():savedCardView();
  main.querySelectorAll('details[data-key]').forEach(d=>{
    if(ui.open[d.dataset.key]!==undefined)d.open=ui.open[d.dataset.key];
    const choices=d.querySelector('.filter-choices');
    if(choices)choices.scrollTop=filterScroll.get(d.dataset.key)||0;
  });
  fitNames();
  main.querySelectorAll('input[data-focus]').forEach(el=>{if(Object.hasOwn(ui.draftFields||{},el.dataset.focus))el.value=ui.draftFields[el.dataset.focus];});
  main.querySelectorAll('.card-scroll,.hole-ruler,.score-history').forEach((e,i)=>e.scrollLeft=scrolls[i]||0);
  revealHole();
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
const originalPars=new Map();
function beginCourseEdit(b,c){
  const fresh=!c&&!M.drafts(b).some(d=>!b.courses.some(saved=>saved.id===d.course.id));
  M.openDraft(b,fresh&&b.draft?M.newCourse():c);
  if(c&&b.draft.id===c.id){
    ui.inspectedLayout=JSON.stringify([b.active?.course.layoutId,b.active?.course.pars]);
    // Keep an incomplete field entered with the earlier saved-course editor.
    for(const [field,key] of [['name','course'],['layout','layout']]){const oldKey=`${key}-saved-${c.id}`;if(Object.hasOwn(ui.draftFields||{},oldKey)){b.draft[field]=ui.draftFields[oldKey];delete ui.draftFields[oldKey];}}
  }
  originalPars.clear();ui.parBuffers={};
  if(M.usesLayout(b,b.draft)){
    const r=b.active;
    originalPars.set(r.course.layoutId,r.course.pars.map((par,h)=>r.parChanges[h]??par));
  }
  ui.editorId=b.draft.id;ui.editorDraft=true;
  // Field buffers belong to this editing context, never a previously opened course.
  delete ui.draftFields?.['course-draft'];delete ui.draftFields?.['layout-draft'];
}
function confirmDelete(kind,name,trigger){
  const owner=trigger.closest('details'),returnFocus=owner?.querySelector('summary')||trigger;
  if(owner)owner.open=false;
  const dialog=document.createElement('dialog');dialog.className='delete-confirm';
  dialog.setAttribute(`aria-labelledby`,'delete-title');dialog.setAttribute('aria-describedby','delete-description');
  dialog.innerHTML=`<form method="dialog"><h2 id="delete-title">${t('Delete')} ${esc(name)}?</h2><p id="delete-description">${kind==='course'?t('Played rounds keep their scorecards and this layout.'):t('They leave the Players list. Rounds they played keep their scores.')}</p><div class="row"><button value="cancel" autofocus>${t('Cancel')}</button><button value="delete" class="danger">${t('Delete')}</button></div></form>`;
  document.body.append(dialog);dialog.showModal();
  dialog.addEventListener('click',event=>{const r=dialog.getBoundingClientRect();if(event.target===dialog&&(event.clientX<r.left||event.clientX>r.right||event.clientY<r.top||event.clientY>r.bottom))dialog.close('cancel');});
  return new Promise(resolve=>dialog.addEventListener('close',()=>{const accepted=dialog.returnValue==='delete';dialog.remove();if(returnFocus.isConnected)returnFocus.focus({preventScroll:true});resolve(accepted);},{once:true}));
}
function editorDestination(){
  if(ui.editorReturn!=='round'||!book.active)return ui.editorReturn||'courses';
  return ui.inspectedLayout===JSON.stringify([book.active.course.layoutId,book.active.course.pars])?'round':'live-card';
}
function editCourseNumber(c,key,value,hole){
  // Retain truncated pars while entering a multi-digit hole count (e.g. 9 → 18).
  const bufferKey=JSON.stringify([c.id,c.layoutId]);ui.parBuffers ||= {};
  const buffer=ui.parBuffers[bufferKey] ||= [...c.pars];
  c.pars.forEach((par,h)=>buffer[h]=par);
  if(key==='holes')c.pars=Array.from({length:value},(_,h)=>buffer[h]??3);
  else {c.pars[hole]=value;buffer[hole]=value;}
  const layout=c.layouts.find(l=>l.id===c.layoutId);
  if(layout)layout.pars=[...c.pars];
  saveUI();
}
function chooseEnding(r,next){
  const missing=r.players.filter(p=>r.scores[p]?.[r.hole]==null).length;
  if(!missing)return true;
  const dialog=document.createElement('dialog');
  dialog.className='delete-confirm end-round';dialog.setAttribute('aria-labelledby','end-title');
  dialog.innerHTML=`<form method="dialog">
    <h2 id="end-title">${t('End','Avsluta')} ${esc(r.course.name)}?</h2>
    <p>${t('Hole')} ${r.hole+1} · par ${r.course.pars[r.hole]}.
    ${t(`Missing scores for ${missing} of ${r.players.length} players.`,`Resultat saknas för ${missing} av ${r.players.length} spelare.`)}</p>
    ${next?`<p>${t('Then start','Startar sedan')} ${esc(next.name)}, ${esc(displayLayout(next))}.</p>`:''}
    <div class="stack">
      <button value="par">${t('Fill missing scores with par','Fyll i par där resultat saknas')}</button>
      <button value="blank">${t('Leave scores blank','Lämna resultaten tomma')}</button>
      <button value="cancel" autofocus>${t('Cancel')}</button>
    </div>
  </form>`;
  document.body.append(dialog);dialog.showModal();
  return new Promise(resolve=>dialog.addEventListener('close',()=>{
    dialog.remove();resolve(dialog.returnValue==='par'?true:dialog.returnValue==='blank'?false:null);
  },{once:true}));
}
async function endOrSwitch(next){
  await queue;
  const preview=M.clone(book);
  incorporatePending(preview);
  const fill=await chooseEnding(preview.active,next);
  if(fill==null)return;
  const name=preview.active.course.name;
  if(await change(b=>{
    if(b.active?.id!==preview.active.id)throw Error(t('This round is no longer available.'));
    if(next)M.startRound(b,next,fill);else M.endRound(b,fill);
  },{ending:true,undoLabel:t(`${name} ended`,`${name} avslutad`)})){
    ui.entry=null;navigate(next?'round':'courses');
  }
}
document.addEventListener('click',async event=>{
  const el=event.target.closest('[data-action]');if(!el)return;
  const {action,course:cid,player:p,hole,round:rid,direction}=el.dataset,h=+hole;
  try{
    if(action==='reveal'){showToolHelp(el);return;}
    if(action==='together'){ui.together=ui.comparing||!ui.together;ui.comparing=false;render();return;}
    if(action==='compare'){ui.comparing=!ui.comparing;render();return;}
    if(action==='clear-history-filter'){ui[el.dataset.type==='courses'?'historyCourses':'historyPlayers']=[];render();return;}
    if(action==='close-history-filter'){const menu=el.closest('details');menu.open=false;ui.open[`filter-${el.dataset.type}`]=false;menu.querySelector('summary').focus();saveUI();return;}
    if(action==='fullscreen'){await toggleFullscreen();return;}
    if(action==='keep-awake'){ui.keepAwake=!wakeSentinel;saveUI();await syncWakeLock(true);return;}
    if(action==='locate'){await findLocation();return;}
    if(action==='map'){
      const c=targetCourse(book,ui.editorId,ui.editorDraft);
      resetLocationRequest();render();
      openPicker(c.lat==null?fix:c,point=>setLocation(c.id,point));
      return;
    }
    if(action==='settings'){ui.settingsReturn=ui.view;navigate('scorebook');return;}
    if(action==='back-settings'){
      const from=ui.view;
      navigate(ui.settingsReturn||'courses');
      main.querySelector(`[data-action="${from==='udisc'?'udisc':'settings'}"]`)?.focus({preventScroll:true});return;
    }
    if(action==='udisc'){ui.settingsReturn='history';review=null;importFailure='';udiscPicked=false;navigate('udisc');main.querySelector('[data-file="udisc"]').click();return;}
    if(action==='courses'){navigate('courses');return;}
    if(action==='edit-course'){if(!await change(b=>{const c=b.courses.find(c=>c.id===cid)||b.active?.course;if(!c||c.id!==cid)throw Error('This course is no longer available.');beginCourseEdit(b,el.dataset.from==='round'?b.active.course:c);} ,{render:false}))return;ui.editorReturn=el.dataset.from==='round'?'round':'courses';navigate('edit-course');return;}
    if(action==='back-editor'){await queue;if(ui.editorDraft&&book.draft?.name.trim()&&book.courses.some(c=>c.id===book.draft.id)&&!M.courseDraftProblem(book)){if(!await change(b=>M.applyCourseDraft(b,true),{render:false}))return;}navigate(editorDestination());return;}
    if(action==='done-course'){
      const draft=el.dataset.draft==='true';
      if(await change(b=>{const c=targetCourse(b,cid,draft);if(!c.name.trim())throw Error('Enter a course name.');c.parsVerified=true;if(draft)M.applyCourseDraft(b,true);},{render:false}))navigate(editorDestination());return;
    }
    if(action==='choose-layout'){
      await change(b=>{
        const draft=el.dataset.draft==='true',c=targetCourse(b,cid,draft);
        Object.assign(c,M.selectLayout(c,el.dataset.layout));
        if(!draft)for(const {course} of M.drafts(b)){
          if(course.id===c.id&&M.layouts(course).some(l=>l.id===c.layoutId))Object.assign(course,M.selectLayout(course,c.layoutId));
        }
      });return;
    }
    if(action==='hole-count'||action==='par-step'){await change(b=>{const c=targetCourse(b,cid,el.dataset.draft==='true');editCourseNumber(c,action==='hole-count'?'holes':'par',action==='hole-count'?+el.dataset.count:Math.max(1,Math.min(9,c.pars[h]+ +el.dataset.delta)),h);});return;}
    if(action==='open-player'){ui.playerId=p;navigate('profile');return;}
    if(action==='back-profile'){navigate('players');return;}
    if(action==='create-player'){let id;await change(b=>{id=M.id();b.players.push({id,name:'',removed:false});});ui.playerId=id;navigate('profile');focus(`player-${id}`);return;}
    if(action==='edit-roster'){await change(b=>{b.active.joinHole=b.active.hole;b.active.joining=[];});main.querySelector('.group-editor')?.scrollIntoView({block:'nearest'});return;}
    if(action==='done-roster'){await change(b=>{delete b.active.joinHole;delete b.active.joining;});return;}
    if(action==='clear-roster'){await change(b=>{b.active.players=[];b.active.scores={};},{undoLabel:'Players cleared.'});return;}
    if(action==='choose-player'){await change(b=>{const i=+el.dataset.index;if(i===b.active.players.length)M.addPlayer(b.active,p);else M.replacePlayer(b.active,i,p);});return;}
    if(action==='new-round-player'){
      ui.entry={rid:book.active.id,replace:book.active.players[+el.dataset.index],name:''};
      render();focus('round-player');return;
    }
    if(action==='cancel-entry'){ui.entry=null;render();main.querySelector('.group-editor summary')?.focus();return;}
    if(action==='rename-player'){ui.renamePlayer=p;render();focus(`player-${p}`);return;}
    if(action==='done-rename'){ui.renamePlayer=null;render();return;}
    if(action==='end-overview'||action==='end'){await endOrSwitch();return;}
    if(action==='reload'){location.reload();return;}
    if(action==='dismiss'){undo=null;notice='';showNotice();return;}
    if(action==='undo'){
      await queue;const before=undo;
      if(!before)return;
      if(before.cell){
        if(pendingScores.some(e=>sameScore(e,before.cell)))return;
        await change(b=>M.applyScore(b,before.cell));return;
      }
      if(before.ending&&pendingScores.length){notify(t('Retry or discard the unsaved score first','Försök spara igen eller kasta ändringen först'));return;}
      if(await change((_,s)=>{s.book=M.clone(before.book);s.photos=M.clone(before.photos);},{render:false})){
        if(before.ending)navigate('round');else render();
        notify('Previous scorebook restored.');
      }return;
    }
    if(action==='new-course'){if(!await change(b=>beginCourseEdit(b),{render:false}))return;ui.editorReturn='courses';navigate('edit-course');if(!book.draft.name.trim())focus('course-draft');return;}
    if(action==='focus-draft'){focus('course-draft');return;}
    if(action==='clear-search'){ui.query='';render();return;}
    if(action==='clear-filters'){ui.historyCourse='';ui.historyPlayer='';ui.historyCourses=[];ui.historyPlayers=[];render();return;}
    if(action==='star'){await change(b=>{const c=targetCourse(b,cid,el.dataset.draft==='true');c.starred=!c.starred;for(const {course} of M.drafts(b))if(course.id===c.id)course.starred=c.starred;});return;}
    if(action==='verify'){await change(b=>targetCourse(b,cid,el.dataset.draft==='true').parsVerified=true);return;}
    if(action==='save-course'){
      if(await change(b=>{if(!b.draft?.name.trim())throw Error('Give this course a name.');b.draft.name=b.draft.name.trim();b.courses.unshift(b.draft);delete b.draft;}))notify('Course added.');return;
    }
    if(action==='discard-draft'){await change(b=>M.closeDraft(b),{undoLabel:'Course draft discarded.'});return;}
    if(action==='delete-course'){const c=book.draft?.id===cid?book.draft:book.courses.find(c=>c.id===cid);if(!c||!await confirmDelete('course',c.name||t('this course'),el))return;if(await change(b=>{if(b.active?.course.id===cid)throw Error('End this course’s round before deleting it.');b.courses=b.courses.filter(c=>c.id!==cid);if(b.draft?.id===cid)M.closeDraft(b);else if(b.otherDrafts)b.otherDrafts=b.otherDrafts.filter(d=>d.course.id!==cid);if(b.lastCourse===cid)delete b.lastCourse;},{undoLabel:'Course deleted. Saved scorecards kept their layout.'}))navigate('courses');return;}
    if(action==='add-layout'){
      await change(b=>{const c=targetCourse(b,cid,el.dataset.draft==='true'),options=M.layouts(c),l={id:M.id(),name:t('New layout'),pars:Array(9).fill(3),source:'',parsVerified:false};Object.assign(c,M.selectLayout({...c,layouts:[...options,l]},l.id));});focus(cid==='draft'?'layout-draft':`layout-saved-${cid}`);return;
    }
    if(action==='delete-layout'){
      await change(b=>{const c=targetCourse(b,cid,el.dataset.draft==='true'),options=M.layouts(c).filter(l=>l.id!==c.layoutId);if(!options.length)throw Error('Keep at least one layout on this course.');const next=M.selectLayout(c,options[0].id);next.layouts=options;Object.assign(c,next);},{undoLabel:'Layout deleted. Saved scorecards kept their layout.'});return;
    }
    if(action==='move-course'){await change(b=>moving(b.courses,b.courses.findIndex(c=>c.id===cid),b.courses.findIndex(c=>c.id===cid)+ +direction));return;}
    if(action==='start'){
      const course=targetCourse(book,cid,el.dataset.draft==='true');
      if(book.active)await endOrSwitch(course);
      else if(await change(b=>M.startRound(b,course)))navigate('round');
      return;
    }
    if(action==='continue'){navigate('round');return;}
    if(action==='live-card'){navigate('live-card');main.querySelector('.grid-head [aria-current]')?.closest('.score-block').scrollIntoView({block:'nearest'});return;}
    if(action==='back-history'){navigate(ui.cardReturn||'history');return;}
    if(action==='submit-player'||action==='submit-round-player'){el.closest('form').requestSubmit();return;}
    if(action==='me'){await change(b=>{if(b.me===p)delete b.me;else b.me=p;});return;}
    if(action==='move-player'){
      await change(b=>{M.anchorPlayerTints(b.players);const visible=b.players.filter(p=>!p.removed),index=visible.findIndex(x=>x.id===p);moving(visible,index,index+ +direction);let i=0;b.players=b.players.map(x=>x.removed?x:visible[i++]);});return;
    }
    if(action==='delete-player'){
      const person=book.players.find(x=>x.id===p);if(!person||!await confirmDelete('player',person.name||t('Player'),el))return;
      if(await change(b=>{const person=b.players.find(x=>x.id===p);if(person)person.removed=true;b.lastPlayers=b.lastPlayers.filter(x=>x!==p);if(b.me===p)delete b.me;if(b.active&&(rosterOpen(b.active)||b.active.joining?.includes(p)))M.removePlayer(b.active,p);},{undoLabel:'Player deleted. Historical names and scores kept.'}))navigate('players');return;
    }
    if(action==='roster-add'){await change(b=>M.addPlayer(b.active,p));return;}
    if(action==='roster-remove'){await change(b=>M.removePlayer(b.active,p),{undoLabel:'Player removed from this round.'});return;}
    if(action==='roster-move'){await change(b=>{const i=b.active.players.indexOf(p);moving(b.active.players,i,i+ +direction);});return;}
    if(action==='score'||action==='record-par'){
      const changed=await saveScore({rid,p,h,saved:el.dataset.scope==='saved'||ui.view==='card',delta:action==='record-par'?0:+el.dataset.delta});
      if(changed&&book.active?.id===rid)closeGroup(rid);return;
    }
    if(action==='next'){if(await change(b=>M.nextHole(b.active),{advance:true}))closeGroup(book.active.id);return;}
    if(action==='previous'||action==='jump'){
      if(ui.view==='round'&&action==='jump'&&h===book.active?.hole)return;
      if(await change(b=>M.jump(b.active,action==='previous'?Math.max(0,b.active.hole-1):h))){
        ui.editScore=null;closeGroup(book.active.id);if(ui.view==='live-card')navigate('round');else render();
      }return;
    }
    if(action==='finish'){
      const roundId=book.active?.id;
      if(await change(b=>{M.endRound(b);},{ending:true,undoLabel:'Round finished.'})){
        if(action==='finish'&&book.rounds.some(r=>r.id===roundId)){ui.cardId=roundId;ui.cardReturn='courses';navigate('card');}else navigate('courses');
      }return;
    }
    if(action==='open-card'){ui.cardId=rid;ui.cardReturn=ui.view;navigate('card');return;}
    if(action==='edit-score'){ui.editScore={round:rid,player:p,hole:h,partial:ui.view==='card'&&!book.rounds.find(x=>x.id===rid)?.finished};render();main.querySelector('.score-editor')?.scrollIntoView({block:'nearest'});focus(`step-card-editor-${rid}-${p}-${h}-plus`);return;}
    if(action==='close-score'){const selected=ui.editScore;ui.editScore=null;render();if(selected)focus(`cell-${selected.round}-${selected.player}-${selected.hole}`);return;}
    if(action==='clear-score'){
      const cleared={};
      if(await change(b=>Object.assign(cleared,M.clearScore(b.rounds.find(x=>x.id===rid),p,h)),{
        cleared,undoLabel:t(`${playerName(p)} · hole ${h+1} cleared`,`${playerName(p)} · hål ${h+1} rensat`)
      }))focus(`step-card-editor-${rid}-${p}-${h}-plus`);
      return;
    }
    if(action==='delete-round'){
      if(await change(b=>b.rounds=b.rounds.filter(r=>r.id!==rid),{undoLabel:'Round deleted.'}))navigate('history');return;
    }
    if(action==='resume'){
      if(await change(b=>{
        if(pendingScores.some(e=>e.rid===rid))throw Error(t('Retry or discard the unsaved score first','Försök spara igen eller kasta ändringen först'));
        M.resumeRound(b,rid);
      }))navigate('round');return;
    }
    if(action==='export'){
      await queue;
      try{
        download(M.encodeArchive(book,snapshot.photos),`AceCard-scorebook-${new Date().toISOString().slice(0,10)}.json`);
        importFailure='';notify('Scorebook exported. Keep the downloaded file as your backup.');
      }catch(e){importFailure=e.message;}
      render();return;
    }
    if(action==='cancel-import'){review=null;importFailure='';render();main.querySelector('[data-file]')?.focus();return;}
    if(action==='apply-import'){
      const plan=review;if(!plan)return;
      const ok=await change((_,s)=>{
        if(s.revision!==plan.revision)throw Error('Scores changed during review. Cancel and choose the file again.');
        s.book=M.clone(plan.type==='archive'?plan.archive.book:plan.plan.after);
        if(plan.type==='archive')s.photos=M.clone(plan.archive.photos);
      },{replace:plan.type==='archive',undoLabel:plan.type==='archive'?'Scorebook replaced.':'UDisc rounds imported.'});
      if(ok){review=null;importFailure='';ui.historyCourse='';ui.historyPlayer='';ui.historyCourses=[];ui.historyPlayers=[];if(plan.type==='archive'){ui.draftFields={};ui.parBuffers={};ui.editScore=null;ui.entry=null;ui.editorDraft=false;}render();}return;
    }
    if(action==='remove-photo'){
      photoFailure='';
      await change((b,s)=>{b.images=b.images.filter(n=>n!==el.dataset.name);delete s.photos[el.dataset.name];},{undoLabel:t('Draft photo removed.', 'Utkastbilden har tagits bort.')});
      return;
    }
    if(action==='clear-photos'){await change((b,s)=>{b.images=[];b.note='';},{undoLabel:'Draft photos removed.'});return;}
  }catch(e){showError(e.message);}
});
document.addEventListener('submit',async event=>{
  const form=event.target.closest('form[data-form]');if(!form)return;event.preventDefault();
  const input=form.elements.name,name=input.value.trim();
  if(!name){if(ui.entry){ui.entry=null;render();}else input.focus();return;}
  if(form.dataset.form!=='round-player')return;
  const entry=ui.entry;
  if(await change(b=>{
    const r=b.active;
    if(!entry||r?.id!==entry.rid||!(rosterOpen(r)||r.joinHole!=null))throw Error(t('This round is no longer available.'));
    const p={id:M.id(),name};
    b.players.push(p);
    if(entry.replace){
      const index=r.players.indexOf(entry.replace);
      if(index<0)throw Error(t('This score has changed','Resultatet har ändrats'));
      M.replacePlayer(r,index,p.id);
    }else M.addPlayer(r,p.id);
  },{render:false})){
    ui.entry=event.submitter?.value==='more'?{rid:entry.rid,name:''}:null;
    render();if(ui.entry)focus('round-player');else main.querySelector('.group-editor summary')?.focus({preventScroll:true});
  }
});
let numericRenderTimer;
document.addEventListener('input',event=>{
  const el=event.target,key=el.dataset.field;if(!key)return;
  if(key==='photo-note'){const note=el.value;change(b=>{b.note=note;},{render:false});return;}
  if(key==='history-search'){el.closest('details').querySelector('.filter-choices').scrollTop=0;ui[el.dataset.type==='courses'?'historyCoursesSearch':'historyPlayersSearch']=el.value;render();return;}
  if(key==='round-player'&&ui.entry){ui.entry.name=el.value;el.form.querySelector('.entry-actions').hidden=!el.value.trim();saveUI();return;}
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
    if(key==='course-name'){
      for(const control of main.querySelectorAll('[data-action="done-course"],[data-action="add-layout"]'))control.disabled=!value.trim()||!!M.courseDraftProblem(book);
      if($('#name-hint'))$('#name-hint').hidden=!!value.trim();
    }
    change(b=>{if(key==='player-name')b.players.find(p=>p.id===el.dataset.player).name=value;else targetCourse(b,el.dataset.course,el.dataset.draft==='true')[key==='course-name'?'name':'layout']=value;},{render:false});
  }
});
document.addEventListener('change',async event=>{
  const el=event.target,key=el.dataset.field;
  if(el.dataset.file==='photo'){await addDraftImages(el);return;}
  if(el.dataset.file){
    const file=el.files[0];if(!file)return;
    const origin=ui.view,type=el.dataset.file;if(type==='udisc')udiscPicked=true;review=null;importFailure='';
    try{
      const limit=(type==='archive'?24:8)*1024*1024;if(file.size>limit)throw Error(`${t('File exceeds the','Filen överskrider gränsen på')} ${type==='archive'?24:8} MB.`);
      const raw=new TextDecoder('utf-8',{fatal:true}).decode(await file.arrayBuffer());await queue;if(origin!==ui.view||!el.isConnected)return;
      review=type==='archive'?{type,archive:M.decodeArchive(raw),revision:snapshot.revision}:{type,plan:planUDisc(raw,book),revision:snapshot.revision};
    }catch(e){if(origin!==ui.view||!el.isConnected)return;importFailure=e.message;}render();main.querySelector('.review,[role="alert"]')?.scrollIntoView({block:'start'});return;
  }
  if(!key)return;
  if(key==='language'){
    ui.language=el.value; applyLanguage(); render(); showNotice(); if(failure)showError(failure); return;
  }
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
  const from=ui.view;
  resetLocationRequest(); photoFailure='';review=null;importFailure='';
  const view=location.hash.slice(1);if(['courses','players','history','round','card','live-card','scorebook','edit-course','profile','udisc'].includes(view)){ui.scroll ||= {};ui.scroll[from]=scrollY;ui.view=view;ui.editScore=null;render();
    window.scrollTo(0,ui.scroll[view]||0);
    if(from==='scorebook'||from==='udisc')main.querySelector(`[data-action="${from==='udisc'?'udisc':'settings'}"]`)?.focus({preventScroll:true});
  }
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
  }catch(e){if(interactive)notify(`${t('Keep screen on')}: ${e.message}`);}
  finally{wakePending=false;wakeLockState();}
}
document.addEventListener('visibilitychange',()=>syncWakeLock());
function fullscreenState(){document.querySelectorAll('[data-action="fullscreen"]').forEach(b=>{b.innerHTML=`${glyph('fullscreen')}<span>${document.fullscreenElement?t('Exit fullscreen'):t('Fullscreen')}</span>`;b.setAttribute(`aria-pressed`,String(!!document.fullscreenElement));});}
async function toggleFullscreen(){try{if(document.fullscreenElement)await document.exitFullscreen();else if(document.fullscreenEnabled&&document.documentElement.requestFullscreen)await document.documentElement.requestFullscreen();else throw Error(t('Fullscreen is unavailable in this browser'));fullscreenState();}catch(e){notify(`${t('Fullscreen')}: ${e.message}. ${t('Your scores and drafts are kept.', 'Resultat och utkast finns kvar.')}`);}}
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
  if(event.key==='Escape'&&document.querySelector('.map-picker[open]'))return;
  if(event.key==='Escape'){
    if(!toolHelp.hidden){hideToolHelp();event.preventDefault();return;}
    if(document.querySelector('dialog[open]'))return;
    const open=[...document.querySelectorAll('.context-menu[open]')].pop();
    if(open){event.preventDefault();open.open=false;open.querySelector('summary').focus();}
    else if(ui.entry&&ui.view==='round'){ui.entry=null;render();main.querySelector('.group-editor summary')?.focus();}
    else if(ui.renamePlayer){ui.renamePlayer=null;render();}
    else if(ui.editScore){const selected=ui.editScore;ui.editScore=null;render();focus(`cell-${selected.round}-${selected.player}-${selected.hole}`);}
  }
  if(event.key==='Enter'&&event.target.matches('[data-field="round-player"]')){event.preventDefault();event.target.form.requestSubmit();}
  else if(event.key==='Enter'&&event.target.matches('[data-field="course-name"]')){event.preventDefault();main.querySelector('[data-field="layout-name"]')?.focus();}
  else if(event.key==='Enter'&&event.target.matches('[data-field="layout-name"],[data-field="player-name"]')){event.preventDefault();ui.renamePlayer=null;event.target.blur();if(ui.view==='round')render();}
});
// Peek without recording par. Only settle an intentional swipe after the write succeeds.
let swipe;
function discardSwipe(){
  swipe?.preview?.remove();
  if(swipe?.page){swipe.page.style.transform='';swipe.page.inert=false;}
  swipe=null;
}
function stepHole(r,direction){
  if(direction>0){
    if(!r.hole)return false;
    M.jump(r,r.hole-1);
  }else{
    if(!r.players.length||r.hole===r.course.pars.length-1&&new Set([...r.recorded,r.hole]).size===r.course.pars.length)return false;
    M.nextHole(r);
  }
  return true;
}
main.addEventListener('pointerdown',event=>{
  if(swipe||!event.isPrimary||event.button!==0||ui.view!=='round'||!book.active||
    event.target.closest('button,input,summary,.context-menu,.score-history,.hole-ruler'))return;
  swipe={x:event.clientX,y:event.clientY,id:event.pointerId,page:main.querySelector('.live-round'),width:main.clientWidth,source:book.active};
});
main.addEventListener('pointermove',event=>{
  const drag=swipe;
  if(!drag||drag.id!==event.pointerId||drag.settling)return;
  const dx=event.clientX-drag.x,dy=event.clientY-drag.y;
  if(drag.offset===undefined){
    if(Math.hypot(dx,dy)<10)return;
    if(Math.abs(dx)<Math.abs(dy)*1.5){discardSwipe();return;}
    main.setPointerCapture(event.pointerId);
    drag.page.inert=true;
  }
  const direction=dx<0?-1:1;
  if(direction!==drag.direction){
    drag.direction=direction;
    drag.preview?.remove();drag.preview=null;
    const target=M.clone(drag.source);
    if(stepHole(target,direction)){
      const preview=document.createElement('div');
      preview.className='hole-preview';preview.inert=true;preview.setAttribute('aria-hidden','true');
      preview.innerHTML=roundView(target);main.append(preview);drag.preview=preview;
      revealHole(preview);
    }
  }
  drag.offset=direction*Math.min(drag.preview?Math.abs(dx):Math.abs(dx)*.2,drag.preview?drag.width:40);
  drag.page.style.transform=`translateX(${drag.offset}px)`;
  if(drag.preview)drag.preview.style.transform=`translateX(${drag.offset-direction*drag.width}px)`;
});
main.addEventListener('pointercancel',discardSwipe);
window.addEventListener('pointerup',async event=>{
  const drag=swipe;
  if(!drag||drag.id!==event.pointerId)return;
  if(drag.offset===undefined){discardSwipe();return;}
  drag.settling=true;
  const commit=drag.preview&&Math.abs(drag.offset)>=Math.min(80,drag.width*.23);
  const saved=commit&&await change(b=>{
    if(book.active!==drag.source||!stepHole(b.active,drag.direction))throw Error(t('This round is no longer available.'));
  },{render:false,advance:drag.direction<0});
  if(drag!==swipe)return;
  if(!matchMedia('(prefers-reduced-motion: reduce)').matches){
    const shift=saved?drag.direction*drag.width:0;
    const frames=[drag.page,drag.preview].filter(Boolean).map((node,i)=>node.animate(
      [{transform:node.style.transform},{transform:`translateX(${shift-i*drag.direction*drag.width}px)`}],
      {duration:saved?180:140,easing:'cubic-bezier(.4,0,.2,1)',fill:'forwards'}));
    await Promise.allSettled(frames.map(f=>f.finished));
    frames.forEach(f=>f.cancel());
  }
  if(drag!==swipe)return;
  discardSwipe();
  if(saved)render();
});
window.addEventListener('blur',()=>{if(!swipe?.settling)discardSwipe();});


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
  if(group==='players')M.anchorPlayerTints(b.players);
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
  if(!('serviceWorker' in navigator)){offline='Offline caching is unavailable in this browser. Keep this page open while playing.';if($('#offline-state'))$('#offline-state').textContent=t(offline);return;}
  try{
    await navigator.serviceWorker.register('./sw.js',{scope:'./'});
    await navigator.serviceWorker.ready;
    offline='Offline files are ready on this browser. Reopen this same site address to score without a connection.';
  }catch{offline='Offline files could not be cached. Keep this page open while playing, or reload while connected.';}
  if($('#offline-state'))$('#offline-state').textContent=t(offline);
}
try{
  store=await openStore();snapshot=await store.read();
  if(snapshot){M.validateBook(snapshot.book);snapshot.photos ||= {};book=snapshot.book;}
  else{const response=await fetch('./catalog.json');if(!response.ok)throw Error('Bundled courses could not load. Reconnect and reload.');book=M.newBook(await response.json());snapshot={book,photos:{},revision:1};await store.write(snapshot,0);}
  const hash=location.hash.slice(1);
  if(!hash)history.replaceState(null,'',`#${ui.view}`);if(['courses','players','history','round','card','live-card','scorebook','edit-course','profile','udisc'].includes(hash))ui.view=hash;
  if(ui.editorId==='draft'&&book.draft)ui.editorId=book.draft.id;
  if(book.draft?.id===ui.editorId&&book.draft)ui.editorDraft=true;
  if(history.state?.map)history.replaceState(null,'');
  render();offlineSetup();
}catch(e){main.innerHTML=`<div class="empty"><h1>${t('Scorebook unavailable')}</h1><p>${esc(t(e.message))}</p><p>${t('Allow browser storage for this site and reload. Existing saved data has not been replaced.')}</p>${button(t('Retry opening scorebook'),'reload')}</div>`;}
