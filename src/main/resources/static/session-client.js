const workspaceStorageKey='exam-workspace:'+ (globalThis.Aula?.base||'/');
const appearanceStorageKey=workspaceStorageKey+':theme';
function clearWorkspacePreferences(){
 try{sessionStorage.removeItem(workspaceStorageKey);sessionStorage.removeItem(appearanceStorageKey);}catch{}
}
let csrfPromise;
async function csrfToken(){if(!csrfPromise)csrfPromise=fetch((globalThis.Aula?globalThis.Aula.url('/api/csrf'):'/api/csrf'),{cache:'no-store'}).then(r=>{if(!r.ok)throw Error('No se pudo obtener el token de sesión.');return r.json();}).catch(e=>{csrfPromise=null;throw e});return csrfPromise;}
function returnToEntry(target=(globalThis.Aula?globalThis.Aula.url('/entry.html'):'/entry.html')){clearWorkspacePreferences();window.dispatchEvent(new Event('session-revoked'));location.replace(target);}
async function examFetch(url,options={}){const opts={...options,headers:{...(options.headers||{})}};if(options.method&&options.method!=='GET'){const token=await csrfToken();opts.headers[token.headerName]=token.token;}const r=await fetch(url,opts);if(r.status===401){returnToEntry(url.startsWith((globalThis.Aula?globalThis.Aula.url('/admin/'):'/admin/'))?(globalThis.Aula?globalThis.Aula.url('/admin/login.html'):'/admin/login.html'):(globalThis.Aula?globalThis.Aula.url('/entry.html'):'/entry.html'));throw Error('Sesión cerrada.');}if(r.status===403&&!url.startsWith((globalThis.Aula?globalThis.Aula.url('/admin/'):'/admin/'))){const d=await r.clone().json().catch(()=>({}));if(d.code==='SEB_REQUIRED'&&url!==(globalThis.Aula?globalThis.Aula.url('/api/entry'):'/api/entry')){returnToEntry(d.redirect);throw Error(d.error);}}return r;}
