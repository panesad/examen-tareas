let networkView=null,networkRequest=0;
const networkWaiters=new Map();
function updateNetworkTheme(){
 const view=networkView;
 if(view?.ready)view.frame.contentWindow.postMessage({channel:view.channel,action:'theme',dark:document.documentElement.dataset.studentTheme==='dark'},'*');
}
function networkPost(action,request){if(networkView)networkView.frame.contentWindow.postMessage({channel:networkView.channel,action,request},'*');}
function acceptNetwork(text){
 if(!networkView||networkView.id!==currentTaskId||!taskDraft?.work[networkView.id]||typeof text!=='string')return;
 if(text.length>524288)throw Error('La topología supera el tamaño permitido.');
 const current=taskDraft.work[networkView.id];
 if(current.network!==text){current.network=text;markDirty();}
}
window.addEventListener('message',event=>{
 const v=networkView,data=event.data;
 if(!v||event.source!==v.frame.contentWindow||event.origin!=='null'||data?.channel!==v.channel)return;
 try{
  if(data.kind==='ready'){
   v.frame.contentWindow.postMessage({channel:v.channel,action:'init',document:taskDraft.work[v.id].network,dark:document.documentElement.dataset.studentTheme==='dark'},'*');
  }else if(data.kind==='state'){
   acceptNetwork(data.document);if(!v.ready){v.ready=true;updateNetworkTheme();}$('network-status').textContent='Topología activa · guardado automático durante esta sesión.';
   if(data.request&&networkWaiters.has(data.request)){networkWaiters.get(data.request).resolve();networkWaiters.delete(data.request);}
  }else if(data.kind==='error')throw Error(data.message||'No se pudo cargar el laboratorio.');
 }catch(error){$('network-status').textContent=error.message;for(const waiter of networkWaiters.values())waiter.reject(error);networkWaiters.clear();}
});
function loadNetwork(task){
 const panel=$('network-lab');if(!panel)return;
 panel.hidden=task.type!=='network';
 for(const waiter of networkWaiters.values())waiter.reject(Error('Se ha cambiado de tarea.'));networkWaiters.clear();
 if(networkView){networkView.frame.remove();networkView=null;}
 if(task.type!=='network')return;
 const frame=document.createElement('iframe'),channel=Array.from(crypto.getRandomValues(new Uint8Array(16)),b=>b.toString(16).padStart(2,'0')).join('');
 frame.id='network-frame';frame.title='Laboratorio de redes';frame.setAttribute('sandbox','allow-scripts');
 networkView={id:task.id,frame,channel,ready:false};
 $('network-status').textContent='Cargando laboratorio… Si no aparece, el profesor debe ejecutar scripts/setup-network.sh.';
 frame.src=studentUrl('/network/simulator')+'?channel='+channel;$('network-frame-wrap').append(frame);
}
async function syncNetwork(options={}){
 const v=networkView;if(!v||mode!=='network'||options.allowUnready&&!v.ready)return;
 const request=String(++networkRequest);
 await new Promise((resolve,reject)=>{
  const timer=setTimeout(()=>{networkWaiters.delete(request);reject(Error('No se pudo recoger la topología. Espera a que cargue el laboratorio y vuelve a intentar.'));},12000);
  networkWaiters.set(request,{resolve:()=>{clearTimeout(timer);resolve();},reject:e=>{clearTimeout(timer);reject(e);}});
  if(v.ready)networkPost('snapshot',request);
  else{const timerReady=setInterval(()=>{if(networkView!==v){clearInterval(timerReady);return;}if(v.ready){clearInterval(timerReady);networkPost('snapshot',request);}if(!networkWaiters.has(request))clearInterval(timerReady);},100);}
 });
}
window.addEventListener('session-revoked',()=>{if(networkView){networkView.frame.remove();networkView=null;}});

$('network-restore').onclick=()=>recoverTask();
