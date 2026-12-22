async function refreshStudentImages(){const task=currentTaskId;try{const r=await examFetch(studentUrl('/images'));if(!r.ok)throw Error('No se pudo cargar el catálogo de imágenes.');const images=await r.json();if(task!==currentTaskId)return;const host=document.getElementById('student-images');host.replaceChildren();for(const image of images){const card=document.createElement('article');card.className='image-card';const img=document.createElement('img');img.src=studentUrl('/images/')+encodeURIComponent(image.name);img.alt=image.name;const path=document.createElement('code');path.textContent=image.path;const copy=document.createElement('button');copy.type='button';copy.className='copy-image-path';copy.title='Copiar ruta de '+image.name;copy.setAttribute('aria-label',copy.title);copy.textContent='⧉';copy.onclick=()=>copyImagePath(image.path);card.append(copy,img,path);host.append(card);}document.getElementById('student-images-message').textContent=images.length?'':'El profesor todavía no ha subido imágenes.';}catch(e){document.getElementById('student-images-message').textContent=e.message;}}
async function copyImagePath(path){
 const status=document.getElementById('student-images-message');
 try{if(!navigator.clipboard?.writeText)throw Error();await navigator.clipboard.writeText(path);status.textContent='Ruta copiada.';return;}catch{}
 const field=document.createElement('textarea');field.value=path;field.readOnly=true;field.setAttribute('aria-label','Ruta de la imagen');
 document.body.append(field);field.focus();field.select();
 let copied=false;try{copied=document.execCommand('copy');}catch{}
 if(copied){field.remove();status.textContent='Ruta copiada.';}
 else{
  status.textContent='Selecciona esta ruta y pulsa Ctrl+C: '+path;
  field.addEventListener('blur',()=>field.remove(),{once:true});
 }
}

const statementViewer = (() => {
 const panel = $('statement-image-dialog'), body = $('statement-viewer-body');
 const heading = panel.querySelector('.statement-image-heading');
 const closeButton = $('statement-viewer-close');
 const markdownZoom = $('statement-markdown-zoom');
 const larger = $('statement-markdown-larger'), smaller = $('statement-markdown-smaller');
 let request, objectUrl, opener, drag, textSize = 100;
 function setTextSize(value) {
  textSize = Math.max(70,Math.min(200,value));
  body.style.setProperty('--statement-text-scale',String(textSize/100));
  larger.disabled = textSize === 200;
  smaller.disabled = textSize === 70;
 }
 larger.onclick = () => setTextSize(textSize+10);
 smaller.onclick = () => setTextSize(textSize-10);
 function clear() {
  request?.abort();
  request = null;
  body.replaceChildren();
  body.classList.remove('markdown-content');
  if (objectUrl) URL.revokeObjectURL(objectUrl);
  objectUrl = null;
  markdownZoom.hidden = true;
  setTextSize(100);
 }
 function close(restoreFocus = false) {
  clear();
  panel.hidden = true;
  if (restoreFocus && opener?.isConnected) opener.focus();
  opener = null;
 }
 closeButton.onclick = () => close(true);
 panel.addEventListener('keydown', event => {
  if (event.key === 'Escape') {event.stopPropagation();close(true);}
 });
 function position(left,top) {
  const box = panel.getBoundingClientRect();
  panel.style.left = Math.max(0,Math.min(left,innerWidth-box.width))+'px';
  panel.style.top = Math.max(0,Math.min(top,innerHeight-box.height))+'px';
 }
 heading.addEventListener('pointerdown', event => {
  if (event.button !== 0 || event.target.closest('button')) return;
  const box = panel.getBoundingClientRect();
  drag = {id:event.pointerId,x:event.clientX-box.left,y:event.clientY-box.top};
  heading.setPointerCapture(event.pointerId);
 });
 heading.addEventListener('pointermove', event => {
  if (drag?.id === event.pointerId) position(event.clientX-drag.x,event.clientY-drag.y);
 });
 heading.addEventListener('lostpointercapture', () => {drag = null;});
 window.addEventListener('resize', () => {
  if (!panel.hidden) {
   const box = panel.getBoundingClientRect();
   position(box.left,box.top);
  }
 });
 async function open(item, url, button) {
  clear();
  opener = button;
  $('statement-image-title').textContent = item.name;
  panel.hidden = false;
  closeButton.focus();
  if (item.mediaType.startsWith('image/')) {
   const image = new Image();
   image.src = url;
   image.alt = item.name;
   body.append(image);
   return;
  }
  const controller = request = new AbortController();
  body.textContent = 'Cargando…';
  try {
   const response = await examFetch(url,{signal:controller.signal});
   if (!response.ok) throw Error('No se pudo cargar el documento.');
   const pdf = item.mediaType === 'application/pdf';
   const content = pdf ? await response.blob() : await response.text();
   if (request !== controller) return;
   body.replaceChildren();
   if (pdf) {
    if (content.type !== 'application/pdf') throw Error('El documento no es un PDF.');
    const frame = document.createElement('iframe');
    objectUrl = URL.createObjectURL(content);
    frame.src = objectUrl;
    frame.title = item.name;
    frame.referrerPolicy = 'no-referrer';
    body.append(frame);
   } else if (item.name.endsWith('.md')) {
    MarkdownView.render(body,content);
    markdownZoom.hidden = false;
   }
   else {
    const pre = document.createElement('pre');
    pre.textContent = content;
    body.append(pre);
   }
  } catch (error) {
   if (request === controller) body.textContent = error.message;
  }
 }
 return {open,close};
})();

async function showStatementImages(taskId,enabled){
 const panel=$('statement-images-panel'),list=$('statement-images');
 statementViewer.close();
 panel.hidden=!enabled;list.replaceChildren();if(!enabled)return;
 const path=(globalThis.Aula?globalThis.Aula.url('/api/student/tasks/'):'/api/student/tasks/')+encodeURIComponent(taskId)+'/statement-images';
 try{
  const res=await examFetch(path);if(!res.ok)throw Error('No se pudieron cargar los recursos del enunciado.');
  const items=await res.json();if(currentTaskId!==taskId)return;
  for(const item of items){
   const image=item.mediaType.startsWith('image/'),url=path+'/'+encodeURIComponent(item.name);
   const figure=document.createElement('figure'),caption=document.createElement('figcaption');
   const icon=document.createElement(image?'img':'strong'),button=document.createElement('button');
   if(image){icon.src=url;icon.alt=item.name;icon.loading='lazy';}
   else{icon.className='statement-document-icon';icon.textContent=item.name.split('.').at(-1).toUpperCase();}
   caption.textContent=image?item.name.replace(/\.[^.]+$/,''):item.name;
   button.type='button';button.textContent=image?'Ampliar':'Visualizar';
   button.setAttribute('aria-label',button.textContent+': '+item.name);
   button.onclick=()=>statementViewer.open(item,url,button);
   figure.append(icon,caption,button);list.append(figure);
  }
  if(!items.length)list.textContent='No hay imágenes ni documentos.';
 }catch(e){if(currentTaskId===taskId)list.textContent=e.message;}
}
