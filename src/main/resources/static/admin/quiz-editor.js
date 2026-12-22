let quizQuestions=[];
const quizId=()=>Math.random().toString(36).slice(2)+Date.now().toString(36);
function quizForm(){return {questions:quizQuestions,shuffleQuestions:node('quiz-shuffle-questions').checked,shuffleOptions:node('quiz-shuffle-options').checked};}
function quizChanged(){if(editingTask)markTask(editingTask.id,formTask());}
function loadQuizEditor(task){quizQuestions=JSON.parse(JSON.stringify(task.quiz?.questions||[]));node('task-quiz').hidden=task.type!=='test';node('quiz-shuffle-questions').checked=!!task.quiz?.shuffleQuestions;node('quiz-shuffle-options').checked=!!task.quiz?.shuffleOptions;renderQuizEditor();}
function renderQuizEditor(){
 const host=node('quiz-editor');host.replaceChildren();
 for(const [index,q]of quizQuestions.entries()){
  const field=document.createElement('fieldset'),legend=document.createElement('legend');legend.textContent='Pregunta '+(index+1);field.append(legend);
  const text=document.createElement('textarea');text.value=q.text;text.maxLength=8192;text.setAttribute('aria-label','Enunciado de pregunta '+(index+1));text.oninput=()=>{q.text=text.value;quizChanged();};field.append(text);
  const kind=document.createElement('select');for(const [value,label]of [['single','Respuesta única'],['multiple','Multirrespuesta']]){const o=document.createElement('option');o.value=value;o.textContent=label;kind.append(o);}kind.value=q.multiple?'multiple':'single';kind.onchange=()=>{q.multiple=kind.value==='multiple';if(!q.multiple)q.correct=q.correct.slice(0,1);quizChanged();renderQuizEditor();};field.append(kind);
  for(const [position,o]of q.options.entries()){
   const row=document.createElement('div');row.className='quiz-option-edit';const correct=document.createElement('input'),input=document.createElement('input');correct.type=q.multiple?'checkbox':'radio';correct.name='correct-'+q.id;correct.checked=q.correct.includes(o.id);correct.setAttribute('aria-label','Opción '+(position+1)+' correcta');correct.onchange=()=>{q.correct=q.multiple?(correct.checked?[...q.correct,o.id]:q.correct.filter(id=>id!==o.id)):[o.id];quizChanged();};input.value=o.text;input.maxLength=2048;input.setAttribute('aria-label','Texto opción '+(position+1));input.oninput=()=>{o.text=input.value;quizChanged();};const del=document.createElement('button');del.type='button';del.textContent='Eliminar opción';del.disabled=q.options.length<=2;del.onclick=()=>{q.options=q.options.filter(x=>x.id!==o.id);q.correct=q.correct.filter(id=>id!==o.id);quizChanged();renderQuizEditor();};row.append(correct,input,del);field.append(row);
  }
  const add=document.createElement('button');add.type='button';add.textContent='Añadir opción';add.disabled=q.options.length>=6;add.onclick=()=>{q.options.push({id:quizId(),text:''});quizChanged();renderQuizEditor();};
  const remove=document.createElement('button');remove.type='button';remove.textContent='Eliminar pregunta';remove.onclick=()=>{if(!confirm('¿Eliminar esta pregunta?'))return;quizQuestions=quizQuestions.filter(x=>x!==q);quizChanged();renderQuizEditor();};field.append(add,remove);
  for(const [delta,label]of [[-1,'Subir'],[1,'Bajar']]){const b=document.createElement('button');b.type='button';b.textContent=label;b.disabled=index+delta<0||index+delta>=quizQuestions.length;b.onclick=()=>{[quizQuestions[index],quizQuestions[index+delta]]=[quizQuestions[index+delta],quizQuestions[index]];quizChanged();renderQuizEditor();};field.append(b);}
  host.append(field);
 }
 node('quiz-add-question').disabled=quizQuestions.length>=50;
}
node('quiz-add-question').onclick=()=>{if(quizQuestions.length>=50)return;quizQuestions.push({id:quizId(),text:'',multiple:false,options:[{id:quizId(),text:''},{id:quizId(),text:''}],correct:[]});quizChanged();renderQuizEditor();};
node('analysis-config').onsubmit=async event=>{event.preventDefault();try{await checked((globalThis.Aula?globalThis.Aula.url('/admin/api/analysis'):'/admin/api/analysis'),{method:'PUT',headers:{'Content-Type':'application/json'},body:JSON.stringify({enabled:node('analysis-enabled').checked})});node('analysis-message').textContent='Análisis guardado.';}catch(e){node('analysis-message').textContent=e.message;}};
checked((globalThis.Aula?globalThis.Aula.url('/admin/api/analysis'):'/admin/api/analysis')).then(p=>{node('analysis-enabled').checked=p.enabled===true;}).catch(e=>node('analysis-message').textContent=e.message);
