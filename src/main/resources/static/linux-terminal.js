/* The terminal is a same-origin iframe: its dynamic styles stay out of the editor CSP. */
const task=new URLSearchParams(location.search).get('task'),root=(globalThis.Aula?globalThis.Aula.url('/api/student/tasks/'):'/api/student/tasks/')+encodeURIComponent(task)+'/linux';
const terminal=new Terminal({cursorBlink:true,convertEol:false,fontSize:15,scrollback:3000,theme:{background:'#1e1e1e',foreground:'#d4d4d4'},allowProposedApi:false,windowOptions:{},linkHandler:{activate:()=>{}}});
const fit=new FitAddon.FitAddon();terminal.loadAddon(fit);terminal.open(document.getElementById('terminal'));
const status=document.getElementById('terminal-status'),encoder=new TextEncoder();let token='',after=0,sequence=0,generation=0,running=false,connecting=false,pending=Promise.resolve(),pollTimer,stopped=false,practice=false;
async function request(path,value){const r=await examFetch(root+path,value===undefined?{}:{method:'POST',headers:{'Content-Type':'application/json'},body:JSON.stringify(value)});const d=await r.json();if(!r.ok)throw Error(d.error||'No se pudo conectar con Linux.');return d;}
function controls(){for(const id of ['interrupt','restore','reset'])document.getElementById(id).disabled=connecting||!token;document.getElementById('connect').disabled=connecting;document.getElementById('restore').hidden=practice;}
function draw(d){
 if(d.terminal!==token){token=d.terminal;sequence=d.inputSequence;after=0;terminal.reset();}
 if(d.from!==after){terminal.reset();terminal.writeln('[Se ha recortado el historial del terminal. Los archivos se conservan.]');}
 if(d.data)terminal.write(Uint8Array.from(atob(d.data),c=>c.charCodeAt(0)));after=d.next;running=d.running;
 if(!running)status.textContent=d.message||'Terminal finalizado.';controls();
}
async function poll(epoch){
 if(epoch!==generation||stopped)return;
 try{const d=await request('/terminal?'+new URLSearchParams({terminal:token,after}));if(epoch!==generation||stopped)return;draw(d);if(running)status.textContent='Conectado · alumno sin sudo · /home/alumno/trabajo';}
 catch(e){status.textContent=e.message+' · Reconectando…';}
 if(epoch===generation&&!stopped)pollTimer=setTimeout(()=>poll(epoch),250);
}
function enqueue(payload){
 const epoch=generation;
 pending=pending.then(async()=>{
  if(epoch!==generation||!token||!running)return;
  const body={terminal:token,sequence:sequence+1,...payload};
  // A repeated sequence is acknowledged without writing the characters twice.
  let response;
  for(let attempt=0;attempt<2;attempt++){
   try{response=await request('/input',body);break;}catch(e){if(attempt===1){running=false;status.textContent=e.message+' Pulsa reconectar antes de seguir escribiendo.';return;}}
  }
  sequence=response.sequence;
 }).catch(e=>{running=false;status.textContent=e.message;});
 return pending;
}
function resize(){try{fit.fit();if(running)enqueue({cols:Math.max(20,Math.min(300,terminal.cols)),rows:Math.max(5,Math.min(100,terminal.rows))});}catch{}}
async function connect(){
 if(connecting||stopped)return;connecting=true;running=false;controls();generation++;clearTimeout(pollTimer);status.textContent='Abriendo el laboratorio…';
 try{await pending;const d=await request('/start',{});draw(d);sequence=d.inputSequence;resize();terminal.focus();poll(generation);}catch(e){status.textContent=e.message;}
 finally{connecting=false;controls();}
}
terminal.onData(data=>{const bytes=encoder.encode(data);for(let i=0;i<bytes.length;i+=8192)enqueue({data:btoa(String.fromCharCode(...bytes.subarray(i,i+8192)))});});
terminal.onBinary(data=>enqueue({data:btoa(data)}));
document.getElementById('connect').onclick=connect;
document.getElementById('interrupt').onclick=()=>{enqueue({data:'Aw=='});terminal.focus();};
async function reset(restore){
 if(connecting||!confirm(restore?'¿Sustituir todos los archivos de esta tarea por los de tu última entrega? Se cerrarán los procesos del laboratorio.':'¿Borrar los cambios de este laboratorio y recuperar los archivos iniciales del profesor? Se cerrarán sus procesos.'))return;
 generation++;clearTimeout(pollTimer);connecting=true;running=false;controls();status.textContent='Preparando el laboratorio…';
 try{await pending;await request('/reset?restore='+restore,{});token='';after=0;sequence=0;terminal.reset();}
 catch(e){status.textContent=e.message;}
 finally{connecting=false;controls();}
 await connect();
}
document.getElementById('reset').onclick=()=>reset(false);document.getElementById('restore').onclick=()=>reset(true);
new ResizeObserver(resize).observe(document.getElementById('terminal'));
window.addEventListener('beforeunload',()=>{stopped=true;generation++;clearTimeout(pollTimer);});
window.addEventListener('session-revoked',()=>{stopped=true;generation++;clearTimeout(pollTimer);running=false;terminal.dispose();});
if(!/^[a-f0-9]{32}$/.test(task)){status.textContent='Tarea no válida.';}else (async()=>{try{const response=await examFetch((globalThis.Aula?globalThis.Aula.url('/api/student/exam-mode'):'/api/student/exam-mode'));if(!response.ok)throw Error('No se pudo comprobar el modo de acceso.');practice=(await response.json()).mode==='practice';await connect();}catch(e){status.textContent=e.message;}})();
