let localOptionsTask, readLocalOptions;
async function loadLocalOptions(task) {
 const node = id => document.getElementById('local-'+id);
 const panel = node('admin'), status = node('options-status');
 const editor = node('enable-editor'), terminal = node('terminal-evidence');
 const archive = node('archive-evidence'), script = node('check-file');
 const initial = node('enable-initial'), zip = node('initial-zip'), useScript = node('enable-script');
 const execution = node('language-options'), workspace = node('workspace');
 const languages = [...execution.querySelectorAll('input')];
 const preview = node('script-preview');
 const web = node('enable-preview'), ports = node('preview-ports');
 localOptionsTask = task;
 readLocalOptions = null;
 panel.hidden = task.type !== 'local';
 for (const id of ['evidence','enable-initial-label','enable-editor-label','enable-preview-label']) node(id).hidden = panel.hidden;
 if (panel.hidden) return;
 const update = () => {
  execution.hidden = !editor.checked;
  node('preview-options').hidden = !web.checked;
  node('initial-options').hidden = !initial.checked;
  node('script-options').hidden = !useScript.checked;
 };
 function describe(content, pending = false) {
  node('script-state').textContent = content ? (pending ? 'Script pendiente de guardar.' : 'Script guardado.') : 'Sin script guardado.';
  preview.hidden = !content;
  node('script-content').textContent = content;
 }
 status.textContent = 'Cargando opciones de Terminal local…';
 script.value = '';
 zip.value = '';
 preview.open = false;
 describe('');
 editor.onchange = initial.onchange = useScript.onchange = web.onchange = update;
 try {
  const response = await examFetch(Aula.url('/admin/api/tasks/'+task.id+'/local'));
  if (!response.ok) throw Error('No se pudieron cargar las opciones.');
  const options = await response.json();
  if (localOptionsTask !== task) return;
  editor.checked = options.editor;
  ports.value = (options.previewPorts || []).join(', ');
  web.checked = Boolean(ports.value);
  for (const language of languages) language.checked = options.languages.includes(language.value);
  terminal.checked = options.terminal;
  archive.checked = options.archive;
  workspace.value = '~/'+options.workspace;
  initial.checked = Boolean(options.initialZip);
  useScript.checked = Boolean(options.script);
  node('initial-state').textContent = initial.checked ? 'ZIP guardado.' : 'Sin ZIP guardado.';
  describe(options.script);
  update();
  status.textContent = '';

  async function scriptContent(file) {
   if (!file) return options.script;
   if (!file.name.toLowerCase().endsWith('.sh') || file.size > 32768)
    throw Error('Elige un archivo .sh de hasta 32 KiB.');
   return new TextDecoder('utf-8', {fatal:true}).decode(await file.arrayBuffer());
  }
  script.onchange = async () => {
   const file = script.files[0];
   try {
    const content = await scriptContent(file);
    if (localOptionsTask === task && script.files[0] === file) {
     describe(content, Boolean(file));
     status.textContent = '';
    }
   } catch (error) {
    if (localOptionsTask === task && script.files[0] === file) {
     describe('');
     status.textContent = error.message;
    }
   }
  };
  readLocalOptions = async () => {
   const settings = {editor:editor.checked, terminal:terminal.checked, archive:archive.checked, workspace:workspace.value,
    languages:editor.checked ? languages.filter(item => item.checked).map(item => item.value) : []};
   if (web.checked) {
    const values = ports.value.trim().split(/[ ,]+/);
    if (!values.every(value => /^[0-9]{1,5}$/.test(value) && Number(value) >= 1 && Number(value) <= 65535)
        || new Set(values.map(Number)).size > 5)
     throw Error('Indica hasta cinco puertos HTTP entre 1 y 65535.');
    settings.previewPorts = [...new Set(values.map(Number))];
   } else settings.previewPorts = [];
   const wantsInitial = initial.checked, wantsScript = useScript.checked;
   const zipFile = wantsInitial ? zip.files[0] : null;
   const scriptFile = wantsScript ? script.files[0] : null;
   if (zipFile && (!zipFile.name.toLowerCase().endsWith('.zip') || zipFile.size > 131072))
    throw Error('Elige un ZIP de hasta 128 KiB.');
   let initialZip = wantsInitial ? options.initialZip : '';
   if (zipFile) {
    const bytes = new Uint8Array(await zipFile.arrayBuffer());
    let binary = '';
    for (let i=0;i<bytes.length;i+=8192) binary += String.fromCharCode(...bytes.subarray(i,i+8192));
    initialZip = btoa(binary);
   }
   if (wantsInitial && !initialZip) throw Error('Selecciona el ZIP de archivos iniciales.');
   const content = wantsScript ? await scriptContent(scriptFile) : '';
   if (wantsScript && !content.trim()) throw Error('Selecciona un script de comprobaciones con contenido.');
   if (!settings.terminal && !settings.archive && !content.trim())
    throw Error('Selecciona al menos una modalidad de evidencia.');
   return {...settings, script:content, initialZip};
  };
 } catch (error) {
  if (localOptionsTask === task) status.textContent = error.message;
 }
}
