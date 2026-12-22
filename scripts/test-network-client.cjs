const fs=require('fs'),path=require('path'),assert=require('assert'),{JSDOM}=require('jsdom');
const root=path.join(__dirname,'../src/main/resources/static');
const dom=new JSDOM(fs.readFileSync(path.join(root,'index.html'),'utf8'),{url:'http://localhost:8083',runScripts:'outside-only',pretendToBeVisual:true}),w=dom.window;
w.setInterval=()=>0;w.HTMLElement.prototype.scrollIntoView=function(){};w.confirm=()=>true;
const id='a'.repeat(32),other='b'.repeat(32),doc=JSON.stringify({format:'netsim-lab',version:1,seed:1,lab:{id:'lab-1',name:'Inicial',devices:[],links:[],notes:[]}});
const tasks=[{id,type:'network',name:'Redes',statement:'Configura',resources:{}},{id:other,type:'python',name:'Python',statement:'',resources:{}}];
const initial=()=>({files:[{name:'Main.java',code:'package examen; class Main {}'}],activeJava:0,code:'',stdin:'',html:'',css:'',js:'',scratch:'',answers:{},network:''});
let saved={revision:0,selected:id,work:{[id]:{...initial(),network:doc},[other]:initial()}},puts=0;
w.examFetch=async(url,options={})=>{let data={};if(url==='/api/student/tasks')data=tasks;else if(url==='/api/student/draft'){if(options.method==='PUT'){saved={...JSON.parse(options.body),revision:saved.revision+1};puts++;}data=structuredClone(saved);}else if(url==='/api/student/exam-mode')data={mode:'exam'};return{ok:true,status:200,json:async()=>data};};
w.eval(['app.js','student-images.js','java-files.js','sql.js','network.js','learning.js','task-client.js'].map(f=>fs.readFileSync(path.join(root,f),'utf8')).join('\n')+'\nwindow.readNetwork=id=>taskDraft.work[id].network;');
const el=id=>w.document.getElementById(id),tick=()=>new Promise(r=>setTimeout(r,20));
(async()=>{
 await tick();assert(!el('network-lab').hidden);assert(el('run').hidden);assert(el('program').hidden);const frame=el('network-frame');assert.equal(frame.getAttribute('sandbox'),'allow-scripts');
 const channel=new URL(frame.src).searchParams.get('channel');
 const changed=doc.replace('Inicial','TRABAJO ALUMNO');
 function message(document,origin='null',source=frame.contentWindow){w.dispatchEvent(new w.MessageEvent('message',{origin,source,data:{channel,kind:'state',document}}));}
 message(changed,'https://otro.invalid');assert.equal(w.readNetwork(id),doc);
 message(changed);assert.equal(w.readNetwork(id),changed);
 frame.contentWindow.postMessage=data=>{if(data.action==='snapshot')w.dispatchEvent(new w.MessageEvent('message',{origin:'null',source:frame.contentWindow,data:{channel,kind:'state',request:data.request,document:changed}}));};
 await w.flushDraft();assert(puts>0);assert.equal(saved.work[id].network,changed);
 el('task').value=other;await el('task').onchange();assert(el('network-lab').hidden);assert(!el('network-frame'));assert(!el('run').hidden);
 message(doc);assert.equal(w.readNetwork(id),changed);
 await w.flushDraft();assert.equal(saved.work[id].network,changed);console.log('OK: aislamiento iframe, mensajes válidos, guardado y recogida antes de cambiar de tarea.');
})().catch(e=>{console.error(e);process.exitCode=1;}).finally(()=>dom.window.close());
