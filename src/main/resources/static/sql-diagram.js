let diagramSchema=null,diagramTask='',diagramGeneration=0,diagramSaving=null,diagramLoading=false;
let diagramPositions=new Map(),diagramZoom=1,diagramPanX=20,diagramPanY=20,diagramCards=new Map(),diagramRows=new Map();
const svgNS='http://www.w3.org/2000/svg';
const svgEl=(tag,attrs={})=>{const e=document.createElementNS(svgNS,tag);for(const [k,v]of Object.entries(attrs))e.setAttribute(k,String(v));return e;};
function loadSqlDiagram(task){
 const panel=$('sql-diagram-panel');if(!panel)return;
 diagramGeneration++;clearTimeout(diagramSaving);diagramTask=task.id;diagramSchema=null;diagramLoading=false;diagramPositions=new Map();diagramCards.clear();diagramRows.clear();const spring=task.type==='spring'&&task.resources?.database;panel.hidden=!(task.type==='sql'&&task.resources?.diagram||spring);if(spring)$('spring-diagram-slot').append(panel);else $('task-support-panels').append(panel);panel.open=false;
 $('diagram-tables').replaceChildren();$('diagram-lines').replaceChildren();$('diagram-message').textContent='Mueve las tablas desde su cabecera. El diagrama no modifica la base de datos.';
}
async function refreshOpenDiagram(){const panel=$('sql-diagram-panel');if(panel&&!panel.hidden&&panel.open)await refreshSqlDiagram();}
async function diagramGet(suffix){const response=await examFetch(studentUrl('/sql/diagram'+suffix)),value=await response.json();if(!response.ok)throw Error(value.error||'No se pudo leer el diagrama.');return value;}
async function refreshSqlDiagram(){
 if(diagramLoading||$('sql-diagram-panel').hidden)return;diagramLoading=true;const id=currentTaskId,generation=diagramGeneration;$('diagram-message').textContent='Leyendo la estructura actual…';
 try{const [schema,layout]=await Promise.all([diagramGet(''),diagramSchema?Promise.resolve(null):diagramGet('/layout')]);if(id!==currentTaskId||generation!==diagramGeneration)return;
  diagramSchema=schema;if(layout){diagramPositions=new Map(Object.entries(layout.positions||{}));diagramZoom=layout.zoom;diagramPanX=layout.panX;diagramPanY=layout.panY;}
  const names=new Set(schema.tables.map(t=>t.name));for(const name of diagramPositions.keys())if(!names.has(name))diagramPositions.delete(name);
  let nextY=0;for(let i=0;i<schema.tables.length;i+=3){const row=schema.tables.slice(i,i+3);row.forEach((t,j)=>{if(!diagramPositions.has(t.name))diagramPositions.set(t.name,{x:j*350,y:nextY,collapsed:false});});nextY+=Math.max(...row.map(t=>60+t.columns.length*48))+60;}
  renderSqlDiagram();$('diagram-message').textContent=schema.tables.length?schema.tables.length+' tablas · '+schema.relations.length+' relaciones declaradas. Las claves compuestas conservan todos sus campos.':'La base no contiene tablas.';
 }catch(e){if(id===currentTaskId&&generation===diagramGeneration)$('diagram-message').textContent=e.message;}
 finally{if(generation===diagramGeneration)diagramLoading=false;}
}
function diagramTransform(){$('diagram-world').style.transform='translate('+diagramPanX+'px,'+diagramPanY+'px) scale('+diagramZoom+')';}
function saveDiagramLayout(){
 if(!diagramSchema)return;const id=currentTaskId,generation=diagramGeneration;
 const payload=JSON.stringify({positions:Object.fromEntries(diagramPositions),zoom:diagramZoom,panX:diagramPanX,panY:diagramPanY});
 (async()=>{try{const response=await examFetch((globalThis.Aula?globalThis.Aula.url('/api/student/tasks/'):'/api/student/tasks/')+encodeURIComponent(id)+'/sql/diagram/layout',{method:'PUT',headers:{'Content-Type':'application/json'},body:payload});if(!response.ok){const d=await response.json();throw Error(d.error||'No se pudo guardar la distribución.');}}catch(e){if(id===currentTaskId&&generation===diagramGeneration)$('diagram-message').textContent=e.message;}})();
}

function renderSqlDiagram(){
 const host=$('diagram-tables');host.replaceChildren();diagramCards.clear();diagramRows.clear();if(!diagramSchema)return;
 for(const table of diagramSchema.tables){
  const card=document.createElement('article'),header=document.createElement('div'),name=document.createElement('strong'),fold=document.createElement('button'),fields=document.createElement('ul');
  card.className='sql-entity';card.title=(table.keys||[]).map(k=>(k.primary?'PK':'UQ')+' '+k.name+' ('+k.columns.join(', ')+')').join(' · ');header.className='sql-entity-header';header.tabIndex=0;header.setAttribute('aria-label','Mover tabla '+table.name);name.textContent=table.name;fold.type='button';const pos=diagramPositions.get(table.name);fold.textContent=pos.collapsed?'▸':'▾';fold.title=pos.collapsed?'Desplegar campos':'Plegar campos';fold.setAttribute('aria-expanded',String(!pos.collapsed));fold.setAttribute('aria-label',fold.title+' de '+table.name);fields.hidden=pos.collapsed;
  fold.onclick=()=>{pos.collapsed=!pos.collapsed;renderSqlDiagram();saveDiagramLayout();};header.append(name,fold);card.append(header,fields);
  for(const column of table.columns){const row=document.createElement('li'),label=document.createElement('code'),type=document.createElement('span'),badges=document.createElement('span');label.textContent=column.name;type.textContent=column.type+(column.nullable?' · NULL':' · NOT NULL');type.className='sql-column-type';badges.className='sql-column-keys';
   for(const [flag,text]of [[column.primary,'PK'],[column.foreign,'FK'],[column.unique,'UQ']])if(flag){const badge=document.createElement('b');badge.textContent=text;badge.title=text==='UQ'?(table.keys||[]).filter(k=>!k.primary&&k.columns.includes(column.name)).map(k=>k.name+' ('+k.columns.join(', ')+')').join('; '):text==='PK'?'Clave primaria':'Clave foránea';badges.append(badge);}
   row.append(label,badges,type);fields.append(row);diagramRows.set(table.name+'\0'+column.name,row);
  }
  card.style.left=pos.x+'px';card.style.top=pos.y+'px';host.append(card);diagramCards.set(table.name,card);
  header.onpointerdown=event=>{if(diagramResizeCorner(event)||event.target.closest('button')||event.button!==0)return;event.preventDefault();event.stopPropagation();const x=event.clientX,y=event.clientY,beforeX=pos.x,beforeY=pos.y;header.setPointerCapture(event.pointerId);
   header.onpointermove=e=>{pos.x=Math.max(0,Math.min(15000,beforeX+(e.clientX-x)/diagramZoom));pos.y=Math.max(0,Math.min(15000,beforeY+(e.clientY-y)/diagramZoom));card.style.left=pos.x+'px';card.style.top=pos.y+'px';drawSqlRelations();};
   const finish=()=>{header.onpointermove=null;header.onpointerup=null;header.onpointercancel=null;saveDiagramLayout();};header.onpointerup=finish;header.onpointercancel=finish;
  };
  header.onkeydown=event=>{if(event.target!==header)return;const delta=event.shiftKey?50:10,moves={ArrowLeft:[-delta,0],ArrowRight:[delta,0],ArrowUp:[0,-delta],ArrowDown:[0,delta]};if(!moves[event.key])return;event.preventDefault();const [x,y]=moves[event.key];pos.x=Math.max(0,Math.min(15000,pos.x+x));pos.y=Math.max(0,Math.min(15000,pos.y+y));card.style.left=pos.x+'px';card.style.top=pos.y+'px';drawSqlRelations();saveDiagramLayout();};
 }
 diagramTransform();drawSqlRelations();
}
function diagramAnchor(table,column,right){
 const position=diagramPositions.get(table),card=diagramCards.get(table);if(!position||!card)return null;
 const row=diagramRows.get(table+'\0'+column),width=card.offsetWidth||310;
 let dy=22;if(!position.collapsed&&row){const a=row.getBoundingClientRect(),b=card.getBoundingClientRect();dy=(a.top-b.top+a.height/2)/diagramZoom;}
 return{x:position.x+(right?width:0),y:position.y+dy};
}
function drawSqlRelations(){
 const svg=$('diagram-lines');svg.replaceChildren();if(!diagramSchema)return;
 let width=1200,height=600;for(const [name,card]of diagramCards){const p=diagramPositions.get(name);width=Math.max(width,p.x+650);height=Math.max(height,p.y+(card.offsetHeight||150)+100);}
 $('diagram-world').style.width=width+'px';$('diagram-world').style.height=height+'px';svg.setAttribute('width',width);svg.setAttribute('height',height);
 const defs=svgEl('defs'),marker=svgEl('marker',{id:'sql-fk-arrow',viewBox:'0 0 10 10',refX:9,refY:5,markerWidth:7,markerHeight:7,orient:'auto-start-reverse'}),arrow=svgEl('path',{d:'M 0 0 L 10 5 L 0 10 z'});marker.append(arrow);defs.append(marker);svg.append(defs);
 for(const relation of diagramSchema.relations){const from=diagramPositions.get(relation.from),to=diagramPositions.get(relation.to);if(!from||!to)continue;const self=relation.from===relation.to,right=self||to.x>=from.x;const a=diagramAnchor(relation.from,relation.columns[0],right),b=diagramAnchor(relation.to,relation.references[0],self||!right);if(!a||!b)continue;
  const bend=Math.max(65,Math.abs(b.x-a.x)*.5),x1=a.x+(right?bend:-bend),x2=self?b.x+bend:b.x+(right?-bend:bend),y2=self&&a.y===b.y?b.y+18:b.y;
  const path=svgEl('path',{d:'M '+a.x+' '+a.y+' C '+x1+' '+(self?a.y-45:a.y)+', '+x2+' '+(self?y2+45:y2)+', '+b.x+' '+y2,'marker-end':'url(#sql-fk-arrow)'});path.classList.add('sql-relation');const title=svgEl('title');title.textContent=relation.name+': '+relation.from+' ('+relation.columns.join(', ')+') → '+relation.to+' ('+relation.references.join(', ')+') · UPDATE '+relation.onUpdate+' · DELETE '+relation.onDelete;path.append(title);svg.append(path);
 }
}
function zoomSqlDiagram(factor){const stage=$('diagram-stage'),before=diagramZoom,next=Math.max(.2,Math.min(2,before*factor)),x=(stage.clientWidth||900)/2,y=(stage.clientHeight||560)/2;diagramPanX=x-(x-diagramPanX)*next/before;diagramPanY=y-(y-diagramPanY)*next/before;diagramZoom=next;diagramTransform();saveDiagramLayout();}
$('diagram-plus').onclick=()=>zoomSqlDiagram(1.2);$('diagram-minus').onclick=()=>zoomSqlDiagram(1/1.2);$('diagram-refresh').onclick=refreshSqlDiagram;
$('diagram-arrange').onclick=()=>{if(!diagramSchema)return;diagramPositions.clear();let y=0;for(let i=0;i<diagramSchema.tables.length;i+=3){const row=diagramSchema.tables.slice(i,i+3);row.forEach((t,j)=>diagramPositions.set(t.name,{x:j*350,y,collapsed:false}));const max=Math.max(...row.map(t=>60+t.columns.length*48));y+=max+60;}renderSqlDiagram();$('diagram-fit').click();};
$('diagram-fit').onclick=()=>{if(!diagramSchema?.tables.length)return;const stage=$('diagram-stage'),positions=[...diagramPositions.values()],minX=Math.min(...positions.map(p=>p.x)),minY=Math.min(...positions.map(p=>p.y));let maxX=0,maxY=0;for(const [name,card]of diagramCards){const p=diagramPositions.get(name);maxX=Math.max(maxX,p.x+(card.offsetWidth||310));maxY=Math.max(maxY,p.y+(card.offsetHeight||150));}diagramZoom=Math.max(.2,Math.min(1.5,((stage.clientWidth||900)-50)/(maxX-minX+80),((stage.clientHeight||560)-50)/(maxY-minY+40)));diagramPanX=25-minX*diagramZoom;diagramPanY=25-minY*diagramZoom;diagramTransform();saveDiagramLayout();};
$('sql-diagram-panel').ontoggle=()=>{if($('sql-diagram-panel').open&&!$('sql-diagram-panel').hidden&&!diagramSchema)refreshSqlDiagram();};
function diagramResizeCorner(event){const box=$('diagram-stage').getBoundingClientRect();return box.width>0&&box.height>0&&event.clientX>=box.right-26&&event.clientY>=box.bottom-26;}
$('diagram-stage').onpointerdown=event=>{if(diagramResizeCorner(event)||event.target.closest('.sql-entity')||event.button!==0)return;event.preventDefault();const stage=$('diagram-stage'),x=event.clientX,y=event.clientY,bx=diagramPanX,by=diagramPanY;stage.setPointerCapture(event.pointerId);stage.onpointermove=e=>{diagramPanX=Math.max(-19000,Math.min(19000,bx+e.clientX-x));diagramPanY=Math.max(-19000,Math.min(19000,by+e.clientY-y));diagramTransform();};const finish=()=>{stage.onpointermove=null;stage.onpointerup=null;stage.onpointercancel=null;saveDiagramLayout();};stage.onpointerup=finish;stage.onpointercancel=finish;};
window.addEventListener('resize',()=>{if(diagramSchema)drawSqlRelations();});
