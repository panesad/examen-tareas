let analysisPolicy={java:false,python:false,web:false,sql:false},analysisRevision=0,analysisDiagnostics=[],analysisTask='',analyzing=false;
function captureQuiz(){const result={};for(const input of document.querySelectorAll('#quiz-questions input:checked')){(result[input.dataset.question]||=[]).push(input.value);}return result;}
function renderQuiz(task,work){
 const host=$('quiz-questions');host.replaceChildren();
 for(const [index,q]of (task.quiz?.questions||[]).entries()){
  const field=document.createElement('fieldset'),legend=document.createElement('legend');legend.textContent=(index+1)+'. '+q.text+(q.multiple?' · Marca todas las correctas':'');field.append(legend);
  for(const option of q.options){const label=document.createElement('label'),input=document.createElement('input');input.type=q.multiple?'checkbox':'radio';input.name='q-'+q.id;input.value=option.id;input.dataset.question=q.id;input.checked=(work.answers?.[q.id]||[]).includes(option.id);input.onchange=()=>markDirty();label.append(input,document.createTextNode(' '+option.text));field.append(label);}
  const clear=document.createElement('button');clear.type='button';clear.textContent='Dejar sin responder';clear.onclick=()=>{for(const input of field.querySelectorAll('input'))input.checked=false;markDirty();};field.append(clear);host.append(field);
 }
}
function clearAnalysis(){if(typeof cancelSqlAnalysis==='function')cancelSqlAnalysis();if(typeof cancelWebAnalysis==='function')cancelWebAnalysis();analysisDiagnostics=[];analysisTask='';analysisRevision++;if($('analysis-panel'))$('analysis-panel').hidden=true;if(typeof scheduleSyntaxColors==='function')scheduleSyntaxColors();}
function analysisButton(){if(!$('analyze'))return;$('analyze').hidden=!analysisPolicy[mode];$('analyze').disabled=analyzing||busy||(mode==='web'&&typeof visibleWebEditors==='function'&&!visibleWebEditors().length);}
function loadLearning(task,work){
 clearAnalysis();if(typeof loadSpring==='function')loadSpring(task,work);if(typeof loadDatabase==='function')loadDatabase(task);if(typeof loadSqlDiagram==='function')loadSqlDiagram(task);const passive=['development','test','linux','network','spring','local'].includes(task.type);if(typeof loadLocalTerminal==='function')loadLocalTerminal(task);if(typeof loadLinux==='function')loadLinux(task);if(typeof loadNetwork==='function')loadNetwork(task);
 $('program').hidden=!['java','python'].includes(task.type);$('development').hidden=task.type!=='development';$('quiz').hidden=task.type!=='test';$('console-panel').hidden=passive;$('run').hidden=passive;
 $('development-text').value=work.code;$('scratch').value=work.scratch||'';$('scratch-panel').hidden=!task.resources?.scratch;$('scratch-panel').open=false;
 if(task.type==='test')renderQuiz(task,work);
 analysisButton();
}
async function analysisSettings(){try{const response=await examFetch((globalThis.Aula?globalThis.Aula.url('/api/student/analysis'):'/api/student/analysis'));if(response.ok){const wasEnabled=analysisPolicy[mode];analysisPolicy=await response.json();if(wasEnabled&&!analysisPolicy[mode])clearAnalysis();analysisButton();}}catch{}}
function diagnosticRange(d,t){
 let from=d.from,to=d.to;if(from<0||from>t.value.length){const lines=t.value.split('\n');from=lines.slice(0,Math.max(0,d.line-1)).reduce((n,l)=>n+l.length+1,0)+Math.max(0,d.column-1);}
 from=Math.min(Math.max(0,from),t.value.length);to=Math.min(t.value.length,to>from?to:from+1);return {from,to};
}
function diagnosticsFor(t){if(analysisTask!==currentTaskId)return [];if(mode==='sql')return t.id==='sql-code'?analysisDiagnostics:[];if(mode==='web'){if(!['html','css','js'].includes(t.id)||t.closest('.web-editor')?.hidden)return [];return analysisDiagnostics.filter(d=>d.file===t.id);}if(t.id!=='code')return [];const file=javaFiles[activeJava]?.name||'main.py';return analysisDiagnostics.filter(d=>d.file===file);}
function paintAnalysis(root,t){
 const diagnostics=diagnosticsFor(t),ranges=diagnostics.map(d=>({...diagnosticRange(d,t),message:d.message}));
 if(t.id==='code'||t.id==='sql-code'||['html','css','js'].includes(t.id)){
  const gutter=t.closest('.numbered-editor')?.querySelector('.line-numbers');
  if(gutter){gutter.replaceChildren();for(let line=1;line<=t.value.split('\n').length;line++){if(line>1)gutter.append('\n');const span=document.createElement('span');span.textContent=String(line);const errors=diagnostics.filter(d=>d.line===line);if(errors.length){span.className='analysis-line';span.title=errors.map(d=>d.message).join('\n');}gutter.append(span);}}
 }
 if(!ranges.length)return;
 const walker=document.createTreeWalker(root,NodeFilter.SHOW_TEXT),nodes=[];let offset=0;
 for(let node=walker.nextNode();node;node=walker.nextNode()){nodes.push({node,start:offset});offset+=node.data.length;}
 for(const {node,start}of nodes){
  const boundaries=new Set([0,node.data.length]);for(const r of ranges)if(r.from<start+node.data.length&&r.to>start){boundaries.add(Math.max(0,r.from-start));boundaries.add(Math.min(node.data.length,r.to-start));}
  const points=[...boundaries].sort((a,b)=>a-b);if(points.length===2&&!ranges.some(r=>r.from<=start&&r.to>start))continue;
  const fragment=document.createDocumentFragment();for(let i=0;i<points.length-1;i++){const a=points[i],b=points[i+1],text=node.data.slice(a,b),error=ranges.find(r=>r.from<start+b&&r.to>start+a);if(error){const span=document.createElement('span');span.className='analysis-error';span.textContent=text;span.title=error.message;fragment.append(span);}else fragment.append(text);}node.replaceWith(fragment);
 }
}
function goDiagnostic(d){
 if(mode==='java'||mode==='python'){saveJava();const index=javaFiles.findIndex(f=>f.name===d.file);if(index>=0){activeJava=index;showJava();}}
 const t=$(mode==='sql'?'sql-code':mode==='web'?d.file:'code');if(!t||t.closest('.web-editor')?.hidden)return;const range=diagnosticRange(d,t);t.focus();t.setSelectionRange(range.from,range.to);const style=getComputedStyle(t),height=parseFloat(style.lineHeight)||22;t.scrollTop=Math.max(0,(d.line-3)*height);t.dispatchEvent(new Event('scroll'));t.scrollIntoView({block:'center'});
}
$('analyze').onclick=async()=>{
 if(!analysisPolicy[mode])return;
 if(mode==='sql'){if(typeof runSqlAnalysis==='function')return runSqlAnalysis();return;}
 if(mode==='web'){if(typeof runWebAnalysis==='function')return runWebAnalysis();return;}
 if(analyzing||busy||!draftReady)return;analyzing=true;analysisButton();
 clearAnalysis();$('analysis-panel').hidden=false;$('analysis-status').textContent='Analizando…';$('analysis-errors').replaceChildren();
 const task=currentTaskId;captureWork();const w=taskDraft.work[task],fingerprint=JSON.stringify(w.files);
 try{
  const response=await examFetch((globalThis.Aula?globalThis.Aula.url('/api/student/analyze'):'/api/student/analyze'),{method:'POST',headers:{'Content-Type':'application/json'},body:JSON.stringify({taskId:task,code:w.code,files:w.files})}),report=await response.json();
  if(!response.ok)throw Error(report.error||'No se pudo analizar.');captureWork();const current=taskDraft.work[task];
  if(task!==currentTaskId||!analysisPolicy[mode]||fingerprint!==JSON.stringify(current.files)){clearAnalysis();return;}
  analysisTask=task;analysisDiagnostics=report.diagnostics;analysisRevision++;
  $('analysis-status').textContent=report.diagnostics.length?report.diagnostics.length+' errores. Empieza por el primero; algunos pueden derivarse de él.':mode==='java'?'No se han detectado errores de compilación.':'No se han detectado errores de sintaxis.';
  for(const d of report.diagnostics){const li=document.createElement('li'),button=document.createElement('button');button.type='button';button.textContent=d.file+' · Línea '+d.line+': '+d.message;button.onclick=()=>goDiagnostic(d);li.append(button);$('analysis-errors').append(li);}
  if(typeof scheduleSyntaxColors==='function')scheduleSyntaxColors();
 }catch(error){if(task===currentTaskId&&analysisPolicy[mode]){$('analysis-panel').hidden=false;$('analysis-status').textContent=error.message;}}
 finally{analyzing=false;analysisButton();}
};
$('code').addEventListener('input',clearAnalysis);analysisSettings();setInterval(analysisSettings,15000);

$('code').addEventListener('mousemove',event=>{const t=event.currentTarget,style=getComputedStyle(t),line=Math.floor((event.clientY-t.getBoundingClientRect().top+t.scrollTop-parseFloat(style.paddingTop||0))/(parseFloat(style.lineHeight)||22))+1;const d=diagnosticsFor(t).find(d=>d.line===line);t.title=d?d.message:'';});
