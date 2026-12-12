import {t} from './language.mjs';

export function nearby(course, fix) {
  if (!fix || !(fix.accuracy >= 0 && fix.accuracy <= 1000) || course.lat == null || course.lon == null) return false;
  const rad = Math.PI / 180;
  const a = Math.sin((course.lat - fix.lat) * rad / 2) ** 2 +
    Math.cos(course.lat * rad) * Math.cos(fix.lat * rad) * Math.sin((course.lon - fix.lon) * rad / 2) ** 2;
  return 12742000 * Math.asin(Math.sqrt(a)) <= 1000;
}

export async function locate(limit) {
  if (!navigator.geolocation) throw Error(t('Location is unavailable in this browser.', 'Det går inte att hämta din position i den här webbläsaren.'));
  const {coords} = await new Promise((resolve, reject) => navigator.geolocation.getCurrentPosition(resolve, error => {
    const message = error.code === 1
      ? t('Allow location in the browser’s site settings, then try again.', 'Tillåt platsåtkomst i webbläsarens webbplatsinställningar och försök igen.')
      : t('Check device location services and try again.', 'Kontrollera enhetens platstjänster och försök igen.');
    reject(Error(`${message} (${error.message})`));
  }, {enableHighAccuracy:true, timeout:12000, maximumAge:60000}));
  if (!(coords.accuracy >= 0 && coords.accuracy <= limit))
    throw Error(t('Location is too approximate. Enable precise location or choose manually.', 'Positionen är för osäker. Aktivera exakt plats eller välj manuellt.'));
  return {lat:coords.latitude, lon:coords.longitude, accuracy:coords.accuracy};
}

// The same Web Mercator picker as Android. Request visible tiles only, on explicit open.
// Never store a user's location or tiles in the app cache.
export function openPicker(initial, onPick) {
  let zoom = initial ? 16 : 2;
  let center = initial ? {lat:initial.lat, lon:initial.lon} : {lat:20, lon:0};
  const dialog = document.createElement('dialog');
  dialog.className = 'map-picker';
  dialog.setAttribute('aria-labelledby','map-title');
  dialog.innerHTML = `<div class="page-head"><button class="link" data-close>${t('Cancel')}</button>
    <h1 id="map-title">${t('Course location')}</h1></div>
    <div class="map" role="group" tabindex="0" aria-label="${t('Move the map under the pin with arrow keys or drag.', 'Flytta kartan under nålen med piltangenterna eller dra.')}">
      <div class="tiles" aria-hidden="true"></div><span class="pin" aria-hidden="true">⌖</span>
      <div class="zoom"><button aria-label="${t('Zoom in','Zooma in')}">+</button><button aria-label="${t('Zoom out','Zooma ut')}">−</button></div>
      <small>© <a href="https://www.openstreetmap.org/copyright" target="_blank" rel="noopener">OpenStreetMap</a> ${t('contributors','bidragsgivare')}</small>
      <span class="map-hint" role="status"></span>
    </div>
    <output class="fig"></output>
    <button class="primary" data-pick>${t('Use this location')}<span class="disc" aria-hidden="true"></span></button>`;
  document.body.append(dialog);
  const map = dialog.querySelector('.map'), tiles = map.querySelector('.tiles'), hint = map.querySelector('.map-hint');
  const [plus, minus] = map.querySelectorAll('button');
  const scale = () => 256 * 2 ** zoom;
  function xy() {
    const r = Math.max(-85.05, Math.min(85.05, center.lat)) * Math.PI / 180;
    return {x:(center.lon+180)/360*scale(), y:(1-Math.asinh(Math.tan(r))/Math.PI)/2*scale()};
  }
  function move(x, y) {
    center = {lon:((x/scale()*360%360)+360)%360-180, lat:Math.max(-85.05, Math.min(85.05, Math.atan(Math.sinh(Math.PI*(1-2*y/scale())))*180/Math.PI))};
    draw();
  }
  function draw() {
    plus.disabled = zoom >= 19;
    minus.disabled = zoom <= 2;
    dialog.querySelector('output').value = coordinates(center);
    const {x,y} = xy(), w = map.clientWidth, h = map.clientHeight, n = 2 ** zoom;
    const left = x-w/2, top = y-h/2, visible = new Set();
    for(let i=Math.floor(left/256); i<Math.ceil((left+w)/256); i++) {
      for(let j=Math.max(0, Math.floor(top/256)); j<Math.min(n,Math.ceil((top+h)/256)); j++) {
        const key = `${zoom}-${i}-${j}`;
        let img = tiles.querySelector(`[data-key="${key}"]`);
        if (!img) {
          img = new Image();
          img.dataset.key = key;
          img.alt = '';
          img.onerror = () => {if(img.isConnected){img.hidden=true; updateHint();}};
          img.src = `https://tile.openstreetmap.org/${zoom}/${(i%n+n)%n}/${j}.png`;
          tiles.append(img);
        }
        img.style.transform = `translate(${Math.round(i*256-left)}px,${Math.round(j*256-top)}px)`;
        visible.add(img);
      }
    }
    for (const img of [...tiles.children]) if (!visible.has(img)) img.remove();
    updateHint();
  }
  function updateHint() {
    hint.textContent = tiles.querySelector('[hidden]')
      ? t('Map tiles unavailable. Check your connection or use current location.', 'Kartbilderna är inte tillgängliga. Kontrollera anslutningen eller använd aktuell position.')
      : t('Drag to your course, or tap its location', 'Dra till banan eller tryck på dess plats');
  }
  plus.onclick = () => {zoom++; draw();};
  minus.onclick = () => {zoom--; draw();};
  map.onkeydown = e => {
    const delta = {ArrowUp:[0,-48], ArrowDown:[0,48], ArrowLeft:[-48,0], ArrowRight:[48,0]}[e.key];
    if (!delta) return;
    e.preventDefault();
    const p = xy(); move(p.x + delta[0], p.y + delta[1]);
  };
  let drag;
  map.onpointerdown = e => {
    if(!e.isPrimary || e.button !== 0 || e.target.closest('button,a'))return;
    drag = {id:e.pointerId,x:e.clientX,y:e.clientY,p:xy()};
    map.setPointerCapture(e.pointerId);
  };
  map.onpointermove = e => {
    if(drag?.id!==e.pointerId)return;
    const dx=e.clientX-drag.x,dy=e.clientY-drag.y;
    if(Math.hypot(dx,dy)>6)drag.moved=true;
    if(drag.moved)move(drag.p.x-dx, drag.p.y-dy);
  };
  map.onpointerup = e => {
    if(drag?.id!==e.pointerId)return;
    const r=map.getBoundingClientRect();
    if(!drag.moved)move(drag.p.x+e.clientX-r.left-r.width/2, drag.p.y+e.clientY-r.top-r.height/2);
    drag=null;
  };
  map.onpointercancel = () => drag=null;
  const observer = new ResizeObserver(draw);
  const close = () => dialog.close();
  dialog.querySelector('[data-close]').onclick = close;
  dialog.querySelector('[data-pick]').onclick = () => dialog.close('pick');
  dialog.onclose = () => {
    window.removeEventListener('popstate', close);
    observer.disconnect();
    dialog.remove();
    if(history.state?.map)history.back();
    if(dialog.returnValue==='pick')onPick(center);
  };
  history.pushState({map:true},'');
  window.addEventListener('popstate', close);
  dialog.showModal();
  observer.observe(map);
  map.focus();
}
export function coordinates(point) {
  const format = n => n.toFixed(5).replace('.', t('.', ','));
  return format(point.lat)+t(', ', '　')+format(point.lon);
}
