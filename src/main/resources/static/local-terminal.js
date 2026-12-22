const localUI = (() => {
 const node = id => document.getElementById('local-'+id);
 const panel = node('terminal'), screen = node('screen'), status = node('status');
 let current;
 const toggleScreen = node('toggle-screen');
 const clipboard = node('clipboard'), clipboardStatus = node('clipboard-status');
 const copyButton = node('copy'), pasteButton = node('paste');
 const clipboardInput = node('clipboard-input'), clipboardText = node('clipboard-text');
 function closeClipboardInput() {
  clipboardInput.hidden = true;
  clipboardText.value = '';
 }
 function clipboardControls() {
  copyButton.disabled = !current?.terminal?.hasSelection();
  pasteButton.disabled = !current?.connected;
  if (pasteButton.disabled) closeClipboardInput();
 }
 function pasteText(view, text) {
  if (current !== view || !view.connected || screen.hidden) return;
  if (!text) {
   clipboardStatus.textContent = 'El portapapeles está vacío.';
   return;
  }
  closeClipboardInput();
  clipboardStatus.textContent = '';
  view.terminal.focus();
  view.terminal.paste(text);
 }
 copyButton.addEventListener('pointerdown', event => event.preventDefault());
 copyButton.onclick = () => {
  const view = current, selection = view?.terminal?.getSelection();
  if (!selection) return;
  const source = document.createElement('textarea');
  source.className = 'local-copy-source';
  source.setAttribute('aria-label', 'Texto seleccionado del terminal');
  source.value = selection;
  clipboard.append(source);
  source.select();
  let copyEvent = false;
  function observeCopy() { copyEvent = true; }
  window.addEventListener('copy', observeCopy, true);
  try {
   const copied = document.execCommand('copy');
   clipboardStatus.textContent = copied || copyEvent ? 'Selección copiada.' :
    'La copia directa no está disponible. Copia el texto del campo seleccionado con Ctrl+C.';
   if (copied || copyEvent) source.remove();
   else source.addEventListener('blur', () => source.remove(), {once:true});
  } catch {
   source.remove();
   clipboardStatus.textContent = 'La copia directa no está disponible.';
  } finally { window.removeEventListener('copy', observeCopy, true); }
 };
 pasteButton.onclick = () => {
  const view = current;
  if (!view?.connected) return;
  const isolated = typeof SafeExamBrowser !== 'undefined' ? SafeExamBrowser.clipboard : undefined;
  if (typeof isolated?.text === 'string') {
   pasteText(view, isolated.text);
   return;
  }
  clipboardStatus.textContent = '';
  clipboardInput.hidden = false;
  clipboardText.focus();
 };
 node('paste-confirm').onclick = () => {
  if (current) pasteText(current, clipboardText.value);
 };
 function showScreen(visible) {
  screen.hidden = !visible;
  clipboard.hidden = !visible;
  clipboardStatus.textContent = '';
  if (!visible) closeClipboardInput();
  clipboardControls();
 }
 toggleScreen.onchange = () => {
  if (!current?.terminal) return;
  showScreen(toggleScreen.checked);
  if (toggleScreen.checked) resize(current);
 };

 function theme() {
  const palette = getComputedStyle(screen);
  const background = palette.getPropertyValue('--console-background').trim();
  const foreground = palette.getPropertyValue('--console-foreground').trim();
  const selection = palette.getPropertyValue('--console-selection').trim();
  return {background, foreground, cursor:foreground, cursorAccent:background,
   selectionBackground:selection, selectionInactiveBackground:selection};
 }
 new MutationObserver(() => {
  if (current?.terminal) current.terminal.options.theme = theme();
 }).observe(document.documentElement, {attributes:true, attributeFilter:['data-student-theme']});
 const send = async (view, segment, body) => {
  const response = await examFetch(view.url+segment, body ? {
   method: 'POST', headers: {'Content-Type':'application/json'}, body: JSON.stringify(body)
  } : {});
  if (!response.ok) {
   const info = await response.json().catch(() => ({}));
   throw Error(info.error || info.message || info.detail || 'ExamenConnect no está disponible.');
  }
  return response.json();
 };
 const display = text => { status.textContent = text; };
 const active = view => current === view && !panel.hidden;
 const consume = (view, result) => {
  if (!active(view)) return;
  if (result.data) view.terminal?.write(result.data);
  if (result.error) display(result.error);
  else if (result.open && !view.connected) {
   display('Terminal SSH conectado.');
   view.connected = true;
   clipboardControls();
   resize(view);
  }
  else if (!result.open && view.connected) {
   display('Terminal SSH desconectado.');
   view.connected = false;
   clipboardControls();
  }
 };
 function enqueue(view, body) {
  view.queue = view.queue.catch(() => {}).then(async () => {
   if (active(view)) consume(view, await send(view, '/io', body));
  });
  return view.queue;
 }
 function resize(view) {
  if (!active(view) || !view.terminal || screen.hidden) return;
  view.fit.fit();
  const {cols, rows} = view.terminal;
  enqueue(view, {op:'resize', cols, rows}).catch(error => display(error.message));
 }
 new ResizeObserver(() => { if (current) resize(current); }).observe(screen);
 async function monitor(view) {
  if (!active(view)) return;
  try {
   if (view.linked && !view.closed) await enqueue(view, {op:'poll'});
   else {
    const data = await send(view, '');
    if (!active(view)) return;
    showState(view, data);
    if (!data.linked) display(data.detected ? 'ExamenConnect detectado. Introduce el código que muestra el agente.' :
      'Abre ExamenConnect para vincular la máquina Linux.');
   }
  } catch (error) {
   if (active(view)) {
    display(error.message);
    view.closed = true;
   }
  }
  if (active(view)) view.timer = setTimeout(() => monitor(view), view.linked ? 300 : 3000);
 }
 const webPreview = node('web-preview'), previewFrame = node('preview-frame');
 const previewPort = node('preview-port'), previewPath = node('preview-path');
 const previewStatus = node('preview-status');
 const toggleBrowser = node('toggle-browser'), toggleFiles = node('toggle-files');
 const toggleEditor = node('toggle-editor');
 toggleBrowser.onchange = () => {webPreview.hidden = !toggleBrowser.checked;};
 toggleFiles.onchange = () => {node('files').hidden = !toggleFiles.checked;};
 toggleEditor.onchange = () => {node('editor-panel').hidden = !toggleEditor.checked;};

 const previewDisplay = node('preview-display'), previewBox = node('preview-box');
 const resizeHandle = node('preview-resize');
 const zoomIn = node('preview-zoom-in'), zoomOut = node('preview-zoom-out');
 let zoom = 100, resizeStart;
 function setZoom(value) {
  zoom = Math.max(50, Math.min(200,value));
  previewBox.style.setProperty('--preview-zoom',String(zoom/100));
  previewBox.style.setProperty('--preview-viewport',10000/zoom+'%');
  node('preview-zoom-value').textContent = zoom+' %';
  zoomIn.disabled = zoom === 200;
  zoomOut.disabled = zoom === 50;
 }
 zoomIn.onclick = () => setZoom(zoom+10);
 zoomOut.onclick = () => setZoom(zoom-10);
 node('preview-zoom-reset').onclick = () => setZoom(100);
 resizeHandle.addEventListener('pointerdown', event => {
  if (event.button !== 0 || resizeStart) return;
  event.preventDefault();
  const {width,height} = previewBox.getBoundingClientRect();
  resizeStart = {id:event.pointerId,x:event.clientX,y:event.clientY,width,height};
  resizeHandle.setPointerCapture(event.pointerId);
  previewBox.classList.add('local-preview-resizing');
 });
 resizeHandle.addEventListener('pointermove', event => {
  if (resizeStart?.id !== event.pointerId) return;
  const {x,y,width,height} = resizeStart;
  previewBox.style.setProperty('--preview-width',Math.max(160,width+event.clientX-x)+'px');
  previewBox.style.setProperty('--preview-height',Math.max(180,height+event.clientY-y)+'px');
 });
 resizeHandle.addEventListener('lostpointercapture', () => {
  resizeStart = null;
  previewBox.classList.remove('local-preview-resizing');
 });
 function resetPreviewDimensions() {
  setZoom(100);
  previewBox.style.removeProperty('--preview-width');
  previewBox.style.removeProperty('--preview-height');
 }

 function hidePreview(view) {
  previewFrame.removeAttribute('src');
  previewDisplay.hidden = true;
  previewStatus.textContent = '';
  if (view?.previewRequested) {
   view.previewRequested = false;
   view.previewClosing = examFetch(view.url+'/preview', {method:'DELETE'}).catch(() => {});
  }
 }
 node('preview-close').onclick = () => hidePreview(current);
 node('preview-form').onsubmit = async event => {
  event.preventDefault();
  const view = current, button = event.currentTarget.querySelector('button');
  if (!view?.linked) return;
  previewStatus.textContent = 'Abriendo servicio web…';
  view.previewRequested = true;
  button.disabled = true;
  try {
   await view.previewClosing;
   if (!active(view) || !view.linked || !view.previewRequested) return;
   const result = await send(view, '/preview', {port:Number(previewPort.value), path:previewPath.value.trim() || '/'});
   if (!active(view) || !view.linked || !view.previewRequested) {
    examFetch(view.url+'/preview', {method:'DELETE'}).catch(() => {});
    return;
   }
   previewFrame.src = result.url;
   previewDisplay.hidden = false;
   previewStatus.textContent = '';
  } catch (error) {
   if (active(view) && !webPreview.hidden) previewStatus.textContent = error.message;
  } finally { button.disabled = false; }
 };
 function configurePreview(view, data) {
  if (!view.previewPorts && Array.isArray(data.previewPorts)) {
   view.previewPorts = data.previewPorts;
   previewPort.replaceChildren(...data.previewPorts.map(port => new Option(String(port), String(port))));
  }
  const available = data.linked && view.previewPorts?.length > 0;
  node('browser-option').hidden = !available;
  webPreview.hidden = !available || !toggleBrowser.checked;
  if (!available && view.previewRequested) hidePreview(view);
 }
 function showState(view, data) {
  view.linked = data.linked;
  configurePreview(view, data);
  if (!data.linked) {
   view.connected = false;
   view.preparation = null;
  } else if (data.initialFiles && !view.preparation) {
   view.preparation = send(view, '/prepare', {}).catch(error => {
    if (active(view)) display(error.message);
   });
  }
  clipboardControls();
  node('pair').hidden = data.linked;
  const filesAvailable = data.linked && data.editor;
  node('panels').hidden = !data.linked;
  toggleScreen.disabled = !view.terminal;
  node('explorer-option').hidden = !filesAvailable;
  node('editor-option').hidden = !filesAvailable;
  node('files').hidden = !filesAvailable || !toggleFiles.checked;
  node('editor-panel').hidden = !filesAvailable || !toggleEditor.checked;
  if (!data.linked && !screen.hidden) showScreen(false);
  setLocalFiles(filesAvailable ? view : null, send, data);
  node('open').hidden = !data.linked;
  node('close').hidden = !data.linked || !view.terminal || view.closed;
  if (data.linked && !view.notice) {
   display('ExamenConnect vinculado.');
   view.notice = true;
  }
  if (!data.linked && view.notice) {
   display('ExamenConnect se ha desconectado.');
   view.notice = false;
  }
 }
 async function pair(view, code) {
  try {
   const data = await send(view, '/pair', {code});
   if (active(view)) showState(view, data);
  } catch (error) {
   if (active(view)) display(error.message);
  }
 }
 node('pair').onsubmit = event => {
  event.preventDefault();
  if (current) pair(current, node('code').value);
  node('code').value = '';
 };
 node('open').onclick = async () => {
  const view = current;
  if (!view) return;
  toggleScreen.checked = true;
  toggleScreen.disabled = false;
  showScreen(true);
  if (!view.terminal) {
   screen.replaceChildren();
   view.terminal = new Terminal({convertEol:false, fontFamily:"monospace", fontSize:15, scrollback:2000, theme:theme()});
   view.fit = new FitAddon.FitAddon();
   view.terminal.loadAddon(view.fit);
   view.terminal.open(screen);
   view.terminal.onSelectionChange(clipboardControls);
   view.terminal.onData(data => {
    for (let offset=0; offset<data.length; offset+=16000)
     enqueue(view, {op:'input', data:data.slice(offset,offset+16000)}).catch(error => display(error.message));
   });
  }
  view.closed = false;
  view.connected = false;
  clipboardControls();
  view.terminal.reset();
  view.terminal.focus();
  node('close').hidden = false;
  display('Abriendo terminal SSH…');
  try {
   await enqueue(view, {op:'open'});
  } catch (error) {
   if (active(view)) display(error.message);
  }
 };
 node('close').onclick = async () => {
  const view = current;
  if (!view) return;
  try {
   await enqueue(view, {op:'close'});
   if (!active(view)) return;
   view.closed = true;
   node('close').hidden = true;
   display('Terminal SSH desconectado.');
  } catch (error) {
   if (active(view)) display(error.message);
  }
 };
 return task => {
  if (current?.id === task.id && task.type === 'local') return;
  if (current) {
   const previous = current;
   hidePreview(previous);
   clearTimeout(previous.timer);
   previous.terminal?.dispose();
   if (previous.linked) previous.queue.finally(() => send(previous, '/io', {op:'close'})).catch(() => {});
  }
  current = null;
  resetPreviewDimensions();
  webPreview.hidden = true;
  node('panels').hidden = true;
  node('files').hidden = true;
  node('editor-panel').hidden = true;
  previewPath.value = "/";
  panel.hidden = task.type !== 'local';
  setLocalFiles(null, send);
  if (panel.hidden) return;
  showScreen(false);
  toggleScreen.disabled = true;
  node('open').hidden = true;
  node('close').hidden = true;
  node('pair').hidden = false;
  const view = current = {id:task.id, url:Aula.url('/api/student/tasks/'+task.id+'/local'),
   queue:Promise.resolve(), closed:true};
  const key = 'examen-connect'+Aula.base, ticket = sessionStorage.getItem(key);
  sessionStorage.removeItem(key);
  if (ticket) pair(view, ticket).finally(() => monitor(view));
  else monitor(view);
 };
})();
function loadLocalTerminal(task) { localUI(task); }
