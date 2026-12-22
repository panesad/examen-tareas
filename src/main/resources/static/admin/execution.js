const executionFields=['mode','turns','runSeconds','inputSeconds','interactiveLimit'];
function executionField(name){return node('execution-'+name);}
function renderExecutionAdmin(policy){
 for(const name of executionFields)executionField(name).value=policy[name];
 toggleInteractiveSettings();
}
function toggleInteractiveSettings(){for(const name of ['inputSeconds','interactiveLimit'])executionField(name).disabled=executionField('mode').value==='batch';}
executionField('mode').onchange=toggleInteractiveSettings;
node('execution-config').onsubmit=async event=>{
 event.preventDefault();
 const message=node('execution-message');
 try{
  const policy=Object.fromEntries(executionFields.map(name=>[name,name==='mode'?executionField(name).value:Number(executionField(name).value)]));
  renderExecutionAdmin(await checked((globalThis.Aula?globalThis.Aula.url('/admin/api/execution'):'/admin/api/execution'),{method:'PUT',headers:{'Content-Type':'application/json'},body:JSON.stringify(policy)}));
  message.textContent='Ajustes de ejecución guardados.';
 }catch(e){message.textContent=e.message;}
};
checked((globalThis.Aula?globalThis.Aula.url('/admin/api/execution'):'/admin/api/execution')).then(renderExecutionAdmin).catch(e=>{node('execution-message').textContent=e.message;});

const springExecutionFields=['maxInstances','startTurns','minMinutes','maxMinutes'];
function renderSpringExecution(policy){for(const name of springExecutionFields)node('spring-execution-'+name).value=policy[name];}
node('spring-execution-config').onsubmit=async event=>{event.preventDefault();try{const policy=Object.fromEntries(springExecutionFields.map(name=>[name,Number(node('spring-execution-'+name).value)]));renderSpringExecution(await checked((globalThis.Aula?globalThis.Aula.url('/admin/api/spring-execution'):'/admin/api/spring-execution'),{method:'PUT',headers:{'Content-Type':'application/json'},body:JSON.stringify(policy)}));node('spring-execution-message').textContent='Ajustes de Spring guardados.';}catch(e){node('spring-execution-message').textContent=e.message;}};
checked((globalThis.Aula?globalThis.Aula.url('/admin/api/spring-execution'):'/admin/api/spring-execution')).then(renderSpringExecution).catch(e=>{node('spring-execution-message').textContent=e.message;});
