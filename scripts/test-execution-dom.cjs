const fs=require('fs'),path=require('path'),assert=require('node:assert/strict');
const {JSDOM}=require('jsdom');
const root=path.join(__dirname,'../src/main/resources/static');
const dom=new JSDOM(fs.readFileSync(path.join(root,'index.html'),'utf8'),{runScripts:'outside-only'});
const w=dom.window,d=w.document,element=id=>d.getElementById(id);
const rootApi='/api/student/executions';
let policy={mode:'both'},view={},sent=[],stopped=[];
const sleep=ms=>new Promise(r=>setTimeout(r,ms));
async function until(condition){for(let i=0;i<100&&!condition();i++)await sleep(10);assert.ok(condition());}
w.examFetch=async(url,options={})=>{
 let result;
 if(url==='/api/student/execution')result=policy;
 else if(url===rootApi){
  const body=JSON.parse(options.body);sent.push(body);
  view={id:'test',mode:body.mode,state:body.mode==='interactive'?'waiting':'queued',prompt:1,output:'Edad: '};result=view;
 }else if(url.endsWith('/input')){
  sent.push(JSON.parse(options.body));view={...view,state:'waiting',prompt:2,output:'Edad: > -2\nOtra: '};result=view;
 }else if(options.method==='DELETE'){
  stopped.push(url);view={...view,state:'done',message:'Ejecución detenida.',exitCode:null};result=view;
 }else result=view;
 return {ok:true,json:async()=>result};
};
w.eval('const $=id=>document.getElementById(id);let mode="python",busy=false;\n'+fs.readFileSync(path.join(root,'execution.js'),'utf8'));
(async()=>{
 await w.loadExecutionPolicy();
 assert.equal(element('execution-options').hidden,false);
 element('execution-mode').value='interactive';element('execution-mode').dispatchEvent(new w.Event('change'));
 assert.equal(element('batch-input').hidden,true);
 const running=w.runProgram({taskId:'a',stdin:'batch'});
 await until(()=>!element('execution-line-form').hidden);
 assert.equal(sent[0].stdin,'');assert.equal(sent[0].mode,'interactive');
 assert.equal(element('output').textContent,'Edad: ');
 element('execution-line').value='-2';
 element('execution-line-form').dispatchEvent(new w.Event('submit',{cancelable:true}));
 assert.equal(element('execution-line-form').hidden,true);
 await until(()=>!element('execution-line-form').hidden);
 assert.deepEqual(sent[1],{prompt:1,value:'-2'});
 element('execution-stop').click();
 await running;
 assert.equal(element('status').textContent,'Ejecución detenida.');
 assert.equal(element('run').disabled,false);
 policy={mode:'batch'};await w.loadExecutionPolicy();
 assert.equal(element('execution-options').hidden,false);
 assert.equal(element('execution-mode-option').hidden,true);
 assert.equal(element('batch-input').hidden,false);
 const batch=w.runProgram({taskId:'a',stdin:'18\n'});
 await until(()=>!element('execution-stop').hidden);
 assert.equal(element('execution-line-form').hidden,true);
 assert.equal(sent[2].mode,'batch');assert.equal(sent[2].stdin,'18\n');
 element('execution-stop').click();await batch;
 assert.deepEqual(stopped,[rootApi+'/test',rootApi+'/test']);
 console.log('OK: selector, consola interactiva y cancelación en ambos modos.');
})().catch(e=>{console.error(e);process.exitCode=1;}).finally(()=>dom.window.close());
