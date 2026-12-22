let sebKeys={CK:[],BEK:[]},sebMethod='CK',examModeBusy=false,exitPolicyDirty=false;
const parseSebKeys=()=>node('seb-keys').value.split(/\r?\n/).map(s=>s.trim()).filter(Boolean);
function showSebKeys(){node('seb-key-label').textContent=(sebMethod==='CK'?'Config Keys':'Browser Exam Keys')+' autorizadas · una por línea';node('seb-keys').value=sebKeys[sebMethod].join('\n');}
function renderSebLock(d){
 const locked=d.config.open||d.sessions.length>0;
 const mode=d.examMode||'exam',isSeb=mode==='seb';
 node('exam-mode-fields').disabled=locked||examModeBusy;
 for(const b of node('exam-mode-fields').querySelectorAll('[data-exam-mode]'))b.setAttribute('aria-pressed',String(b.dataset.examMode===mode));
 node('seb-fields').disabled=locked||!isSeb;
 node('seb-form').hidden=!isSeb;node('seb-message').hidden=!isSeb;node('seb-lock').hidden=!isSeb;
 const policy=node('exit-policy-fields');if(policy){policy.hidden=mode!=='exam';policy.disabled=locked;if(!exitPolicyDirty)node('lock-on-exit').checked=d.lockOnExit!==false;}
 node('seb-lock').textContent=!isSeb?'Selecciona Examen SEB para editar estos ajustes.':locked?'Edición bloqueada: cierra admisiones y todas las sesiones.':'Puedes editar la verificación.';
 node('seb-exception-panel').hidden=!isSeb;
 for(const control of node('seb-exception').elements)control.disabled=!isSeb||!d.config.open;
}
for(const b of node('exam-mode-fields').querySelectorAll('[data-exam-mode]'))b.onclick=async()=>{
 if(examModeBusy||node('exam-mode-fields').disabled||b.getAttribute('aria-pressed')==='true')return;
 examModeBusy=true;node('exam-mode-fields').disabled=true;
 try{
  await checked((globalThis.Aula?globalThis.Aula.url('/admin/api/exam-mode'):'/admin/api/exam-mode'),{method:'PUT',headers:{'Content-Type':'application/json'},body:JSON.stringify({mode:b.dataset.examMode})});exitPolicyDirty=false;
  node('exam-mode-message').textContent='Modo guardado: '+b.textContent+'.';
 }catch(e){node('exam-mode-message').textContent=e.message;}
 finally{examModeBusy=false;try{renderSebLock(await checked((globalThis.Aula?globalThis.Aula.url('/admin/api/state'):'/admin/api/state')));}catch(e){node('exam-mode-message').textContent=e.message;}}
};
node('seb-method').onchange=()=>{sebKeys[sebMethod]=parseSebKeys();sebMethod=node('seb-method').value;showSebKeys();};
async function refreshSeb(){try{
 const d=await checked((globalThis.Aula?globalThis.Aula.url('/admin/api/seb'):'/admin/api/seb'));
 node('seb-url').value=d.publicUrl;
 sebKeys={CK:d.configKeys||[],BEK:d.browserExamKeys||[]};sebMethod=d.method||'BEK';node('seb-method').value=sebMethod;showSebKeys();
 node('seb-message').textContent='Configuración SEB guardada recargada.';
 renderSebLock(await checked((globalThis.Aula?globalThis.Aula.url('/admin/api/state'):'/admin/api/state')));await refreshSebHistory();
}catch(e){node('seb-message').textContent=e.message;}}
node('seb-form').onsubmit=async e=>{e.preventDefault();if(node('seb-fields').disabled)return;try{sebKeys[sebMethod]=parseSebKeys();await checked((globalThis.Aula?globalThis.Aula.url('/admin/api/seb'):'/admin/api/seb'),{method:'PUT',headers:{'Content-Type':'application/json'},body:JSON.stringify({required:false,publicUrl:node('seb-url').value,method:sebMethod,browserExamKeys:sebKeys.BEK,configKeys:sebKeys.CK})});node('seb-message').textContent='Configuración SEB guardada.';}catch(e){node('seb-message').textContent=e.message;}};
async function refreshSebHistory(){try{const rows=await checked((globalThis.Aula?globalThis.Aula.url('/admin/api/seb/exceptions'):'/admin/api/seb/exceptions'));node('seb-exception-history').replaceChildren(...rows.map(r=>{const li=document.createElement('li');li.textContent=r.name+' · '+new Date(r.at).toLocaleString()+' · '+r.reason;return li;}));}catch(e){node('seb-exception-history').textContent=e.message;}}
node('seb-exception').onsubmit=async e=>{e.preventDefault();const out=node('seb-exception-code');try{const d=await checked((globalThis.Aula?globalThis.Aula.url('/admin/api/seb/exceptions'):'/admin/api/seb/exceptions'),{method:'POST',headers:{'Content-Type':'application/json'},body:JSON.stringify({name:node('seb-exception-name').value,reason:node('seb-exception-reason').value})});out.textContent='Código: '+d.code+' · caduca a las '+new Date(d.expires).toLocaleTimeString();}catch(e){out.textContent=e.message;}};
node('seb-refresh').onclick=refreshSeb;refreshSeb();setInterval(refreshSebHistory,5000);

if(node('lock-on-exit'))node('lock-on-exit').onchange=()=>{exitPolicyDirty=true;};
if(node('save-exit-policy'))node('save-exit-policy').onclick=async()=>{try{await checked((globalThis.Aula?globalThis.Aula.url('/admin/api/exam-exit-policy'):'/admin/api/exam-exit-policy'),{method:'PUT',headers:{'Content-Type':'application/json'},body:JSON.stringify({lockOnExit:node('lock-on-exit').checked})});node('exit-policy-message').textContent='Política de bloqueo guardada.';}catch(e){node('exit-policy-message').textContent=e.message;}finally{exitPolicyDirty=false;try{renderSebLock(await checked((globalThis.Aula?globalThis.Aula.url('/admin/api/state'):'/admin/api/state')));}catch{}}};
