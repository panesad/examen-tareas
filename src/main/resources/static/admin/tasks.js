let adminTasks=[],editingTask=null;
const resourceOptions=["multipleFiles","glossary","statementImages","initial","files","webImages","scratch","database","diagram","tables","procedures","initialResource","statementMarkdown","glossaryMarkdown"];
const taskPath=suffix=>(globalThis.Aula?globalThis.Aula.url('/admin/api/tasks/'):'/admin/api/tasks/')+encodeURIComponent(editingTask.id)+suffix;
async function tasksState(){if(taskBusy)return;try{const d=await checked((globalThis.Aula?globalThis.Aula.url('/admin/api/state'):'/admin/api/state'));if(taskBusy)return;updateTaskGroupFilter(d.config.groups);const locked=d.config.open||d.sessions.length>0;node('task-fields').disabled=locked;node('save-tasks').disabled=node('delete-tasks').disabled=locked;node('tasks-lock').textContent=locked?'Edición bloqueada: cierra admisiones y espera a que no queden sesiones activas.':'Edición disponible. Las admisiones permanecerán cerradas hasta que las abras.';}catch(e){node('tasks-message').textContent=e.message;}}
const pickedTasks=new Set();
function taskDraft(id){return JSON.parse(sessionStorage.getItem(draftPrefix+id)||'null');}
function markTask(id,changes){sessionStorage.setItem(draftPrefix+id,JSON.stringify(changes||taskDraft(id)||{}));renderTaskList();}
function matchesTaskFilters(task){
 const type=node('task-type-filter').value,group=node('task-group-filter').value;
 if(type&&task.type!==type)return false;
 if(!group)return true;
 const allowedTypes=node('new-task-type').options;
 return Array.from(allowedTypes).some(option=>option.value===task.type)
  &&(task.allGroups||task.groupIds?.includes(group));
}
function visibleAdminTasks(){
 return adminTasks.filter(matchesTaskFilters).sort((a,b)=>(taskDraft(a.id)?.name||a.name).localeCompare(taskDraft(b.id)?.name||b.name,'es')||a.id.localeCompare(b.id));
}
function applyTaskFilters(){
 if(editingTask&&!adminTasks.some(task=>task.id===editingTask.id&&matchesTaskFilters(task)))closeTask();
 renderTaskList();
}
function updateTaskGroupFilter(groups){
 const filter=node('task-group-filter'),selected=filter.value;
 const options=[['','Todos los grupos'],...groups.map(group=>[group.id,group.name])];
 if(options.length===filter.options.length&&options.every(([id,name],i)=>filter.options[i].value===id&&filter.options[i].text===name))return;
 filter.replaceChildren(...options.map(([id,name])=>new Option(name,id)));
 filter.value=options.some(([id])=>id===selected)?selected:'';
 applyTaskFilters();
}
node('task-type-filter').onchange=applyTaskFilters;
node('task-group-filter').onchange=applyTaskFilters;
node('new-task-type').addEventListener('classroomtypeschange',applyTaskFilters);
function renderTaskList(){
 const list=node('task-list');list.replaceChildren();
 for(const t of visibleAdminTasks()){
  const row=document.createElement('div'),pick=document.createElement('input'),b=document.createElement('button');
  row.className='task-list-item';pick.type='checkbox';pick.checked=pickedTasks.has(t.id);pick.setAttribute('aria-label','Seleccionar '+t.name);
  pick.onchange=()=>{if(pick.checked)pickedTasks.add(t.id);else pickedTasks.delete(t.id);syncTaskPick();};
  b.type='button';const draft=taskDraft(t.id);b.textContent=(draft?.name||t.name)+' · '+t.type+(draft?' · Sin guardar':'');
  b.onclick=()=>selectTask(t);row.append(pick,b);list.append(row);
 }
 syncTaskPick();
}
function syncTaskPick(){const visible=visibleAdminTasks(),all=node('pick-all-tasks');all.checked=visible.length>0&&visible.every(t=>pickedTasks.has(t.id));all.indeterminate=!all.checked&&visible.some(t=>pickedTasks.has(t.id));all.disabled=visible.length===0;const outside=adminTasks.filter(t=>pickedTasks.has(t.id)&&!visible.some(v=>v.id===t.id)).length;node('task-selection-info').textContent=pickedTasks.size+' seleccionadas'+(outside?' · '+outside+' fuera del filtro':'');}
node('pick-all-tasks').onchange=e=>{for(const t of visibleAdminTasks())if(e.target.checked)pickedTasks.add(t.id);else pickedTasks.delete(t.id);renderTaskList();};
function closeTask(){editingTask=null;for(const id of ['edit-task','task-resources','task-statement-images','task-database','task-spring'])node(id).hidden=true;}
node('close-task').onclick=closeTask;
async function refreshTasks(){try{adminTasks=await checked((globalThis.Aula?globalThis.Aula.url('/admin/api/tasks'):'/admin/api/tasks'));for(const id of pickedTasks)if(!adminTasks.some(t=>t.id===id))pickedTasks.delete(id);renderTaskList();if(editingTask&&!adminTasks.some(t=>t.id===editingTask.id))closeTask();await tasksState();}catch(e){node('tasks-message').textContent=e.message;}}
async function selectTask(t){t={...t,...taskDraft(t.id)};editingTask=t;if(typeof loadLocalOptions==='function')loadLocalOptions(t);node('edit-task').hidden=false;node('task-name').value=t.name;node('task-statement').value=t.statement;node('task-glossary').value=t.glossary||'';renderInitial(t);loadResourceOptions(t);for(const field of ['statement','glossary'])if(node('preview-'+field+'-content')){node('preview-'+field+'-content').hidden=true;node('preview-'+field)?.setAttribute('aria-expanded','false');}node('task-access').open=false;renderTaskGroups(t);if(typeof loadQuizEditor==='function')loadQuizEditor(t);node('task-kind').textContent=t.type.toUpperCase()+' · '+t.name;renderResourceOptions();if(['sql','network'].includes(t.type)&&t.resources?.initialResource==null){
 try{
  const data=await taskResource(taskPath(t.type==='sql'?'/sql':'/network-initial'));
  if(editingTask!==t)return;
  if(taskDraft(t.id)?.resources?.initialResource==null){
   node('opt-initialResource').checked=t.type==='sql'?!!(data.ready||data.script):data.length>0;
   renderResourceOptions();
  }
 }catch(e){if(editingTask!==t)return;node('tasks-message').textContent=e.message;}
}if(typeof loadSpringAdmin==='function')await loadSpringAdmin(t);node('resource-file').value='';node('resource-content').textContent='';const details={web:['Imágenes de esta tarea','.png,.jpg,.jpeg,.webp','PNG, JPEG o WebP; 2 MiB por imagen, hasta 50 y 10 MiB en total.'],java:['Archivos iniciales de esta tarea','.txt,.csv,.json,.xml,.log,.properties','Texto UTF-8, 256 KiB por archivo; hasta 30 y 1 MiB en total. Solo lectura para los alumnos.'],sql:['Script inicial de esta tarea','.sql','Script UTF-8 hasta 1 MiB. CREATE TABLE, INSERT INTO…VALUES y ALTER TABLE, sin USE ni CREATE DATABASE. Se valida antes de sustituir el anterior.']};details.python=details.java;details.network=['Topología inicial de redes','.yaml,.yml,.json','Exportación del simulador en YAML o JSON. Máximo 100 equipos, 300 enlaces y 512 Ki caracteres. Sin archivo comienza vacía. Se guarda con la tarea; el CSV no incluye la topología.'];details.linux=['Archivos iniciales del laboratorio Linux','.zip','Un ZIP con carpetas y archivos, sin enlaces: máximo 10 MiB descomprimidos y 1000 entradas. Cada alumno podrá modificar su copia en /home/alumno/trabajo. Sin ZIP, la carpeta comienza vacía. El ZIP se guarda con la tarea; no se incluye en el CSV.'];if(details[t.type]){const [title,accept,help]=details[t.type];node('resource-title').textContent=title;node('resource-file').accept=accept;node('resource-help').textContent=help;if(!node('task-resources').hidden)await refreshResources();}if(t.resources?.statementImages)await refreshStatementImages();if(['java','python','spring'].includes(t.type)&&node('opt-database').checked)await refreshDatabase();}
async function refreshResources(){const selected=editingTask,path=taskPath('');try{node('resource-list').replaceChildren();if(selected.type==='sql'){const d=await taskResource(path+'/sql');if(editingTask!==selected)return;node('resource-content').textContent=d.script||'Sin script inicial.';return;}const kind=selected.type==='web'?'images':selected.type==='linux'?'linux-initial':selected.type==='network'?'network-initial':'java-files',list=await taskResource(path+'/'+kind);if(editingTask!==selected)return;for(const item of list){const name=item.name||item.path,card=document.createElement('article'),title=document.createElement('code');title.textContent=name;card.append(title);if(kind==='images'){const img=resourceThumbnail(item.file,path+'/images/'+encodeURIComponent(name),name);card.className='image-card';card.prepend(img);}else if(kind==='network-initial'){const info=document.createElement('p');info.textContent=item.file?'Topología pendiente de guardar':'Topología inicial guardada';card.append(info);const view=document.createElement('button');view.type='button';view.textContent='Ver documento';view.onclick=async()=>{node('resource-content').textContent=item.file?await item.file.text():item.document;};card.append(view);}else if(kind==='linux-initial'){const info=document.createElement('p');info.textContent=item.file?'ZIP pendiente de guardar':item.entries?.length+' entradas';card.append(info);if(item.entries){const paths=document.createElement('pre');paths.textContent=item.entries.join('\n');card.append(paths);}}else{const view=document.createElement('button');view.type='button';view.textContent='Ver contenido';view.onclick=async()=>{try{const d=await taskResource(path+'/java-files/content?'+new URLSearchParams({path:name}));if(editingTask===selected)node('resource-content').textContent=d.text;}catch(e){node('tasks-message').textContent=e.message;}};card.append(view);}const del=document.createElement('button');del.type='button';del.textContent='Eliminar';del.onclick=async()=>{if(!confirm('¿Eliminar '+name+'?'))return;try{await taskResource(path+'/'+kind+'/'+encodeURIComponent(name),{method:'DELETE'});await refreshResources();}catch(e){node('tasks-message').textContent=e.message;}};card.append(del);node('resource-list').append(card);}}catch(e){node('tasks-message').textContent=e.message;}}
node('create-task').onsubmit=async e=>{e.preventDefault();try{const t=await checked((globalThis.Aula?globalThis.Aula.url('/admin/api/tasks'):'/admin/api/tasks'),{method:'POST',headers:{'Content-Type':'application/json'},body:JSON.stringify({name:node('new-task-name').value,type:node('new-task-type').value})});node('new-task-name').value='';if(node('task-type-filter').value&&node('task-type-filter').value!==t.type)node('task-type-filter').value=t.type;await refreshTasks();await selectTask(t);node('tasks-message').textContent='Tarea creada.';}catch(e){node('tasks-message').textContent=e.message;}};
function formTask(){return {quiz:typeof quizForm==='function'?quizForm():editingTask.quiz,name:node('task-name').value,statement:node('task-statement').value,glossary:node('task-glossary').value,resources:Object.fromEntries(resourceOptions.map(k=>[k,node('opt-'+k).checked])),initial:{code:node('task-initial-code').value,html:node('task-initial-html').value,css:node('task-initial-css').value,js:node('task-initial-js').value,files:editingTask&&['java','python','sql','web'].includes(editingTask.type)?readInitialFiles():[]},allGroups:node('task-all-groups').checked,groupIds:node('task-all-groups').checked?[]:Array.from(node('task-groups').querySelectorAll('input:checked')).map(b=>b.value)};}
node('edit-task').oninput=()=>{if(editingTask)markTask(editingTask.id,formTask());};
node('edit-task').addEventListener('change',()=>{if(editingTask)markTask(editingTask.id,formTask());});
async function saveOne(id){
 const changes=taskDraft(id);
 if(changes?.name!==undefined){if(!changes.resources?.multipleFiles&&changes.initial?.files?.length)throw Error('No puedes desactivar «Múltiples archivos» mientras haya archivos iniciales adicionales. Elimínalos de la configuración o conserva la opción activada.');
  if(editingTask?.id===id&&editingTask.type==='local'){
   if(!readLocalOptions)throw Error('Las opciones de Terminal local aún no están disponibles.');
   changes.localOptions=await readLocalOptions();
  }
  await checked((globalThis.Aula?globalThis.Aula.url('/admin/api/tasks/'):'/admin/api/tasks/')+encodeURIComponent(id),{method:'PUT',headers:{'Content-Type':'application/json'},body:JSON.stringify(changes)});
 }
 await saveDraftFiles(id);
 sessionStorage.removeItem(draftPrefix+id);
}
async function taskAction(run){
 const fields=node('task-fields'),bar=['save-tasks','delete-tasks','refresh-tasks'].map(node);
 fields.disabled=true;bar.forEach(b=>b.disabled=true);taskBusy=true;
 try{await run();}
 catch(e){node('tasks-message').textContent=e.message;}
 finally{taskBusy=false;await refreshTasks();bar[2].disabled=false;}
}
let taskBusy=false;
node('edit-task').onsubmit=e=>{e.preventDefault();const id=editingTask.id;return taskAction(async()=>{
 markTask(id,formTask());await saveOne(id);await refreshTasks();await selectTask(adminTasks.find(t=>t.id===id));node('tasks-message').textContent='Tarea guardada.';
});};
node('save-tasks').onclick=()=>taskAction(async()=>{
 const pending=adminTasks.filter(t=>taskDraft(t.id));
 for(const t of pending){
  const d=taskDraft(t.id);if(d.name===undefined)continue;
  if(!d.name.trim()||d.name.length>120||/[\x00-\x1f\x7f-\x9f]/.test(d.name))throw Error('Nombre no válido en '+t.name+'.');
  if(d.statement.length>32768||d.glossary.length>32768||Object.values(d.initial).some(x=>x.length>65536))throw Error('Texto demasiado largo en '+t.name+'.');
  if(!d.allGroups&&d.groupIds.some(id=>!savedGroups.some(g=>g.id===id)))throw Error('Vuelve a seleccionar los grupos de '+t.name+'.');
 }
 let count=0;
 for(const t of pending){try{await saveOne(t.id);count++;}catch(e){throw Error(count+' guardadas. '+t.name+': '+e.message);}}
 node('tasks-message').textContent=count+' tareas guardadas.';
});
async function removeTask(id){
 await checked((globalThis.Aula?globalThis.Aula.url('/admin/api/tasks/'):'/admin/api/tasks/')+encodeURIComponent(id),{method:'DELETE'});
 await draftFiles(id,[]);sessionStorage.removeItem(draftPrefix+id);pickedTasks.delete(id);
}
node('delete-tasks').onclick=()=>{
 const selected=adminTasks.filter(t=>pickedTasks.has(t.id));
 if(!selected.length||!confirm('¿Eliminar estas tareas y sus recursos? Las entregas se conservan. '+selected.map(t=>t.name).join(', ')))return;
 return taskAction(async()=>{for(const t of selected)await removeTask(t.id);});
};
node('delete-task').onclick=async()=>{if(!confirm('¿Eliminar esta tarea y sus recursos? Las entregas existentes se conservan.'))return;try{await removeTask(editingTask.id);await refreshTasks();}catch(e){node('tasks-message').textContent=e.message;}};
node('upload-resource').onsubmit=async e=>{e.preventDefault();const t=editingTask;try{const body=new FormData();body.append('file',node('resource-file').files[0]);await taskResource(taskPath('/'+({web:'images',java:'java-files',python:'java-files',sql:'sql',linux:'linux-initial',network:'network-initial'}[t.type])),{method:'POST',body});node('resource-file').value='';await refreshResources();node('tasks-message').textContent='Archivo añadido al borrador.';}catch(e){node('tasks-message').textContent=e.message;}};
node('refresh-tasks').onclick=async()=>{
 const pending=Object.keys(sessionStorage).filter(k=>k.startsWith(draftPrefix));
 if(pending.length&&!confirm('¿Descartar los cambios sin guardar en todas las tareas?'))return;
 await taskAction(async()=>{for(const key of pending){await draftFiles(key.slice(draftPrefix.length),[]);sessionStorage.removeItem(key);}closeTask();});
};

function renderTaskGroups(t){node('task-all-groups').checked=t.allGroups!==false;node('task-groups').replaceChildren();for(const g of savedGroups){const label=document.createElement('label'),b=document.createElement('input');b.type='checkbox';b.value=g.id;b.checked=(t.groupIds||[]).includes(g.id);label.append(b,document.createTextNode(' '+g.name));node('task-groups').append(label);}updateTaskGroupControls();}
function updateTaskGroupControls(){for(const b of node('task-groups').querySelectorAll('input'))b.disabled=node('task-all-groups').checked;}
node('task-all-groups').onchange=updateTaskGroupControls;

function renderInitial(t){const initial=t.initial;node('initial-program').hidden=t.type==='web';node('initial-web').hidden=t.type!=='web';node('initial-language').textContent=t.type==='java'?'· Main.java':t.type==='python'?'· main.py':'· '+t.type;node('task-initial-code').value=initial?.code??(t.type==='java'?'package examen;\n\npublic class Main {\n    public static void main(String[] args) {\n\n    }\n}\n':'');for(const key of ['html','css','js'])node('task-initial-'+key).value=initial?.[key]||'';renderInitialFiles(initial?.files||[]);if(typeof refreshLineNumbers==='function')refreshLineNumbers();}

function loadResourceOptions(task){
 const flags=task.resources||{glossary:true,initial:true,files:true,webImages:true};
 for(const key of resourceOptions)node('opt-'+key).checked=key==='tables'?flags[key]!==false:!!flags[key];
}
function renderResourceOptions(){
 if(!editingTask)return;
 if(typeof refreshMarkdownPreviews==='function')refreshMarkdownPreviews();
 const type=editingTask.type,files=type==='java'||type==='python';const multiple=node('opt-multipleFiles').checked,extras=readInitialFiles().length;node('opt-multipleFiles').parentElement.hidden=!['java','python','sql','web'].includes(type);node('initial-source-files').hidden=!['java','python','sql','web'].includes(type)||(!extras&&(!multiple||!node('opt-initial').checked));node('initial-add-file').hidden=node('initial-new-name').parentElement.hidden=!multiple;
 node('task-spring').hidden=type!=='spring';
 node('task-glossary-box').hidden=!node('opt-glossary').checked;
 node('initial-program').hidden=!node('opt-initial').checked||type==='web'||type==='test'||type==='linux'||type==='network'||type==='spring'||type==='local';node('opt-initial').parentElement.hidden=type==='test'||type==='linux'||type==='network'||type==='spring'||type==='local';
 node('initial-web').hidden=!node('opt-initial').checked||type!=='web';
 node('opt-procedures-label').hidden=type!=='sql';
 node('opt-database-label').hidden=!files&&type!=='spring';node('opt-diagram-label').hidden=type!=='sql';node('opt-tables-label').hidden=type!=='sql';node('task-database').hidden=(!files&&type!=='spring')||!node('opt-database').checked;node('database-clear-script').hidden=type!=='spring';node('database-help').textContent=type==='spring'?'Script opcional. Sin script se crea una base vacía para Hibernate. Con script, el esquema se prepara una vez por sesión. Configura ddl-auto en el application.properties protegido: update para entidades o validate para un esquema preparado. create/create-drop pueden borrar los datos en cada arranque.':'Carga el script inicial. Las variables de conexión se proporcionan al ejecutar; añade los ejemplos que necesites al glosario.';
 const setup=type==='sql'||type==='network';
 node('opt-initialResource-label').hidden=!setup;
 node('initial-resource-label').textContent=type==='network'?'Topología inicial':'Script inicial de BBDD';
 node('opt-files-label').hidden=!files;node('opt-webImages-label').hidden=type!=='web';
 node('task-resources').hidden=setup?!node('opt-initialResource').checked:type==='linux'?false:type==='web'?!node('opt-webImages').checked:files?!node('opt-files').checked:true;
 node('task-statement-images').hidden=!node('opt-statementImages').checked;
}
for(const key of resourceOptions)node('opt-'+key).onchange=()=>{
 renderResourceOptions();
 if(key==='database'&&node('opt-database').checked)refreshDatabase();
 if(key==='statementImages'&&node('opt-'+key).checked)refreshStatementImages();
 if((['files','webImages','initialResource'].includes(key))&&node('opt-'+key).checked)refreshResources();
};
async function refreshStatementImages(){
 const task=editingTask,path=taskPath('/statement-images'),host=node('statement-image-list');
 try{
  const items=await taskResource(path);if(editingTask!==task)return;
  host.replaceChildren();
  items.forEach((item,index)=>{
   const card=document.createElement('article'),caption=document.createElement('p');
   const ext=item.name.split('.').at(-1);
   const preview=/^(pdf|md|txt)$/.test(ext)?document.createElement('strong'):resourceThumbnail(item.file,path+'/'+encodeURIComponent(item.name),item.name);
   if(preview.tagName==='STRONG'){preview.className='statement-document-icon';preview.textContent=ext.toUpperCase();}
   card.className='image-card';caption.textContent=item.name;card.append(preview,caption);
   const button=(label,action,disabled=false)=>{const b=document.createElement('button');b.type='button';b.textContent=label;b.disabled=disabled;b.onclick=async()=>{try{await action();if(editingTask===task)await refreshStatementImages();}catch(e){node('tasks-message').textContent=e.message;}};card.append(b);};
   for(const [delta,label] of [[-1,'Subir posición'],[1,'Bajar posición']])button(label,()=>{const names=items.map(x=>x.name),other=index+delta;[names[index],names[other]]=[names[other],names[index]];return taskResource(path,{method:'PUT',headers:{'Content-Type':'application/json'},body:JSON.stringify(names)});},index+delta<0||index+delta>=items.length);
   button('Eliminar',async()=>{if(confirm('¿Eliminar '+item.name+'?'))await taskResource(path+'/'+encodeURIComponent(item.name),{method:'DELETE'});});
   host.append(card);
  });
 }catch(e){node('tasks-message').textContent=e.message;}
}
node('upload-statement-image').onsubmit=async event=>{
 event.preventDefault();try{const file=node('statement-image-file'),body=new FormData();body.append('file',file.files[0]);await taskResource(taskPath('/statement-images'),{method:'POST',body});file.value='';await refreshStatementImages();}catch(e){node('tasks-message').textContent=e.message;}
};

// Duplicate the saved task; leave the original task and its draft untouched.
const taskJson=(method,value)=>({method,headers:{'Content-Type':'application/json'},body:JSON.stringify(value)});
async function copyTaskResources(from,to,type,resources){
 async function upload(kind,name,blob){
  const body=new FormData();body.append('file',blob,name);
  await checked(to+'/'+kind,{method:'POST',body});
 }
 for(const kind of ['statement-images',...(type==='web'?['images']:[])]){
  const names=[];
  for(const item of await checked(from+'/'+kind)){
   const response=await examFetch(from+'/'+kind+'/'+encodeURIComponent(item.name));
   if(!response.ok)throw Error('No se pudo leer '+item.name+'.');
   await upload(kind,item.name,await response.blob());names.push(item.name);
  }
  if(kind==='statement-images'&&names.length>1)await checked(to+'/'+kind,taskJson('PUT',names));
 }
 if(type==='java'||type==='python'){
  for(const item of await checked(from+'/java-files')){
   const name=item.name||item.path;
   const data=await checked(from+'/java-files/content?'+new URLSearchParams({path:name}));
   if(data.truncated)throw Error('El archivo «'+name+'» supera el límite de copia del panel.');
   await upload('java-files',name,new Blob([data.text],{type:'text/plain'}));
  }
 }
 if(type==='spring'){const p=await checked(from+'/spring-project');await checked(to+'/spring-project/full',taskJson('PUT',p));}
 if(type==='linux'){const items=await checked(from+'/linux-initial');if(items.length){const response=await examFetch(from+'/linux-initial/download');if(!response.ok)throw Error('No se pudo leer el ZIP Linux.');await upload('linux-initial','initial.zip',await response.blob());}}
 if(type==='network'){const items=await checked(from+'/network-initial');if(items.length){const response=await examFetch(from+'/network-initial/download');if(!response.ok)throw Error('No se pudo leer la topología inicial.');await upload('network-initial','initial.json',await response.blob());}}
 if(type==='sql'||resources?.database){
  const data=await checked(from+'/sql');
  if(data.ready)await upload('sql','initial.sql',new Blob([data.script],{type:'text/plain'}));
 }
}
function duplicateTaskName(source,list){
 const taken=new Set(list.map(t=>t.name.toLocaleLowerCase('es')));
 for(let i=1;;i++){
  const suffix=i===1?' (copia)':' (copia '+i+')',name=source.name.slice(0,120-suffix.length)+suffix;
  if(!taken.has(name.toLocaleLowerCase('es')))return name;
 }
}
node('duplicate-task').onclick=()=>taskAction(async()=>{
 const sourceId=editingTask.id,list=await checked((globalThis.Aula?globalThis.Aula.url('/admin/api/tasks'):'/admin/api/tasks')),source=list.find(t=>t.id===sourceId);
 if(!source)throw Error('La tarea original ya no existe.');
 if(list.length>=30)throw Error('Máximo 30 tareas.');
 const name=duplicateTaskName(source,list);
 if(taskDraft(sourceId)&&!confirm('Se duplicará la versión guardada. Los cambios sin guardar seguirán en el borrador original. ¿Continuar?'))return;
 const copy=await checked((globalThis.Aula?globalThis.Aula.url('/admin/api/tasks'):'/admin/api/tasks'),taskJson('POST',{name,type:source.type}));
 const from=(globalThis.Aula?globalThis.Aula.url('/admin/api/tasks/'):'/admin/api/tasks/')+encodeURIComponent(sourceId),to=(globalThis.Aula?globalThis.Aula.url('/admin/api/tasks/'):'/admin/api/tasks/')+encodeURIComponent(copy.id);
 try{
  const {statement,allGroups,groupIds,glossary,initial,resources,quiz}=source;
  await checked(to,taskJson('PUT',{name,statement,allGroups,groupIds,glossary,initial,resources,quiz}));
  await copyTaskResources(from,to,source.type,source.resources);
 }catch(e){
  try{await checked(to,{method:'DELETE'});}
  catch(cleanup){throw Error(e.message+' No se pudo retirar la copia incompleta «'+name+'»: '+cleanup.message);}
  throw e;
 }
 await refreshTasks();
 const saved=adminTasks.find(t=>t.id===copy.id);if(saved)await selectTask(saved);
 node('tasks-message').textContent='Tarea duplicada: '+name+'.';
});

refreshTasks();setInterval(tasksState,5000);

async function refreshDatabase(){
 const task=editingTask;if(!task)return;try{
  const pending=await draftFiles(task.id);const saved=adminTasks.find(t=>t.id===task.id);
  if(!saved?.resources?.database&&!pending.some(a=>a.kind==='sql')){node('database-script').textContent='Sin script inicial. Activa la opción, sube el script y guarda la tarea.';return;}
  const result=await taskResource(taskPath('/sql'));if(editingTask===task)node('database-script').textContent=result.script||'Sin script inicial.';
 }catch(e){node('tasks-message').textContent=e.message;}
}
node('upload-database').onsubmit=async event=>{
 event.preventDefault();try{const file=node('database-file').files[0];if(!file||!file.name.toLowerCase().endsWith('.sql'))throw Error('Selecciona un archivo .sql.');const body=new FormData();body.append('file',file);await taskResource(taskPath('/sql'),{method:'POST',body});node('database-file').value='';await refreshDatabase();node('tasks-message').textContent='Script añadido al borrador; guarda la tarea para aplicarlo.';}catch(e){node('tasks-message').textContent=e.message;}
};

node('database-clear-script').onclick=async()=>{if(!editingTask||!confirm('¿Quitar el script inicial al guardar? Las nuevas sesiones comenzarán con una base vacía.'))return;try{await taskResource(taskPath('/sql'),{method:'DELETE'});await refreshDatabase();node('tasks-message').textContent='Eliminación del script pendiente de guardar.';}catch(e){node('tasks-message').textContent=e.message;}};

function readInitialFiles(){return [...node('initial-files-list').querySelectorAll('article')].map(card=>({name:card.querySelector('input').value.trim(),code:card.querySelector('textarea').value}));}
function renderInitialFiles(files){const host=node('initial-files-list');host.replaceChildren();for(const file of files){const card=document.createElement('article'),nameLabel=document.createElement('label'),name=document.createElement('input'),codeLabel=document.createElement('label'),code=document.createElement('textarea'),remove=document.createElement('button');nameLabel.textContent='Nombre del archivo';name.value=file.name;name.maxLength=80;nameLabel.append(name);codeLabel.textContent='Código inicial';code.value=file.code;code.maxLength=65536;code.spellcheck=false;codeLabel.append(code);remove.type='button';remove.textContent='Eliminar archivo inicial';remove.onclick=()=>{if(!confirm('¿Eliminar este archivo de la configuración inicial?'))return;card.remove();if(editingTask)markTask(editingTask.id,formTask());};card.append(nameLabel,codeLabel,remove);host.append(card);}}
node('initial-add-file').onclick=()=>{try{if(!editingTask)return;const type=editingTask.type,files=readInitialFiles(),extension=({java:'.java',python:'.py',sql:'.sql',web:'.html'}[type]);let name=node('initial-new-name').value.trim();if(name&&!name.endsWith(extension))name+=extension;if(files.length>=9)throw Error('Máximo 10 archivos incluyendo el principal.');if(name.length>80)throw Error('Nombre demasiado largo.');if(!(['sql','web'].includes(type)?new RegExp('^[A-Za-z_][A-Za-z0-9_-]*\\'+extension+'$'):type==='java'?/^[A-Za-z_][A-Za-z0-9_]*\.java$/:/^[A-Za-z_][A-Za-z0-9_]*\.py$/).test(name))throw Error('Nombre de archivo no válido.');if([({java:'Main.java',python:'main.py',sql:'main.sql',web:'index.html'}[type]),type==='java'?'Entorno.java':'__init__.py',...files.map(f=>f.name)].some(n=>n.toLowerCase()===name.toLowerCase()))throw Error('Nombre reservado o repetido.');files.push({name,code:type==='java'?'package examen;\n\npublic class '+name.slice(0,-5)+' {\n\n}\n':''});renderInitialFiles(files);node('initial-new-name').value='';markTask(editingTask.id,formTask());}catch(e){node('tasks-message').textContent=e.message;}};
