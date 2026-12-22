const executionRoot=(globalThis.Aula?globalThis.Aula.url('/api/student/executions'):'/api/student/executions');
let executionPolicy=null,currentExecution=null,executionCancelled=false;
const executionTypes=['java','python'];
async function executionRequest(url,method='GET',value){
 const options={method};
 if(value!==undefined){options.headers={'Content-Type':'application/json'};options.body=JSON.stringify(value);}
 const r=await examFetch(url,options),d=await r.json();
 if(!r.ok)throw Error(d.error||'No se pudo completar la ejecución.');
 return d;
}
function renderExecutionOptions(){
 const applicable=executionTypes.includes(mode),allowed=executionPolicy?.mode||'both';
 const scratchAvailable=typeof taskList!=='undefined'&&taskList.find(task=>task.id===currentTaskId)?.resources?.scratch;
 const editorVisible=['java','python','sql','web','spring'].includes(mode)||scratchAvailable;
 const canChooseMode=applicable&&executionPolicy&&allowed==='both';
 const appearanceOption=$('student-appearance-option');
 const showGear=editorVisible||Boolean(appearanceOption&&!appearanceOption.hidden);
 $('execution-options').hidden=!showGear;
 const wrapOption=$('code-wrap-option');
 if(wrapOption)wrapOption.hidden=!editorVisible;
 const modeOption=$('execution-mode-option');
 if(modeOption)modeOption.hidden=!canChooseMode;
 const gear=$('execution-gear');
 if(gear&&(!showGear||busy))$('execution-options').open=false;
 $('batch-input').hidden=applicable&&(allowed==='interactive'||(allowed==='both'&&$('execution-mode').value==='interactive'));
}
async function loadExecutionPolicy(){
 executionPolicy=await executionRequest((globalThis.Aula?globalThis.Aula.url('/api/student/execution'):'/api/student/execution'));
 renderExecutionOptions();
}
$('execution-mode').onchange=()=>{
 renderExecutionOptions();const gear=$('execution-gear');
 if(gear){$('execution-options').open=false;gear.focus();}
};
const executionGear=$('execution-gear');
if(executionGear){
 executionGear.onclick=e=>{if(busy)e.preventDefault();};
 document.addEventListener('click',e=>{const options=$('execution-options');if(!options.contains(e.target))options.open=false;});
 $('execution-options').addEventListener('keydown',e=>{if(e.key==='Escape'&&$('execution-options').open){e.preventDefault();$('execution-options').open=false;executionGear.focus();}});
}
function executionStatus(d){
 const messages={queued:'Esperando turno…',running:'Ejecutando…',waiting:'Introduce la siguiente línea y pulsa Enter.',stopping:'Deteniendo…'};
 let output=d.output;
 if(d.state==='done'&&!output)output='(Sin salida)';
 if(d.state==='done'&&d.exitCode!==null&&d.exitCode!==0&&currentExecution.mode==='batch'){
  if(/EOFError: EOF when reading a line/.test(output))output='Faltan datos de entrada: el programa ha solicitado más líneas de las proporcionadas.\n\n'+output;
  else if(/java.util.NoSuchElementException/.test(output)&&/java.util.Scanner/.test(output))output='Posiblemente faltan datos de entrada para Scanner. Revisa las líneas introducidas.\n\n'+output;
 }
 if($('output').textContent!==output)$('output').textContent=output;
 $('status').textContent=d.state==='done'?[d.message,d.truncated?'Salida recortada a 64 KiB.':'',d.fileWarning].filter(Boolean).join(' '):messages[d.state];
 const form=$('execution-line-form'),wasHidden=form.hidden;
 form.hidden=d.state!=='waiting'||d.prompt===currentExecution.sent||currentExecution.stopping;
 currentExecution.prompt=d.prompt;
 if(wasHidden&&!form.hidden)$('execution-line').focus();
 $('execution-stop').disabled=d.state==='done'||currentExecution.stopping;
}
async function watchExecution(first){
 currentExecution={id:first.id,mode:first.mode||'batch',sent:-1,stopping:false};
 $('execution-stop').hidden=false;
 let view=first;
 while(!executionCancelled){
  if(view)executionStatus(view);
  if(view?.state==='done')break;
  await new Promise(resolve=>setTimeout(resolve,300));
  if(executionCancelled)break;
  try{view=await executionRequest(executionRoot+'/'+first.id);}
  catch(e){view=null;$('status').textContent=e.message+' · Reconectando…';}
 }
 if(!executionCancelled&&typeof refreshJavaFiles==='function')await refreshJavaFiles();
}
function executionBusy(value){
 busy=value;if(typeof analysisButton==='function')analysisButton();$('run').disabled=value;$('task').disabled=value;$('execution-mode').disabled=value;if(executionGear){executionGear.setAttribute('aria-disabled',String(value));if(value)$('execution-options').open=false;}
 if(!value){currentExecution=null;$('execution-stop').hidden=true;$('execution-line-form').hidden=true;}
}
async function runProgram(payload){
 executionBusy(true);$('output').textContent='';$('status').textContent='Preparando ejecución…';$('execution-line').value='';
 try{
  await loadExecutionPolicy();
  payload.mode=executionPolicy.mode==='both'?$('execution-mode').value:executionPolicy.mode;
  if(payload.mode==='interactive')payload.stdin='';
  await watchExecution(await executionRequest(executionRoot,'POST',payload));
 }catch(e){$('status').textContent=e.message;}
 finally{executionBusy(false);}
}
async function restoreExecution(){
 try{
  await loadExecutionPolicy();
  if(busy)return;
  const existing=await executionRequest(executionRoot+'/current');
  if(!existing.id||busy)return;
  if(existing.taskId&&existing.taskId!==currentTaskId&&taskList.some(t=>t.id===existing.taskId)){$('task').value=existing.taskId;loadTask(existing.taskId);}
  $('execution-mode').value=existing.mode;renderExecutionOptions();executionBusy(true);
  try{await watchExecution(existing);}finally{executionBusy(false);}
 }catch(e){$('status').textContent=e.message;}
}
$('execution-line-form').onsubmit=async event=>{
 event.preventDefault();const job=currentExecution;if(!job||job.stopping||job.sent===job.prompt)return;
 const input=$('execution-line'),prompt=job.prompt,value=input.value;input.value='';job.sent=prompt;$('execution-line-form').hidden=true;
 try{await executionRequest(executionRoot+'/'+job.id+'/input','POST',{prompt,value});}
 catch(e){if(currentExecution===job&&job.prompt===prompt){input.value=value;job.sent=-1;$('status').textContent=e.message;}}
};
$('execution-stop').onclick=async()=>{
 const job=currentExecution;if(!job||job.stopping)return;
 job.stopping=true;$('execution-stop').disabled=true;$('execution-line-form').hidden=true;
 try{await executionRequest(executionRoot+'/'+job.id,'DELETE');}
 catch(e){if(currentExecution===job){job.stopping=false;$('status').textContent=e.message;}}
};
window.addEventListener('session-revoked',()=>{executionCancelled=true;});
