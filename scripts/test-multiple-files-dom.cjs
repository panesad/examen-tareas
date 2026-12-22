const fs=require('fs'),path=require('path'),assert=require('node:assert/strict'),{JSDOM}=require('jsdom');
const root=path.join(__dirname,'../src/main/resources/static'),dom=new JSDOM(fs.readFileSync(path.join(root,'index.html'),'utf8'),{url:'http://localhost/',runScripts:'outside-only'}),w=dom.window;
w.confirm=()=>true;w.setInterval=()=>0;
w.eval(`var currentTaskId='s',taskList=[{id:'s',resources:{multipleFiles:true},initialWork:{files:[{name:'main.sql',code:'SELECT 1;'}]}},{id:'w',resources:{multipleFiles:true},initialWork:{files:[{name:'index.html',code:'<a href="otro.html">Otro</a>'}]}},{id:'p',resources:{multipleFiles:false},initialWork:{files:[{name:'main.py',code:''}]}}],draftReady=true;function markDirty(){};function studentUrl(s){return '/api/student/tasks/w'+s};async function runSql(code){window.executed=code};`+fs.readFileSync(path.join(root,'app.js'),'utf8').replace('const javaFiles=','var javaFiles=').replace('let activeJava=','var activeJava=').replace('let previewPages=','var previewPages=')+fs.readFileSync(path.join(root,'editor-tools.js'),'utf8'));
const el=id=>w.document.getElementById(id),run=x=>w.eval(x);
function add(name){el('add-file').click();el('filename').value=name;el('java-file-form').dispatchEvent(new w.Event('submit',{cancelable:true}));assert.equal(el('filename-error').textContent,'');}
(async()=>{
run(`mode='sql';javaFiles.splice(0,javaFiles.length,{name:'main.sql',code:'SELECT 1;'});activeJava=0;showJava();`);add('segunda');assert.equal(run('javaFiles[1].name'),'segunda.sql');el('sql-code').value='SELECT 2;';el('run').click();await new Promise(r=>setTimeout(r,0));assert.equal(w.executed,'SELECT 2;');
const sqlEditor=el('sql-code'),script='SELECT 2;\nSELECT 3;\nSELECT 4;';
sqlEditor.value=script;
sqlEditor.setSelectionRange(10,19,'backward');
el('run').click();await new Promise(r=>setTimeout(r,0));
assert.equal(w.executed,'SELECT 3;');assert.equal(sqlEditor.value,script);
sqlEditor.setSelectionRange(12,12);
el('run').click();await new Promise(r=>setTimeout(r,0));
assert.equal(w.executed,script);
sqlEditor.value='SELECT 2;';
assert.equal(el('code').value,'');assert(w.document.querySelector('[data-editor="sql-code"].restore-initial-code').disabled);el('java-tabs').firstChild.click();assert.equal(el('sql-code').value,'SELECT 1;');assert.equal(run('javaFiles[1].code'),'SELECT 2;');assert(el('delete-file').disabled);
run(`currentTaskId='w';mode='web';javaFiles.splice(0,javaFiles.length,{name:'index.html',code:'<a href="otro.html">Otro</a>'});activeJava=0;showJava();`);add('otro');assert.equal(run('javaFiles[1].name'),'otro.html');el('html').value='<p>Segunda</p>';el('css').value='body{color:red}';el('java-tabs').firstChild.click();assert.equal(el('css').value,'body{color:red}');assert.equal(run('javaFiles[1].code'),'<p>Segunda</p>');run(`previewPages=new Map(javaFiles.map(f=>[f.name,f.code]));`);assert.equal(run(`previewTarget('./otro.html#seccion').name`),'otro.html');for(const href of ['../otro.html','https://a.test/otro.html','/otro.html','//otro.html','no.html','otro.html\\x'])assert.equal(run(`previewTarget(${JSON.stringify(href)})`),null);assert.equal(run('activeJava'),0);
w.PreviewImages={css:s=>s,html:s=>s,install:()=>{}};w.examFetch=async()=>({ok:true,json:async()=>({images:{}})});await w.preview();const iframe=el('preview').querySelector('iframe');let rendered;iframe.contentWindow.postMessage=data=>rendered=data;iframe.onload();assert(rendered.doc.includes('Otro'));const firstDoc=rendered.doc;const token=firstDoc.match(/token:("[a-f0-9]+")/)[1];w.dispatchEvent(new w.MessageEvent('message',{source:iframe.contentWindow,data:{kind:'exam-navigate',token:JSON.parse(token),href:'otro.html'}}));assert(iframe.onload);iframe.contentWindow.postMessage=data=>rendered=data;iframe.onload();assert(rendered.doc.includes('<p>Segunda</p>'));assert.equal(run('activeJava'),0);assert(el('html').value.includes('Otro'));w.closePreview();
run(`currentTaskId='p';mode='python';javaFiles.splice(0,javaFiles.length,{name:'main.py',code:''});activeJava=0;showJava();`);assert.equal(el('code-label').textContent,'Código Python');assert(el('add-file').disabled);add('prohibido');assert.equal(run('javaFiles.length'),1);
console.log('OK: archivos SQL/HTML, ejecución visible, protección, CSS común, rutas internas y modo de archivo único.');
})().catch(e=>{console.error(e);process.exitCode=1}).finally(()=>w.close());
