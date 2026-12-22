const draftNamespace='admin-task-draft-session', draftPrefix='admin-task-draft:';
const draftSession=sessionStorage.getItem(draftNamespace)||Array.from(crypto.getRandomValues(new Uint8Array(16)),x=>x.toString(16).padStart(2,'0')).join('');
sessionStorage.setItem(draftNamespace,draftSession);
const draftDb=new Promise((resolve,reject)=>{
 const req=indexedDB.open('examen-admin-draft-files',1);
 req.onupgradeneeded=()=>req.result.createObjectStore('files');
 req.onsuccess=()=>resolve(req.result);req.onerror=()=>reject(req.error);
});
async function draftFiles(id,actions){
 const db=await draftDb,key=draftSession+':'+id;
 return new Promise((resolve,reject)=>{
  const tx=db.transaction('files',actions===undefined?'readonly':'readwrite'),store=tx.objectStore('files');
  const req=actions===undefined?store.get(key):actions.length?store.put(actions,key):store.delete(key);
  tx.oncomplete=()=>resolve(req.result||[]);tx.onabort=()=>reject(tx.error);
 });
}
async function clearAdminDrafts(){
 for(const id of Object.keys(sessionStorage).filter(k=>k.startsWith(draftPrefix))){
  await draftFiles(id.slice(draftPrefix.length),[]);sessionStorage.removeItem(id);
 }
 sessionStorage.removeItem(draftNamespace);
}
function resourceParts(url){
 const u=new URL(url,location.href), [,id,kind,tail]=u.pathname.match(/\/tasks\/([^/]+)\/([^/]+)(?:\/(.*))?$/);
 return {id:decodeURIComponent(id),kind,name:decodeURIComponent(tail||''),query:u.searchParams};
}
async function taskResource(url,options){
 const {id,kind,name,query}=resourceParts(url),queue=await draftFiles(id);
 if(options){
  const file=options.body instanceof FormData?options.body.get('file'):null;
  if(file&&file.size>(kind==='linux-initial'?10485760:kind==='java-files'?262144:kind==='sql'?1048576:2097152))throw Error('El archivo supera el tamaño permitido.');
  if(file&&!file.size)throw Error('El archivo está vacío.');
  const normalized=file?(kind==='linux-initial'?'initial.zip':kind==='network-initial'?'initial.json':file.name.normalize('NFKD').replace(/\p{M}/gu,'').trim().toLowerCase().replace(/\s+/g,'-')):undefined;
  if(file&&kind!=='sql'){
   const ext=kind==='linux-initial'?'zip':kind==='network-initial'?'json':kind==='java-files'?'txt|csv|json|xml|log|properties':kind==='statement-images'?'png|jpg|jpeg|webp|pdf|md|txt':'png|jpg|jpeg|webp';
   if(!new RegExp('^[a-z0-9][a-z0-9_-]{0,79}\\.('+ext+')$').test(normalized))throw Error('Nombre o extensión de archivo no permitidos.');
   if(kind==='java-files'||kind==='network-initial'||/\.(md|txt)$/.test(normalized)){
    const data=new TextDecoder('utf-8',{fatal:true}).decode(await file.arrayBuffer());if(data.includes('\0'))throw Error('El archivo debe ser texto UTF-8.');
   }
   if(normalized.endsWith('.pdf')&&await file.slice(0,5).text()!=='%PDF-')throw Error('El archivo no tiene una cabecera PDF válida.');
   if(/\.(png|jpe?g|webp)$/.test(normalized)){const bitmap=await createImageBitmap(file);bitmap.close();}
  }
  const order=options.method==='PUT'?JSON.parse(options.body):null;
  const next=queue.filter(a=>!(a.kind===kind&&(kind==='sql'||order&&a.order||!a.order&&a.name===(normalized||name))));
  if(file&&kind!=='sql'&&kind!=='network-initial'){
   const stored=await checked(url);
   if(stored.some(x=>(x.name||x.path)===normalized))
    next.push({kind,name:normalized,method:'DELETE',url:url+'/'+encodeURIComponent(normalized)});
  }
  if(options.method!=='DELETE'||kind==='sql'||(await checked(url.slice(0,url.lastIndexOf('/')))).some(x=>(x.name||x.path)===name))
   next.push({kind,name:normalized||name,file,order,method:options.method,url});
  if(next.length>180||next.reduce((sum,a)=>sum+(a.file?.size||0),0)>24*1024*1024)throw Error('El borrador supera el límite de archivos.');
  markTask(id);
  await draftFiles(id,next);return;
 }
 const changes=queue.filter(a=>a.kind===kind);
 if(kind==='sql'&&changes.length)return {ready:!!changes.at(-1).file,script:changes.at(-1).file?await changes.at(-1).file.text():''};
 if(kind==='java-files'&&name==='content'){
  const latest=changes.filter(a=>a.name===query.get('path')).at(-1);
  if(latest?.file)return {text:await latest.file.text()};
 }
 const result=await checked(url);
 if(!Array.isArray(result))return result;
 let items=result.map(x=>({...x}));
 for(const a of changes.filter(a=>!a.order).concat(changes.filter(a=>a.order))){
  if(a.order){const order=a.order;items.sort((x,y)=>(order.includes(x.name)?order.indexOf(x.name):1e6)-(order.includes(y.name)?order.indexOf(y.name):1e6));}
  else if(a.method==='DELETE')items=items.filter(x=>(x.name||x.path)!==a.name);
  else {
   const found=items.findIndex(x=>(x.name||x.path)===a.name),item={name:a.name,file:a.file};
   if(found<0)items.push(item);else items[found]=item;
  }
 }
 return items;
}
function resourceThumbnail(file,original,name){
 if(!file){const img=document.createElement('img');img.src=original;img.alt=name;return img;}
 const canvas=document.createElement('canvas');canvas.width=160;canvas.height=110;
 canvas.setAttribute('role','img');canvas.setAttribute('aria-label',name);
 createImageBitmap(file).then(bitmap=>{
  const ratio=Math.min(160/bitmap.width,110/bitmap.height),w=bitmap.width*ratio,h=bitmap.height*ratio;
  canvas.getContext('2d').drawImage(bitmap,(160-w)/2,(110-h)/2,w,h);bitmap.close();
 }).catch(()=>{});
 return canvas;
}
async function saveDraftFiles(id){
 let queue=await draftFiles(id);
 queue=queue.filter(a=>!a.order).concat(queue.filter(a=>a.order));
 while(queue.length){
  const a=queue[0],opts={method:a.method};
  if(a.file){opts.body=new FormData();opts.body.append('file',a.file,a.name);}
  if(a.value){opts.headers={'Content-Type':'application/json'};opts.body=JSON.stringify(a.value);}
  if(a.order){opts.headers={'Content-Type':'application/json'};const current=await checked(a.url),names=current.map(x=>x.name);opts.body=JSON.stringify(a.order.filter(n=>names.includes(n)).concat(names.filter(n=>!a.order.includes(n))));}
  await checked(a.url,opts);
  queue=queue.slice(1);await draftFiles(id,queue);
 }
}
