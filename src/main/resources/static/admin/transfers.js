async function importCsv(url,body){
 const response=await examFetch(url,{method:'POST',body});
 const data=await response.json().catch(()=>null);
 if(!response.ok)throw Error(data?.error||data?.message||'El servidor respondió con el código HTTP '+response.status+'.');
 if(!data)throw Error('El servidor devolvió una respuesta inesperada.');
 return data;
}

for(const [kind,hostId,label] of [['groups','groups-csv','grupos'],['tasks','tasks-csv','tareas']]){
 const host=node(hostId);
 const url=(globalThis.Aula?globalThis.Aula.url('/admin/api/csv/'):'/admin/api/csv/')+kind;
 host.append(deliveryLink('Descargar plantilla CSV',url+'?template=true'));
 const file=document.createElement('input'),status=document.createElement('p');
 file.type='file';
 file.accept='.csv';
 file.setAttribute('aria-label','CSV de '+label);
 status.setAttribute('role','status');
 const button=deliveryButton('Importar CSV',async()=>{
  status.textContent='';
  button.disabled=true;
  try{
   if(!file.files.length)throw Error('Selecciona un CSV UTF-8.');
   const body=new FormData();
   body.append('file',file.files[0]);
   const preview=await importCsv(url,body);
   if(!confirm('Se crearán: '+(preview.create.join(', ')||'ninguno')+'\nSe sobrescribirán: '+(preview.overwrite.join(', ')||'ninguno')+'\n¿Aplicar importación?'))return;
   await importCsv(url+'?apply=true',body);
   file.value='';
   status.textContent='Importación completada.';
   await refresh(true);
   await refreshTasks();
  }catch(error){
   status.textContent='No se pudo importar el CSV de '+label+'. '+error.message;
  }finally{
   button.disabled=false;
  }
 });
 host.append(file,button);
 const exportButton=deliveryButton('Exportar seleccionados',async()=>{
  const selection=kind==='groups'?pickedGroups:pickedTasks;
  if(!selection.size){node('message').textContent='Selecciona al menos un '+(kind==='groups'?'grupo':'elemento de tareas')+'.';return;}
  const query=new URLSearchParams();for(const id of selection)query.append('ids',id);
  const response=await examFetch((globalThis.Aula?globalThis.Aula.url('/admin/api/csv/'):'/admin/api/csv/')+kind+'?'+query);
  if(!response.ok){const d=await response.json();throw Error(d.error||'No se pudo exportar.');}
  const downloadUrl=URL.createObjectURL(await response.blob()),link=document.createElement('a');
  link.href=downloadUrl;link.download=kind+'-seleccionados.csv';document.body.append(link);link.click();link.remove();
  setTimeout(()=>URL.revokeObjectURL(downloadUrl),10000);
 });
 host.append(exportButton,status);
}
let mailRunning=false;
async function sendSelected(kind){if(mailRunning)return;try{const ids=Array.from(selectedDeliveries);if(!ids.length)throw Error('Selecciona las entregas que quieres enviar.');const preview=await checked((globalThis.Aula?globalThis.Aula.url('/admin/api/mail/preview'):'/admin/api/mail/preview'),{method:'POST',headers:{'Content-Type':'application/json'},body:JSON.stringify({ids,kind})});if(!confirm('Se enviará un correo individual a cada destinatario:\n\n'+preview.map(p=>p.recipient+' → '+p.attachments.join(', ')).join('\n')+'\n\n¿Enviar estos archivos?'))return;const fingerprints=Object.fromEntries(preview.map(p=>[p.id,p.fingerprint]));const sent=await checked((globalThis.Aula?globalThis.Aula.url('/admin/api/mail/send'):'/admin/api/mail/send'),{method:'POST',headers:{'Content-Type':'application/json'},body:JSON.stringify({ids,kind,fingerprints})});mailRunning=true;node('mail-delivery').disabled=true;node('mail-correction').disabled=true;async function poll(){try{const report=await checked((globalThis.Aula?globalThis.Aula.url('/admin/api/mail/jobs/'):'/admin/api/mail/jobs/')+sent.job);node('mail-status').textContent=report.results.map(r=>r.recipient+': '+r.status).join('\n');if(!report.done){setTimeout(poll,2000);return;}}catch(e){node('mail-status').textContent=e.message+' Revisa los envíos antes de repetir.';}mailRunning=false;node('mail-delivery').disabled=false;node('mail-correction').disabled=false;}poll();}catch(e){node('mail-status').textContent=e.message;}}
node('mail-delivery').onclick=()=>sendSelected('delivery');node('mail-correction').onclick=()=>sendSelected('correction');checked((globalThis.Aula?globalThis.Aula.url('/admin/api/mail'):'/admin/api/mail')).then(s=>{node('mail-status').textContent=s.configured?'Correo SMTP configurado.':'Correo pendiente de configurar en el servidor.';}).catch(e=>node('mail-status').textContent=e.message);
