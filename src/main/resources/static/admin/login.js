const draftOwner=sessionStorage.getItem('admin-task-draft-session');
const draftKeys=Object.keys(sessionStorage).filter(k=>k.startsWith('admin-task-draft:'));
if(draftOwner&&draftKeys.length&&window.indexedDB){
 const request=indexedDB.open('examen-admin-draft-files',1);
 request.onupgradeneeded=()=>request.result.createObjectStore('files');
 request.onsuccess=()=>{
  const db=request.result,tx=db.transaction('files','readwrite');
  for(const key of draftKeys)tx.objectStore('files').delete(draftOwner+':'+key.slice('admin-task-draft:'.length));
  tx.oncomplete=()=>db.close();
 };
}
for(const key of draftKeys)sessionStorage.removeItem(key);
sessionStorage.removeItem('admin-task-draft-session');
csrfToken().then(t=>{const input=document.getElementById('csrf');input.name=t.parameterName;input.value=t.token;document.getElementById('login-button').disabled=false;}).catch(e=>document.getElementById('message').textContent=e.message);
if(new URLSearchParams(location.search).has('error'))document.getElementById('message').textContent='Contraseña incorrecta.';
