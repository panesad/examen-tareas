let assertLocalFilesClean, confirmLocalTaskChange;
const setLocalFiles = (() => {
 const node = id => document.getElementById('local-'+id);
 const tabs = node('tabs'), closeDialog = node('close-file');
 const edit = node('edit'), editor = node('code-editor');
 const status = node('file-status'), listing = node('entries');
 let state;
 const modes = {sh:'bash', py:'python', java:'java', sql:'sql', js:'javascript', css:'css',
  html:'html', htm:'html', json:'json', xml:'xml', yaml:'yaml', yml:'yaml'};
 const language = file => modes[file?.filename.split('.').at(-1).toLowerCase()];
 function toolbar(context) {
  const mode = language(context.file);
  editor.dataset.language = mode === 'html' ? 'xml' : mode || 'plaintext';
  node('run').hidden = !context.options.languages.includes(mode);
  node('analyze').hidden = !context.options.analysis ||
   !['bash','python','java','sql','javascript','html','css'].includes(mode);
  if (typeof refreshLineNumbers === 'function') refreshLineNumbers();
  updateDirty();
 }
 const updateDirty = () => {
  node('edited').textContent = dirty(state?.file) ? 'Cambios sin guardar en Linux.' : '';
 };
 editor.addEventListener('input', () => {
  if (!state?.file) return;
  state.file.value = editor.value;
  state.file.result = '';
  node('results').textContent = '';
  updateDirty();
  const button = tabs.querySelector('[aria-pressed=true]');
  if (button) button.textContent = tabLabel(state.file);
 });
 editor.addEventListener('keydown', event => {
  if ((event.ctrlKey || event.metaKey) && event.key.toLowerCase() === 's') {
   event.preventDefault();
   event.stopPropagation();
   perform(save);
  }
 });
 const dirty = file => file && file.value !== file.text;
 const path = (...parts) => parts.filter(Boolean).join('/');
 const show = message => { status.textContent = message; };
 const hasDrafts = context => context && [...context.files.values()].some(dirty);
 const call = (context, body) => context.send(context.view, '/file', body);
 async function perform(action) {
  const context = state;
  if (!context || context.busy) return;
  context.busy = true;
  show('');
  try { await action(context); }
  catch (error) { if (state === context) show(error.message); }
  finally { context.busy = false; }
 }
 const tabLabel = file => file.filename.split('/').at(-1)+(dirty(file) ? ' *' : '');
 function activate(context, file) {
  context.file = file;
  if (state !== context) return;
  edit.hidden = !file;
  editor.value = file?.value ?? '';
  node('filename').textContent = file?.filename ?? '';
  node('results').textContent = file?.result ?? '';
  toolbar(context);
  renderTabs(context);
 }
 function renderTabs(context) {
  tabs.replaceChildren();
  for (const file of context.files.values()) {
   const tab = document.createElement('span'), open = document.createElement('button');
   const close = document.createElement('button');
   tab.className = 'local-file-tab';
   open.type = close.type = 'button';
   open.title = file.filename;
   open.textContent = tabLabel(file);
   open.setAttribute('aria-pressed',String(file === context.file));
   open.onclick = () => {if (!context.busy) activate(context,file);};
   close.textContent = '×';
   close.setAttribute('aria-label','Cerrar '+file.filename);
   close.onclick = () => perform(current => closeFile(current,file));
   tab.append(open,close);
   tabs.append(tab);
  }
 }
 function closeChoice(file) {
  node('close-file-title').textContent = '¿Guardar los cambios en '+file.filename+' antes de cerrar?';
  closeDialog.returnValue = 'cancel';
  return new Promise(resolve => {
   closeDialog.addEventListener('close', () => resolve(closeDialog.returnValue), {once:true});
   closeDialog.showModal();
  });
 }
 function removeFile(context,file) {
  const files = [...context.files.values()];
  context.files.delete(file.filename);
  if (context.file === file) {
   const index = files.indexOf(file);
   activate(context,files[index+1] || files[index-1]);
  } else if (state === context) renderTabs(context);
 }
 async function closeFile(context,file) {
  if (dirty(file)) {
   const choice = await closeChoice(file);
   if (state !== context || choice === 'cancel') return;
   if (choice === 'save') await save(context,file);
  }
  removeFile(context,file);
 }
 async function list(context, directory) {
  const result = await call(context, {op:'list', path:directory});
  if (state !== context) return;
  context.directory = directory;
  node('directory').textContent = '~/'+context.options.workspace+(directory ? '/'+directory : '');
  node('parent').disabled = !directory;
  listing.replaceChildren();
  if (result.limited) show('Se muestran las primeras 200 entradas.');
  for (const entry of result.entries) {
   const item = document.createElement('li'), button = document.createElement('button');
   button.type = 'button';
   button.textContent = entry.name+(entry.directory ? '/' : '');
   item.append(button);
   listing.append(item);
   const filename = path(directory, entry.name);
   const action = (label, callback) => {
    const control = document.createElement('button');
    control.type = 'button';
    control.textContent = label;
    control.setAttribute('aria-label', label+' '+entry.name);
    control.onclick = callback;
    item.append(' ', control);
   };
   if (!entry.directory) action('Renombrar', () => {
    const name = prompt('Nuevo nombre', entry.name);
    if (!name || name.includes('/') || name === entry.name) return;
    perform(async current => {
     await call(current, {op:'rename', path:filename, data:name});
     if (state !== current) return;
     const file = current.files.get(filename);
     if (file) {
      current.files.delete(filename);
      file.filename = path(directory, name);
      current.files.set(file.filename,file);
      activate(current,current.file);
     }
     await list(current, directory);
    });
   });
   action('Eliminar', () => {
    const affected = [...state.files.values()].filter(file =>
     file.filename === filename || entry.directory && file.filename.startsWith(filename+'/'));
    if (!confirm('¿Eliminar '+entry.name+' de la máquina Linux?'+
     (affected.some(dirty) ? ' Sus cambios sin guardar se perderán.' : ''))) return;
    perform(async current => {
     await call(current, {op:'delete', path:filename});
     if (state !== current) return;
     for (const file of affected) removeFile(current,file);
     await list(current, directory);
    });
   });
   button.onclick = () => {
    perform(async current => {
     const next = path(directory, entry.name);
     if (entry.directory) await list(current, next);
     else await read(current, next);
    });
   };
  }
 }
 async function read(context, filename, reload = false) {
  const existing = context.files.get(filename);
  if (existing && !reload) {activate(context,existing);return;}
  const result = await call(context, {op:'read', path:filename});
  if (state !== context) return;
  if (reload && existing?.value !== reload.value) return;
  const file = {filename,text:result.text,value:result.text,version:result.version};
  context.files.set(filename,file);
  activate(context,file);
 }
 const refresh = () => perform(context => list(context, context.directory));
 node('toggle-files').addEventListener('change', event => {if (event.target.checked) refresh();});
 node('refresh').onclick = refresh;
 node('parent').onclick = () => perform(context =>
  list(context, context.directory.split('/').slice(0,-1).join('/')));
 node('new-file').onclick = () => create(false);
 node('new-folder').onclick = () => create(true);
 function create(directory) {
  const name = prompt(directory ? 'Nombre de la nueva carpeta' : 'Nombre del nuevo archivo');
  if (!name || name.includes('/')) return;
  perform(async context => {
   const filename = path(context.directory, name);
   await call(context, {op:directory?'mkdir':'create', path:filename, data:''});
   if (state !== context) return;
   await list(context, context.directory);
   if (!directory && state === context) await read(context, filename);
  });
 }
 async function save(context, file = context.file) {
  if (!file) return;
  const text = file.value;
  const result = await call(context, {op:'save', path:file.filename, version:file.version, data:text});
  file.text = text;
  file.version = result.version;
  if (state === context) {
   updateDirty();
   renderTabs(context);
   show('Archivo guardado en Linux.');
  }
 }
 node('save').onclick = () => perform(save);
 function diagnostics(result) {
  if (Array.isArray(result)) return result.map(d => [d.line, d.column, d.message].join(' · ')).join('\n') ||
   'Sin incidencias detectadas.';
  return [result.out, result.err, result.truncated ? '[Salida truncada]' : '', 'Código de salida: '+result.exit]
   .filter(Boolean).join('\n');
 }
 node('run').onclick = () => perform(async context => {
  const file = context.file, mode = language(file);
  if (!file || !context.options.languages.includes(mode)) return;
  const selection = mode === 'sql' ? editor.value.slice(editor.selectionStart, editor.selectionEnd) : '';
  if (!selection && dirty(file)) await save(context);
  const result = await context.send(context.view, '/command', {mode:'run', language:mode,
   path:file.filename, data:selection});
  file.result = diagnostics(result);
  if (state === context && context.file === file) node('results').textContent = file.result;
 });
 node('analyze').onclick = () => perform(async context => {
  const file = context.file, mode = language(file), source = editor.value;
  if (!file || !context.options.analysis) return;
  let result;
  if (mode === 'sql') result = await requestSqlAnalysis(source);
  else if (['html','css','javascript'].includes(mode))
   result = await requestWebAnalysis({[mode === 'javascript' ? 'js' : mode]:source});
  else result = await context.send(context.view, '/command', {mode:'analyze', language:mode,
   path:file.filename, data:source});
  if (file.value !== source) return;
  file.result = diagnostics(result.diagnostics || result);
  if (state === context && context.file === file) node('results').textContent = file.result;
 });
 node('restore').onclick = () => {
  const file = state?.file;
  if (file && (!dirty(file) || confirm('¿Descartar los cambios de '+file.filename+'?')))
   perform(context => read(context,file.filename,{value:file.value}));
 };
 window.addEventListener('beforeunload', event => {
  if ([...drafts.values()].some(hasDrafts)) event.preventDefault();
 });
 const drafts = new Map();
 confirmLocalTaskChange = () => !hasDrafts(state) ||
  confirm('Hay cambios sin guardar en Linux. ¿Cambiar de tarea y mantenerlos en esta pestaña?');

 assertLocalFilesClean = () => {
  if ([...drafts.values()].some(hasDrafts))
   throw Error('Guarda o restaura los cambios pendientes del editor de Terminal local antes de enviar.');
 };

 return (view, send, options) => {
  if (state?.view === view) return;
  if (!view) {
   state = null;
   tabs.replaceChildren();
   edit.hidden = true;
   editor.value = '';
   return;
  }
  const previous = drafts.get(view.id);
  state = {view,send,options,directory:previous?.directory || '',files:previous?.files || new Map()};
  drafts.set(view.id,state);
  activate(state,previous?.file);
  listing.replaceChildren();
  show('');
  if (node('toggle-files').checked) refresh();
 };
})();
