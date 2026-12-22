/* The textarea remains the only editable surface. The colored layer is inert. */
// Positions refer to the original textarea, including skipped strings/comments.
function bracketPairs(chunks){
 const stack=[],tokens=[],opening='([{',closing=')]}';
 for(let n=0;n<chunks.length;n++)for(let i=0;i<chunks[n].length;i++){
  const ch=chunks[n][i],kind=opening.indexOf(ch),close=closing.indexOf(ch);
  if(kind<0&&close<0)continue;
  const index=tokens.length,token={n,i,kind:kind>=0?kind:close,color:kind>=0?stack.length%3:null,partner:-1};tokens.push(token);
  if(kind>=0){stack.push(index);continue;}
  const top=stack.at(-1);
  if(top!==undefined&&tokens[top].kind===close){stack.pop();token.color=tokens[top].color;token.partner=top;tokens[top].partner=index;}
 }
 return tokens;
}
function paintBrackets(root){
 const walker=document.createTreeWalker(root,NodeFilter.SHOW_TEXT),nodes=[];
 const skip='.hljs-comment,.hljs-quote,.hljs-string,.hljs-regexp';let absolute=0;
 for(let node=walker.nextNode();node;node=walker.nextNode()){
  if(!node.parentElement.closest(skip))nodes.push({node,start:absolute});absolute+=node.data.length;
 }
 const parts=bracketPairs(nodes.map(x=>x.node.data)),byNode=new Map(),index=new Map();
 for(const part of parts){part.offset=nodes[part.n].start+part.i;if(!byNode.has(part.n))byNode.set(part.n,[]);byNode.get(part.n).push(part);}
 for(const [n,marks]of byNode){
  const node=nodes[n].node,frag=document.createDocumentFragment();let start=0;
  for(const part of marks){
   frag.append(node.data.slice(start,part.i));const span=document.createElement('span');
   span.className='bracket-token'+(part.color===null?'':' bracket-'+part.color);span.dataset.bracketOffset=String(part.offset);span.textContent=node.data[part.i];
   index.set(part.offset,{span,mate:part.partner<0?null:parts[part.partner].offset});frag.append(span);start=part.i+1;
  }
  frag.append(node.data.slice(start));node.replaceWith(frag);
 }
 return index;
}
const htmlVoidTags=new Set('area base br col embed hr img input link meta param source track wbr'.split(' '));
const htmlRawTextTags=new Set('script style textarea title xmp iframe noembed noframes'.split(' '));
function htmlTagPairs(root){
 const positions=new Map(),walker=document.createTreeWalker(root,NodeFilter.SHOW_TEXT);
 let offset=0;
 for(let node=walker.nextNode();node;node=walker.nextNode()){
  const span=node.parentElement.closest('.hljs-tag');
  if(span&&!positions.has(span))positions.set(span,offset);
  offset+=node.data.length;
 }
 const tags=[],stack=[],openings=new Map();
 let rawText=null;
 for(const [span,start] of positions){
  const text=span.textContent,name=span.querySelector('.hljs-name')?.textContent.toLowerCase();
  if(!name||!text.endsWith('>')||htmlVoidTags.has(name))continue;
  const closing=text.startsWith('</');
  if(rawText&&!(closing&&rawText===name))continue;
  const tag={span,start,end:start+text.length,mate:null};
  if(!closing){
   if(text.endsWith('/>'))continue;
   stack.push(tag);
   tag.name=name;
   tag.previous=openings.get(name);
   openings.set(name,tag);
   if(htmlRawTextTags.has(name))rawText=name;
  }else{
   const opening=openings.get(name);
   if(!opening)continue;
   while(stack.length){
    const discarded=stack.pop();
    if(discarded.previous)openings.set(discarded.name,discarded.previous);
    else openings.delete(discarded.name);
    if(discarded===opening)break;
   }
   opening.mate=tag;
   tag.mate=opening;
   rawText=null;
  }
  tags.push(tag);
 }
 return tags;
}
function selectedHtmlTag(tags,from,to){
 // Find the only tag that can contain the selection, including its delimiters.
 let low=0,high=tags.length;
 while(low<high){
  const middle=Math.floor((low+high)/2);
  if(tags[middle].start<=from)low=middle+1;
  else high=middle;
 }
 const tag=tags[low-1];
 if(!tag?.mate)return null;
 if(from===to)return from>tag.start&&from<tag.end?tag:null;
 return to<=tag.end?tag:null;
}
function updateBracketSelection(editor){
 for(const span of editor.activeBrackets||[])span.classList.remove('bracket-match','bracket-unmatched');editor.activeBrackets=[];
 const t=editor.textarea;if(document.activeElement!==t||t.value!==editor.value)return;
 const from=t.selectionStart,to=t.selectionEnd;
 const tag=selectedHtmlTag(editor.tags,from,to);
 if(tag){
  editor.activeBrackets=[tag.span,tag.mate.span];
  for(const span of editor.activeBrackets)span.classList.add('bracket-match');
  return;
 }
 if(to-from>1)return;
 const candidates=from===to?[from-1,from]:[from];const bracket=candidates.map(at=>editor.brackets?.get(at)).find(Boolean);if(!bracket)return;
 if(bracket.mate===null){bracket.span.classList.add('bracket-unmatched');editor.activeBrackets=[bracket.span];return;}
 const other=editor.brackets.get(bracket.mate);if(!other)return;
 for(const mark of [bracket.span,other.span])mark.classList.add('bracket-match');editor.activeBrackets=[bracket.span,other.span];
}
function scheduleBracketSelection(editor){if(editor.matchPending)return;editor.matchPending=true;requestAnimationFrame(()=>{editor.matchPending=false;updateBracketSelection(editor);});}
function fitSyntaxWidth(editor){
 const wrap=editor.textarea.wrap==='soft';
 editor.paint.style.width=wrap&&editor.textarea.clientWidth?editor.textarea.clientWidth+'px':'';
 if(wrap&&editor.textarea.clientWidth)fitWrappedLineNumbers(editor);
}
function fitWrappedLineNumbers(editor){
 const numbers=editor.surface.parentElement.querySelector('.line-numbers');
 if(!numbers)return;
 const count=editor.textarea.value.split('\n').length;
 const walker=document.createTreeWalker(editor.paint,NodeFilter.SHOW_TEXT),range=document.createRange(),tops=[];
 let lineStart=true;
 for(let node=walker.nextNode();node&&tops.length<=count;node=walker.nextNode()){
  for(let offset=0;offset<node.length;offset++){
   if(lineStart){
    range.setStart(node,offset);
    range.setEnd(node,offset+1);
    const rect=range.getClientRects()[0];
    if(!rect)return;
    tops.push(rect.top);
   }
   lineStart=node.data[offset]==='\n';
  }
 }
 if(tops.length<count)return;
 if(numbers.children.length!==count){
  numbers.replaceChildren(...Array.from({length:count},(_,index)=>{
   const number=document.createElement('span');
   number.textContent=String(index+1);
   return number;
  }).flatMap((number,index)=>index?['\n',number]:[number]));
 }
 for(let index=0;index<count;index++){
  numbers.children[index].style.height=index+1<tops.length?(tops[index+1]-tops[index])+'px':'';
 }
}

const colorEditors=[];
function scheduleSyntaxColors(){
 for(const e of colorEditors){
  if(e.pending)continue;e.pending=true;
  requestAnimationFrame(()=>{
   e.pending=false;
   const lang=e.lang(),value=e.textarea.value;
   const revision=typeof analysisRevision==='undefined'?0:analysisRevision;if(value===e.value&&lang===e.language&&revision===e.analysisRevision){updateBracketSelection(e);fitSyntaxWidth(e);return;}e.analysisRevision=revision;
   e.value=value;e.language=lang;
   try{
    if(!window.hljs?.getLanguage(lang))throw Error();
    e.paint.innerHTML=window.hljs.highlight(value,{language:lang,ignoreIllegals:true}).value+'\n';
    e.tags=lang==='xml'?htmlTagPairs(e.paint):[];
    e.brackets=paintBrackets(e.paint);e.activeBrackets=[];if(typeof paintAnalysis==='function')paintAnalysis(e.paint,e.textarea);
    e.surface.classList.add('syntax-colored');
   }catch{e.paint.textContent='';e.brackets=new Map();e.tags=[];e.activeBrackets=[];e.surface.classList.remove('syntax-colored');}
   updateBracketSelection(e);fitSyntaxWidth(e);e.scroll();
  });
 }
}
const resizeSyntax=typeof ResizeObserver==='function'?new ResizeObserver(scheduleSyntaxColors):null;
for(const t of document.querySelectorAll('#code,#sql-code,#html,#css,#js,textarea[data-code-editor]')){
 const surface=document.createElement('div'),clip=document.createElement('div'),paint=document.createElement('pre');
 surface.className='syntax-surface';clip.className='syntax-clip';paint.className='syntax-paint';
 clip.setAttribute('aria-hidden','true');clip.append(paint);
 t.before(surface);surface.append(clip,t);
 const lang=()=>['spring-code','local-code-editor'].includes(t.id)?(t.dataset.language||'java'):t.id==='scratch'?(typeof mode==='undefined'?'java':mode==='web'?'xml':mode==='linux'?'bash':mode==='spring'?'java':mode):({html:'xml',css:'css',js:'javascript','sql-code':'sql','task-initial-html':'xml','task-initial-css':'css','task-initial-js':'javascript'})[t.id]||
   (t.id==='code'?(typeof mode==='undefined'?'java':mode):(typeof editingTask==='undefined'?'java':editingTask?.type||'java'));
 const scroll=()=>{paint.style.transform='translate('+(-t.scrollLeft)+'px,'+(-t.scrollTop)+'px)';};
 const editor={textarea:t,surface,paint,lang,scroll,brackets:new Map(),tags:[],activeBrackets:[]};colorEditors.push(editor);
 for(const event of ['select','selectionchange','keyup','click','pointerup','focus','blur'])t.addEventListener(event,()=>scheduleBracketSelection(editor));
 resizeSyntax?.observe(t);t.addEventListener('input',scheduleSyntaxColors);t.addEventListener('scroll',scroll);
}
document.addEventListener('selectionchange',()=>{const editor=colorEditors.find(e=>e.textarea===document.activeElement);if(editor)scheduleBracketSelection(editor);});
if(typeof refreshLineNumbers==='function'){const refreshNumbers=refreshLineNumbers;refreshLineNumbers=()=>{refreshNumbers();scheduleSyntaxColors();};}
scheduleSyntaxColors();
