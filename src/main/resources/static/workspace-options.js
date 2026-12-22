const workspaceOptions=new Map();
try{
 for(const [id,settings] of JSON.parse(sessionStorage.getItem(workspaceStorageKey)||'[]')){
  workspaceOptions.set(id,settings);
 }
}catch{}

const wrapChoice=$('code-wrap'),layoutChoice=$('preview-layout');
const webWorkspace=$('web-workspace'),previewDivider=$('preview-divider');

function saveWorkspaceOptions(changes){
 workspaceOptions.set(currentTaskId,{...workspaceOptions.get(currentTaskId),...changes});
 try{sessionStorage.setItem(workspaceStorageKey,JSON.stringify([...workspaceOptions]));}catch{}
}

function applyWorkspaceOptions(){
 const settings=workspaceOptions.get(currentTaskId);
 wrapChoice.checked=settings?.wrap===true;
 layoutChoice.value=settings?.layout==='inline'?'inline':'block';
 $('preview-layout-option').hidden=mode!=='web';
 for(const {textarea} of numberedEditors){
  textarea.wrap=wrapChoice.checked?'soft':'off';
  textarea.closest('.numbered-editor').classList.toggle('code-wrap',wrapChoice.checked);
 }
 refreshLineNumbers();
 updatePreviewLayout();
}

function updatePreviewLayout(){
 const open=Boolean(frame),sideBySide=open&&layoutChoice.value==='inline';
 $('preview-panel').hidden=!open;
 $('stop').hidden=!open;
 previewDivider.hidden=!sideBySide;
 webWorkspace.classList.toggle('preview-inline',sideBySide);
 const split=workspaceOptions.get(currentTaskId)?.split??50;
 webWorkspace.style.setProperty('--editor-share',split+'%');
 previewDivider.setAttribute('aria-valuenow',String(split));
 updatePreviewZoom();
}

wrapChoice.onchange=()=>{
 saveWorkspaceOptions({wrap:wrapChoice.checked});
 applyWorkspaceOptions();
};
layoutChoice.onchange=()=>{
 saveWorkspaceOptions({layout:layoutChoice.value});
 updatePreviewLayout();
};

function setPreviewSplit(value){
 const split=Math.round(Math.max(25,Math.min(75,value)));
 if(String(split)===previewDivider.getAttribute('aria-valuenow'))return;
 saveWorkspaceOptions({split});
 updatePreviewLayout();
}

previewDivider.addEventListener('keydown',event=>{
 const current=Number(previewDivider.getAttribute('aria-valuenow'));
 const sizes={ArrowLeft:current-5,ArrowRight:current+5,Home:25,End:75};
 if(!Object.hasOwn(sizes,event.key))return;
 event.preventDefault();
 setPreviewSplit(sizes[event.key]);
});

previewDivider.addEventListener('pointerdown',event=>{
 if(event.button!==0||previewDivider.hasPointerCapture(event.pointerId))return;
 event.preventDefault();
 previewDivider.focus();
 previewDivider.setPointerCapture(event.pointerId);
 webWorkspace.classList.add('preview-dragging');
});
previewDivider.addEventListener('pointermove',event=>{
 if(!previewDivider.hasPointerCapture(event.pointerId))return;
 const bounds=webWorkspace.getBoundingClientRect();
 setPreviewSplit(100*(event.clientX-bounds.left)/bounds.width);
});
previewDivider.addEventListener('lostpointercapture',()=>{
 webWorkspace.classList.remove('preview-dragging');
});



const previewBox=$('preview-box'),resizePreview=$('preview-resize');
let previewResizeStart=null;

resizePreview.addEventListener('pointerdown',event=>{
 if(event.button!==0||previewResizeStart)return;
 event.preventDefault();
 const bounds=$('preview').getBoundingClientRect();
 previewResizeStart={id:event.pointerId,x:event.clientX,y:event.clientY,width:bounds.width,height:bounds.height};
 resizePreview.setPointerCapture(event.pointerId);
 webWorkspace.classList.add('preview-dragging');
});
resizePreview.addEventListener('pointermove',event=>{
 const start=previewResizeStart;
 if(start?.id!==event.pointerId)return;
 previewBox.style.setProperty('--preview-height',Math.max(180,start.height+event.clientY-start.y)+'px');
 if(layoutChoice.value!=='inline'){
  const available=$('preview-panel').clientWidth;
  const width=Math.min(available,Math.max(160,start.width+event.clientX-start.x));
  previewBox.style.setProperty('--preview-width',width+'px');
 }
});
resizePreview.addEventListener('lostpointercapture',()=>{
 previewResizeStart=null;
 webWorkspace.classList.remove('preview-dragging');
});

const zoomIn=$('preview-zoom-in'),zoomOut=$('preview-zoom-out'),zoomReset=$('preview-zoom-reset');
const minPreviewZoom=50,maxPreviewZoom=200;
function updatePreviewZoom(){
 const zoom=workspaceOptions.get(currentTaskId)?.zoom??100;
 previewBox.style.setProperty('--preview-zoom',String(zoom/100));
 previewBox.style.setProperty('--preview-viewport',10000/zoom+'%');
 $('preview-zoom-value').textContent=zoom+' %';
 zoomIn.disabled=zoom>=maxPreviewZoom;
 zoomOut.disabled=zoom<=minPreviewZoom;
}
function changePreviewZoom(step){
 const current=workspaceOptions.get(currentTaskId)?.zoom??100;
 const zoom=step?Math.max(minPreviewZoom,Math.min(maxPreviewZoom,current+step)):100;
 saveWorkspaceOptions({zoom});
 updatePreviewZoom();
}
zoomIn.onclick=()=>changePreviewZoom(10);
zoomOut.onclick=()=>changePreviewZoom(-10);
zoomReset.onclick=()=>changePreviewZoom(0);

if(currentTaskId)applyWorkspaceOptions();
