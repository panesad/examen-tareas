/* Marked 17.0.5 tokenizes Markdown; this renderer builds only safe DOM nodes.
   Raw HTML is text. Links and images cannot navigate or request remote content. */
(()=>{
 function decoded(text){const t=document.createElement('textarea');t.innerHTML=String(text||'').replace(/</g,'&lt;');return t.value;}
 function render(host,source){host.replaceChildren();host.classList.add('markdown-content');try{const tokens=globalThis.marked.lexer(String(source||''),{gfm:true});build(host,tokens,0);}catch{host.textContent=source;}}
 function build(host,tokens,depth){if(depth>40)throw Error('Markdown demasiado anidado');for(const token of tokens||[]){let node;const children=t=>build(t,token.tokens||[],depth+1);switch(token.type){
 case 'space':continue;
 case 'heading':node=document.createElement('h'+Math.min(6,Math.max(1,token.depth)));children(node);break;
 case 'paragraph':node=document.createElement('p');children(node);break;
 case 'text':if(token.tokens){build(host,token.tokens,depth+1);continue;}host.append(document.createTextNode(decoded(token.text)));continue;
 case 'escape':host.append(document.createTextNode(token.text||''));continue;
 case 'strong':case 'em':case 'del':node=document.createElement(token.type);children(node);break;
 case 'codespan':node=document.createElement('code');node.textContent=token.text;break;
 case 'code':node=document.createElement('pre');{const code=document.createElement('code');code.textContent=token.text;node.append(code);}break;
 case 'br':node=document.createElement('br');break;
 case 'hr':node=document.createElement('hr');break;
 case 'blockquote':node=document.createElement('blockquote');children(node);break;
 case 'list':node=document.createElement(token.ordered?'ol':'ul');if(token.ordered&&Number.isSafeInteger(token.start)&&token.start>0)node.start=token.start;for(const item of token.items){const li=document.createElement('li');if(item.task)li.append(document.createTextNode(item.checked?'☑ ':'☐ '));build(li,item.tokens,depth+1);node.append(li);}break;
 case 'table':node=document.createElement('div');node.className='markdown-table-wrap';{const table=document.createElement('table'),head=document.createElement('thead'),tr=document.createElement('tr'),body=document.createElement('tbody');const cell=(value,tag)=>{const c=document.createElement(tag);build(c,value.tokens,depth+1);if(['left','right','center'].includes(value.align))c.className='md-align-'+value.align;return c;};for(const value of token.header)tr.append(cell(value,'th'));head.append(tr);for(const row of token.rows){const r=document.createElement('tr');for(const value of row)r.append(cell(value,'td'));body.append(r);}table.append(head,body);node.append(table);}break;
 case 'link':node=document.createElement('span');children(node);break;
 case 'image':node=document.createElement('span');node.textContent='[Imagen: '+decoded(token.text)+']';break;
 case 'html':host.append(document.createTextNode(token.text||token.raw||''));continue;
 default:host.append(document.createTextNode(token.text||token.raw||''));continue;
 }host.append(node);}}
 window.MarkdownView={render};
 window.renderTaskMarkdown=task=>{for(const [id,field,flag]of [['statement','statement','statementMarkdown'],['glossary','glossary','glossaryMarkdown']]){const original=document.getElementById(id);if(!original)continue;let view=document.getElementById(id+'-markdown');if(!view){view=document.createElement('div');view.id=id+'-markdown';view.setAttribute('aria-label',id==='statement'?'Enunciado de la actividad':'Glosario de sintaxis');original.after(view);}const enabled=task.resources?.[flag]===true;original.hidden=enabled;view.hidden=!enabled;if(enabled)render(view,task[field]||'');else view.replaceChildren();}};
 window.refreshMarkdownPreviews=()=>{for(const field of ['statement','glossary']){const flag=document.getElementById('opt-'+(field==='statement'?'statementMarkdown':'glossaryMarkdown')),button=document.getElementById('preview-'+field),view=document.getElementById('preview-'+field+'-content'),input=document.getElementById('task-'+field);if(!flag||!button||!view||!input)continue;button.hidden=!flag.checked;if(!flag.checked){view.hidden=true;button.setAttribute('aria-expanded','false');}if(!view.hidden)render(view,input.value);}};
 window.addEventListener('DOMContentLoaded',()=>{for(const field of ['statement','glossary']){const button=document.getElementById('preview-'+field),input=document.getElementById('task-'+field);if(button)button.onclick=()=>{const view=document.getElementById('preview-'+field+'-content');view.hidden=!view.hidden;button.setAttribute('aria-expanded',String(!view.hidden));refreshMarkdownPreviews();};if(input)input.addEventListener('input',refreshMarkdownPreviews);}});
})();
