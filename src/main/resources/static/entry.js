{
 const params = new URLSearchParams(location.search);
 const ticket = /^#connect=[A-F0-9]{48}$/.test(location.hash) ? location.hash.slice(9) : params.get('connect');
 if (ticket && /^[A-F0-9]{48}$/.test(ticket)) {
  sessionStorage.setItem('examen-connect'+Aula.base, ticket);
  params.delete('connect');
  const search = params.toString();
  history.replaceState(null, '', location.pathname+(search ? '?'+search : ''));
 }
}
function entryTarget(data){const target=data&&data.redirect||'/';return globalThis.Aula?globalThis.Aula.url(target):target;}
document.getElementById('entry-form').onsubmit=async e=>{e.preventDefault();const button=document.getElementById('enter');button.disabled=true;try{const r=await examFetch((globalThis.Aula?globalThis.Aula.url('/api/entry'):'/api/entry'),{method:'POST',headers:{'Content-Type':'application/json'},body:JSON.stringify({name:document.getElementById('name').value,exceptionCode:document.getElementById('exception-code')?.value||''})});const d=await r.json();if(!r.ok)throw Error(d.error||'No se pudo entrar.');if(typeof clearWorkspacePreferences==='function')clearWorkspacePreferences();location.replace(entryTarget(d));}catch(e){document.getElementById('message').textContent=e.message;}finally{button.disabled=false;}};
async function checkSeb(){try{const r=await fetch((globalThis.Aula?globalThis.Aula.url('/api/seb-status'):'/api/seb-status'),{cache:'no-store'});if(!r.ok)throw Error('No se pudo comprobar SEB.');const d=await r.json();document.getElementById('seb-state').textContent=d.message;document.getElementById('seb-diagnostic').textContent='Exigir SEB: '+(d.required?'Sí':'No')+'\nCabecera recibida: '+(d.headerPresent?'Sí':'No')+'\nVerificación correcta: '+(d.verified?'Sí':'No')+'\nURL comprobada: '+d.requestUrl;const field=document.getElementById('seb-exception-input');if(field)field.hidden=!d.exceptionAvailable;document.getElementById('enter').disabled=d.required&&!d.verified&&!d.exceptionAvailable;}catch(e){document.getElementById('seb-state').textContent=e.message;}}
document.getElementById('seb-check').onclick=checkSeb;checkSeb();
