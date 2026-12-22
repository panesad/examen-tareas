async function loadAppearance(){
 try{
  const setting=await checked((globalThis.Aula?globalThis.Aula.url('/admin/api/appearance'):'/admin/api/appearance'));
  node('student-theme').value=setting.theme;
 }catch(e){node('appearance-message').textContent=e.message;}
}
node('appearance-form').onsubmit=async event=>{
 event.preventDefault();const button=node('save-appearance');button.disabled=true;
 try{
  await checked((globalThis.Aula?globalThis.Aula.url('/admin/api/appearance'):'/admin/api/appearance'),{method:'PUT',headers:{'Content-Type':'application/json'},body:JSON.stringify({theme:node('student-theme').value})});
  node('appearance-message').textContent='Apariencia guardada. Se aplicará a los alumnos en un máximo aproximado de 10 segundos.';
 }catch(e){node('appearance-message').textContent=e.message;}
 finally{button.disabled=false;}
};
loadAppearance();
