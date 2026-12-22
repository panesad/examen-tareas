/* All URLs stay inside the classroom. This file must load before the application scripts. */
(()=>{
 const match=location.pathname.match(/^\/aula\/([a-z][a-z0-9-]{0,39})(?:\/|$)/),base=match?'/aula/'+match[1]:'';
 const url=value=>typeof value==='string'&&value.startsWith('/')&&!value.startsWith('//')&&!(base&&(value===base||value.startsWith(base+'/')))?base+value:value;
 window.Aula={base,url};
 window.addEventListener('DOMContentLoaded',async()=>{try{const response=await fetch(url('/api/classroom'),{cache:'no-store'});if(!response.ok)return;const info=await response.json();for(const host of document.querySelectorAll('[data-classroom-name]'))host.textContent=info.name;const select=document.getElementById('new-task-type');if(select){for(const option of [...select.options])if(!info.types.includes(option.value))option.remove();select.dispatchEvent(new Event('classroomtypeschange'));}if(info.globalLimits){for(const id of ['execution-turns','execution-interactiveLimit','spring-execution-maxInstances','spring-execution-startTurns']){const input=document.getElementById(id);if(input){input.readOnly=true;input.title='Límite compartido, configurable por el administrador general de aulas.';}}}}catch{}});
})();
