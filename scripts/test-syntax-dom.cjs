const fs=require('fs'),path=require('path'),assert=require('assert'),{JSDOM}=require('jsdom');
const root=path.join(__dirname,'../src/main/resources/static');
const dom=new JSDOM(fs.readFileSync(path.join(root,'index.html'),'utf8'),{runScripts:'outside-only',pretendToBeVisual:true}),w=dom.window;
w.eval("const $=id=>document.getElementById(id);let currentTaskId='t',mode='python',activeJava=0;"+['editor-tools.js','line-numbers.js','vendor/highlight.min.js','syntax-colors.js'].map(f=>fs.readFileSync(path.join(root,f),'utf8')).join('\n'));
(async()=>{
 const t=w.document.getElementById('code'),before='\tif a < 2:';
 t.value=before;t.setSelectionRange(before.length,before.length);
 t.dispatchEvent(new w.KeyboardEvent('keydown',{key:'Enter',bubbles:true,cancelable:true}));
 assert.equal(t.value,before+'\n\t');
 await new Promise(r=>setTimeout(r,40));
 const paint=t.parentNode.querySelector('.syntax-paint');
 assert(paint.querySelector('.hljs-keyword'));assert.equal(paint.textContent,t.value+'\n');
 t.dispatchEvent(new w.KeyboardEvent('keydown',{key:'z',ctrlKey:true,bubbles:true,cancelable:true}));
 assert.equal(t.value,before);
 console.log('OK: sangría, resaltado sin alterar texto y deshacer.');
})().catch(e=>{console.error(e);process.exitCode=1;}).finally(()=>dom.window.close());
