function loadLinux(task){
 const panel=document.getElementById('linux-lab'),frame=document.getElementById('linux-frame');if(!panel)return;
 const active=task.type==='linux';panel.hidden=!active;
 const source=active?(globalThis.Aula?globalThis.Aula.url('/linux-terminal.html?task='):'/linux-terminal.html?task=')+encodeURIComponent(task.id):'about:blank';
 if(frame.getAttribute('src')!==source)frame.src=source;
}
