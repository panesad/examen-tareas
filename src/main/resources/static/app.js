const $=id=>document.getElementById(id);
const javaFiles=[{name:'Main.java',code:'package examen;\n\npublic class Main {\n    public static void main(String[] args) {\n        System.out.println("Hola, mundo");\n    }\n}'}];

let activeJava=0,mode='java',busy=false,frame=null,nonce='',consoleLength=0;
function sourceEditor(){return $(mode==='sql'?'sql-code':mode==='web'?'html':'code');}
function multiAllowed(){const task=typeof taskList==='undefined'?null:taskList.find(t=>t.id===currentTaskId);return task?.resources?.multipleFiles??['java','python'].includes(mode);}
function saveJava(){if(['java','python','sql','web'].includes(mode)&&javaFiles[activeJava])javaFiles[activeJava].code=sourceEditor().value;}
function tabs(){const host=$('java-tabs');host.setAttribute('aria-label','Archivos de la tarea');host.replaceChildren();javaFiles.forEach((f,i)=>{const b=document.createElement('button');b.textContent=f.name;b.setAttribute('role','tab');b.setAttribute('aria-selected',String(i===activeJava));b.onclick=()=>{saveJava();activeJava=i;closeFileForm();if(['sql','web'].includes(mode)&&typeof clearAnalysis==='function')clearAnalysis();showJava();};host.append(b);});$('add-file').disabled=!multiAllowed()||javaFiles.length>=10;$('rename-file').disabled=protectedFile();$('delete-file').disabled=protectedFile();const label=mode==='sql'?document.querySelector('#sql-code-heading label'):mode==='web'?document.querySelector('#html-heading label'):$('code-label');if(label)label.textContent=multiAllowed()?'Activo: '+javaFiles[activeJava].name:({java:'Código Java',python:'Código Python',sql:'Script SQL',web:'HTML'}[mode]);}
function initialSources(){const task=typeof taskList==='undefined'?null:taskList.find(t=>t.id===currentTaskId);return task?.initialWork?.files||[{name:({python:'main.py',java:'Main.java',sql:'main.sql',web:'index.html'}[mode]),code:mode==='sql'?(task?.initialWork?.code||''):mode==='web'?(task?.initialWork?.html||''):mode==='java'?'package examen;\n\npublic class Main {\n    public static void main(String[] args) {\n\n    }\n}\n':''}];}
function protectedFile(){return initialSources().some(f=>f.name===javaFiles[activeJava]?.name);}
function showJava(){sourceEditor().value=javaFiles[activeJava].code;tabs();if(typeof updateInitialButtons==='function')updateInitialButtons();if(typeof refreshLineNumbers==='function')refreshLineNumbers();}
function fileName(){let n=$('filename').value.trim(),extension=({python:'.py',java:'.java',sql:'.sql',web:'.html'}[mode]);if(n&&!n.endsWith(extension))n+=extension;if(mode==='java'&&n.toLowerCase()==='entorno.java')throw Error('Entorno.java está reservado.');if(mode==='python'&&n==='__init__.py')throw Error('No se utiliza __init__.py en estos módulos.');if(n.length>80)throw Error('Nombre demasiado largo (máximo 80 caracteres).');if(!(['sql','web'].includes(mode)?new RegExp('^[A-Za-z_][A-Za-z0-9_-]*\\'+extension+'$'):mode==='python'?/^[A-Za-z_][A-Za-z0-9_]*\.py$/:/^[A-Za-z_][A-Za-z0-9_]*\.java$/).test(n))throw Error('Usa un nombre de archivo sin espacios ni rutas.');if(javaFiles.some((f,i)=>f.name.toLowerCase()===n.toLowerCase()&&(i!==activeJava||action==='add')))throw Error('Ya existe un archivo con ese nombre.');return n;}
let action='add',fileTrigger;
function closeFileForm(){const form=$('java-file-form');if(form)form.hidden=true;}
function openFileForm(next,trigger){
 action=next;fileTrigger=trigger;$('filename').placeholder=({java:'Persona.java',python:'persona.py',sql:'consulta.sql',web:'pagina.html'}[mode]);
 $('filename-label').textContent=next==='add'?'Nuevo archivo':'Renombrar archivo';
 $('file-apply').textContent=next==='add'?'Crear':'Renombrar';
 $('filename-error').textContent='';
 $('filename').value=next==='add'?'':javaFiles[activeJava].name;
 $('java-file-form').hidden=false;$('filename').focus();$('filename').select();
}
$('add-file').onclick=()=>openFileForm('add',$('add-file'));
$('rename-file').onclick=()=>{if(!protectedFile())openFileForm('rename',$('rename-file'));};
$('file-cancel').onclick=()=>{closeFileForm();fileTrigger?.focus();};
$('java-file-form').onkeydown=e=>{if(e.key==='Escape'){e.preventDefault();$('file-cancel').click();}};
$('java-file-form').onsubmit=e=>{
 e.preventDefault();if(!['java','python','sql','web'].includes(mode)||!multiAllowed())return;
 try{
  const name=fileName();saveJava();
  if(action==='add'){
   if(javaFiles.length>=10)throw Error('Máximo 10 archivos.');
   javaFiles.push({name,code:mode!=='java'?'':'package examen;\n\npublic class '+name.slice(0,-5)+' {\n\n}\n'});
   activeJava=javaFiles.length-1;showJava();
  }else{
   if(protectedFile())return;
   javaFiles[activeJava].name=name;tabs();
   $('status').textContent='Archivo renombrado. Revisa las referencias y los imports del archivo.';
  }
  closeFileForm();sourceEditor().focus();if(typeof markDirty==='function')markDirty();
 }catch(error){$('filename-error').textContent=error.message;}
};
$('delete-file').onclick=()=>{if(protectedFile())return;if(!confirm(`¿Eliminar ${javaFiles[activeJava].name}? Se perderá su contenido.`))return;javaFiles.splice(activeJava,1);activeJava=0;closeFileForm();showJava();if(typeof markDirty==='function')markDirty();};
let previewPages=null,previewImages=null,previewPageRevision=0;
function closePreview(){if(frame)frame.remove();frame=null;nonce='';previewPages=null;previewImages=null;if(typeof updatePreviewLayout==='function')updatePreviewLayout();}
function previewTarget(href){if(typeof href!=='string'||/^[a-z][a-z0-9+.-]*:|^\/|\\|[\x00-\x20]/i.test(href))return null;const match=href.match(/^(?:\.\/)?([A-Za-z_][A-Za-z0-9_-]*\.html)(?:\?[^#]*)?(?:#(.*))?$/);return match&&previewPages?.has(match[1])?{name:match[1],hash:match[2]||''}:null;}
function showPreviewPage(name,hash=''){if(!frame||!previewPages?.has(name))return;const doc=previewPages.get(name)+(hash?'<script>addEventListener("load",()=>document.getElementById('+JSON.stringify(decodeURIComponent(hash)).replace(/</g,'\\u003c')+')?.scrollIntoView());<\/script>':'');frame.onload=()=>{frame.contentWindow.postMessage({kind:'render',doc,images:previewImages},'*');frame.onload=null;};frame.src=(globalThis.Aula?globalThis.Aula.url('/preview.html'):'/preview.html')+'?page='+(++previewPageRevision);}
$('stop').onclick=closePreview;

function confirmUnload(e){e.preventDefault();e.returnValue='';}
window.addEventListener('beforeunload',confirmUnload);
window.addEventListener('session-revoked',()=>window.removeEventListener('beforeunload',confirmUnload));
$('run').onclick=async()=>{if(busy)return;if(mode==='sql'){busy=true;$('run').disabled=true;$('task').disabled=true;try{
 const editor=$('sql-code'),{value,selectionStart,selectionEnd}=editor;
 const sql=selectionStart===selectionEnd?value:value.slice(selectionStart,selectionEnd);
 await runSql(sql);
}finally{busy=false;$('run').disabled=false;$('task').disabled=false;}return;}if(mode==='web'){busy=true;$('run').disabled=true;$('task').disabled=true;try{await preview();}catch(e){$('status').textContent=e.message;}finally{busy=false;$('run').disabled=false;$('task').disabled=false;}return;}saveJava();const payload=mode==='java'?{taskId:currentTaskId,files:javaFiles.map(f=>({...f})),stdin:$('stdin').value}:{taskId:currentTaskId,files:javaFiles.map(f=>({...f})),code:javaFiles[0].code,stdin:$('stdin').value};await runProgram(payload);};
async function preview(){const response=await examFetch(studentUrl('/images-bundle'));if(!response.ok)throw Error('No se pudo cargar el catálogo.');const images=(await response.json()).images||{};closePreview();consoleLength=0;$('output').textContent='';nonce=Array.from(crypto.getRandomValues(new Uint8Array(16)),byte=>byte.toString(16).padStart(2,'0')).join('');const policy="default-src 'none'; script-src 'unsafe-inline'; style-src 'unsafe-inline'; img-src data:; font-src data:; connect-src 'none'; frame-src 'none'; object-src 'none'; base-uri 'none'; form-action 'none'";
const bridge=`(()=>{addEventListener('click',e=>{const a=e.target.closest?.('a[href]');if(!a)return;const href=a.getAttribute('href');if(href?.startsWith('#'))return;e.preventDefault();parent.postMessage({kind:'exam-navigate',token:${JSON.stringify(nonce)},href},'*');});const send=(s)=>parent.postMessage({kind:'exam-console',token:${JSON.stringify(nonce)},text:s},'*');let count=0;const emit=s=>{if(count++<200)send(s.slice(0,2000));};for(const k of ['log','warn','error','info'])console[k]=(...a)=>emit(k+': '+a.map(x=>{try{return typeof x==='string'?x:JSON.stringify(x)}catch{return String(x)}}).join(' '));addEventListener('error',e=>emit('Error: '+e.message));addEventListener('unhandledrejection',e=>emit('Error: '+String(e.reason)));})();`;
const escapeScript=s=>s.replace(/<\/script/gi,'<\\/script');const css=PreviewImages.css($('css').value,images).replace(/<\/style/gi,'<\\/style');
frame=document.createElement('iframe');frame.setAttribute('sandbox','allow-scripts');frame.setAttribute('referrerpolicy','no-referrer');frame.title='Resultado HTML, CSS y JavaScript';previewImages=images;saveJava();previewPages=new Map(javaFiles.map(file=>[file.name,`<!doctype html><html><head><meta charset="utf-8"><meta http-equiv="Content-Security-Policy" content="${policy}"><script>${escapeScript(bridge+";("+PreviewImages.install.toString()+")();")}<\/script><style>${css}</style></head><body>${PreviewImages.html(file.code,images)}<script>${escapeScript($('js').value)}<\/script></body></html>`]));$('preview').append(frame);if(typeof updatePreviewLayout==='function')updatePreviewLayout();showPreviewPage(javaFiles[activeJava].name);$('status').textContent='Vista previa actualizada. Sin acceso a recursos externos.';}
window.addEventListener('message',e=>{if(frame&&e.source===frame.contentWindow&&e.data?.kind==='exam-navigate'&&e.data.token===nonce){const target=previewTarget(e.data.href);if(target){try{showPreviewPage(target.name,target.hash);}catch{}}return;}if(!frame||e.source!==frame.contentWindow||e.data?.kind!=='exam-console'||e.data.token!==nonce||typeof e.data.text!=='string')return;const text=e.data.text.slice(0,2000)+'\n';if(consoleLength+text.length>65536)return;consoleLength+=text.length;$('output').textContent+=text;});

// Visibility only: Web preview and drafts continue to read all three editors.
const webEditorToggles=[...document.querySelectorAll('#web-editor-controls input')];
function updateWebEditorVisibility(){
 const grid=$('web-editors');
 if(!grid)return;
 const visible=webEditorToggles.filter(toggle=>toggle.checked).length;
 grid.dataset.visible=String(visible);
 for(const toggle of webEditorToggles){
  $(toggle.dataset.editor).closest('.web-editor').hidden=!toggle.checked;
 }
 if(typeof refreshLineNumbers==='function')refreshLineNumbers();
}
for(const toggle of webEditorToggles)toggle.addEventListener('change',updateWebEditorVisibility);
updateWebEditorVisibility();
