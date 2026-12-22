// This bridge is inserted inside the simulator's closure by setup-network.py.
const aulaChannel=new URL(location.href).searchParams.get('channel');
let aulaInitialized=false,aulaLast='';
const aulaSend=value=>parent.postMessage({channel:aulaChannel,...value},'*');
function aulaSnapshot(request){
 try{if(noteEdit)finishNoteEdit(true);const document=documentState(),text=JSON.stringify(document);if(text.length>524288)throw Error('La topología supera 512 Ki caracteres. Reduce equipos o notas.');if(request||text!==aulaLast){aulaLast=text;aulaSend({kind:'state',request,document:text});}}
 catch(error){aulaSend({kind:'error',request,message:String(error.message||error)});}
}
function aulaApplyTheme(dark){
 const theme=dark?'dark':'light';
 document.documentElement.dataset.theme=theme;
 colorTheme=theme;
 syncThemeToggle();
}
window.addEventListener('message',event=>{
 if(event.source!==parent||event.origin!==new URL(location.href).origin||event.data?.channel!==aulaChannel)return;
 try{
  if(event.data.action==='init'&&!aulaInitialized){
   const doc=parseDocument2(event.data.document);if(!importLab(doc))throw Error('No se pudo abrir la topología inicial.');aulaLoadPhysical(doc);aulaInitialized=true;
   aulaApplyTheme(event.data.dark===true);
   aulaSnapshot(event.data.request||'initial');
  }else if(event.data.action==='theme'&&aulaInitialized)aulaApplyTheme(event.data.dark===true);
  else if(event.data.action==='snapshot'&&aulaInitialized)aulaSnapshot(event.data.request);
 }catch(error){aulaSend({kind:'error',request:event.data.request,message:String(error.message||error)});}
});
setInterval(()=>{if(aulaInitialized)aulaSnapshot();},750);
const aulaDisabled=new Set(['lab-catalog','files','save-local','save-as','import','export','new-lab']);
document.addEventListener('click',event=>{const button=event.target.closest('[data-action]');if(button&&aulaDisabled.has(button.dataset.action)){event.preventDefault();event.stopImmediatePropagation();}},true);
document.addEventListener('keydown',event=>{if((event.ctrlKey||event.metaKey)&&['s','o','n'].includes(event.key.toLowerCase())){event.preventDefault();event.stopImmediatePropagation();}},true);
aulaSend({kind:'ready'});
