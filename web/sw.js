// Cache only this repository path. Never intercept another Pages app.
const ROOT=new URL('./',self.location.href);
const CACHE=`acecard-web-shell-v3-${ROOT.pathname}`;
const FILES=['./','./index.html','./style.css','./app.mjs','./language.mjs','./location.mjs','./model.mjs','./storage.mjs','./udisc.mjs','./catalog.json','./manifest.webmanifest','./assets/ace-card.svg','./assets/barlow_regular.ttf','./assets/barlow_medium.ttf','./assets/barlow_semibold.ttf','./assets/barlow_bold.ttf','./assets/barlow_condensed_bold.ttf','./assets/barlow_condensed_extralight.ttf'];
self.addEventListener('install',event=>event.waitUntil(caches.open(CACHE).then(cache=>cache.addAll(FILES.map(f=>new URL(f,ROOT).href)))));
self.addEventListener('activate',event=>event.waitUntil(caches.keys().then(keys=>Promise.all(keys.filter(k=>k.startsWith('acecard-web-shell-')&&k.endsWith(`-${ROOT.pathname}`)&&k!==CACHE).map(k=>caches.delete(k)))).then(()=>self.clients.claim())));
self.addEventListener('fetch',event=>{
  const url=new URL(event.request.url);
  if(event.request.method!=='GET'||url.origin!==ROOT.origin||!url.pathname.startsWith(ROOT.pathname))return;
  const path=url.pathname.slice(ROOT.pathname.length);
  if(!FILES.includes('./'+path)&&path!=='')return;
  event.respondWith(fetch(event.request).then(response=>{
    if(response.ok){const copy=response.clone();event.waitUntil(caches.open(CACHE).then(c=>c.put(event.request,copy)));}
    return response;
  }).catch(async()=>await caches.match(event.request)|| (event.request.mode==='navigate'?await caches.match(new URL('./',ROOT)):Response.error())));
});
