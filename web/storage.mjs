// One atomic IndexedDB value retains native archives, including their draft photos.
const DB='acecard-web-scorebook-v1';
export async function openStore() {
  const db=await new Promise((resolve,reject)=>{
    const request=indexedDB.open(DB,1);
    request.onupgradeneeded=()=>request.result.createObjectStore('scorebook');
    request.onsuccess=()=>resolve(request.result);
    request.onerror=()=>reject(request.error);
    request.onblocked=()=>reject(Error('Close other Ace Card tabs, then retry.'));
  });
  return {
    read:()=>new Promise((resolve,reject)=>{
      const tx=db.transaction('scorebook'), req=tx.objectStore('scorebook').get('current');
      req.onsuccess=()=>resolve(req.result); req.onerror=()=>reject(req.error);
    }),
    write:(value,expectedRevision)=>new Promise((resolve,reject)=>{
      const tx=db.transaction('scorebook','readwrite'), store=tx.objectStore('scorebook');
      let conflict=false;
      const request=store.get('current');
      request.onsuccess=()=>{
        if(expectedRevision!==undefined&&(request.result?.revision||0)!==expectedRevision) {conflict=true;tx.abort();return;}
        store.put(value,'current');
      };
      tx.oncomplete=()=>resolve();
      tx.onabort=tx.onerror=()=>reject(Object.assign(Error(conflict?'This scorebook changed in another tab. Reload to use its latest scores.':'Could not save this scorebook. Free browser storage and retry; your previous scores were kept.'),{name:conflict?'ConflictError':'StorageError'}));
    })
  };
}
