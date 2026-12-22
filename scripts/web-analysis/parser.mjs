import {parse as parseJs} from 'acorn';
import parseCss from 'postcss/lib/parse';
import {Parser} from 'parse5';
const htmlErrors={
 'duplicate-attribute':'Atributo repetido.', 'eof-in-tag':'Etiqueta sin terminar.', 'eof-in-comment':'Comentario HTML sin cerrar.',
 'eof-in-script-html-comment-like-text':'Bloque script sin cerrar.', 'missing-attribute-value':'Falta el valor del atributo.',
 'unexpected-character-in-attribute-name':'Carácter no válido en el nombre de un atributo.',
 'unexpected-character-in-unquoted-attribute-value':'Carácter no válido en un atributo sin comillas.',
 'unexpected-equals-sign-before-attribute-name':'Signo = sin nombre de atributo.', 'missing-end-tag-name':'Falta el nombre en la etiqueta de cierre.',
 'invalid-first-character-of-tag-name':'Nombre de etiqueta no válido.', 'unexpected-question-mark-instead-of-tag-name':'Apertura de etiqueta no válida.',
 'unexpected-null-character':'Carácter nulo no válido.', 'non-void-html-element-start-tag-with-trailing-solidus':'Esta etiqueta HTML no se puede cerrar con />.',
 'end-tag-with-attributes':'Una etiqueta de cierre no puede tener atributos.', 'end-tag-with-trailing-solidus':'Etiqueta de cierre no válida.',
 'closing-of-element-with-open-child-elements':'Hay elementos internos sin cerrar.', 'end-tag-without-matching-open-element':'Etiqueta de cierre sin apertura correspondiente.'
};
const optional=new Set('html head body p li dt dd rt rp optgroup option colgroup thead tbody tfoot tr td th'.split(' '));
const voids=new Set('area base br col embed hr img input link meta param source track wbr'.split(' '));
function diagnostic(file,source,from,to,message){from=Math.max(0,Math.min(source.length,Number.isFinite(from)?from:0));to=Math.min(source.length,Math.max(from+1,Number.isFinite(to)?to:from+1));if(from===source.length&&from>0){from--;to=source.length;}const before=source.slice(0,from),line=before.split('\n').length,column=from-(before.lastIndexOf('\n')+1)+1;return {file,from,to,line,column,message};}
function offset(source,line,column){const lines=source.split('\n');return lines.slice(0,Math.max(0,line-1)).reduce((n,l)=>n+l.length+1,0)+Math.max(0,column-1);}
export function analyzeWeb(editors){const diagnostics=[];for(const file of ['html','css','js']){
 if(!Object.hasOwn(editors,file))continue;const source=editors[file];if(typeof source!=='string'||source.length>65536)throw Error('Cada editor admite un máximo de 65536 caracteres.');
 const add=(from,to,message)=>{if(diagnostics.length<100)diagnostics.push(diagnostic(file,source,from,to,message));};
 if(file==='js'){try{parseJs(source,{ecmaVersion:'latest',sourceType:'script',locations:true});}catch(e){if(!(e instanceof SyntaxError))throw e;const raw=e.message.replace(/ \(\d+:\d+\)$/,'');const translated=raw.startsWith('Unexpected token')?'Elemento inesperado o expresión incompleta.':raw.startsWith('Unterminated string')?'Cadena de texto sin cerrar.':raw.startsWith('Unterminated template')?'Plantilla de texto sin cerrar.':raw.startsWith('Unterminated comment')?'Comentario sin cerrar.':raw.startsWith('Unterminated regular expression')?'Expresión regular sin cerrar.':raw.startsWith('Identifier ')&&raw.includes('already been declared')?'Identificador declarado más de una vez: '+raw:raw;add(e.pos,e.pos+1,translated);}}
 if(file==='css'){try{const sheet=parseCss(source,{from:undefined});sheet.walkDecls(d=>{if(!d.prop.startsWith('--')&&!d.value.trim()){const from=d.source?.start?.offset??0;add(from,from+d.prop.length,'Falta el valor de la declaración '+d.prop+'.');}});}catch(e){if(e.name!=='CssSyntaxError')throw e;const reasons={'Unclosed block':'Bloque sin cerrar.','Unknown word':'Declaración no válida.','Missed semicolon':'Falta un punto y coma entre declaraciones.','Unclosed bracket':'Paréntesis o corchete sin cerrar.','Unclosed string':'Cadena de texto sin cerrar.','Unclosed comment':'Comentario sin cerrar.','Unexpected }':'Llave de cierre sin apertura.','Double colon':'Dos puntos repetidos en una declaración.'};const from=offset(source,e.line||1,e.column||1);add(from,from+1,reasons[e.reason]||(e.reason.startsWith('Unknown word')?'Declaración no válida: '+e.reason.slice(13):e.reason));}}
 if(file==='html'){
  const options={sourceCodeLocationInfo:true,onParseError:e=>{if(htmlErrors[e.code])add(e.startOffset,e.endOffset,htmlErrors[e.code]);}};
  const full=/<\s*(?:!doctype|html|head|body)(?:\s|>)/i.test(source),parser=full?new Parser(options):Parser.getFragmentParser(null,options),closing=new Map(),matched=new Set();const original=parser.onEndTag.bind(parser);parser.onEndTag=token=>{if(token.location)closing.set(token.location.startOffset,{name:token.tagName,loc:token.location});original(token);};parser.tokenizer.write(source,true);const tree=full?parser.document:parser.getFragment(),pending=[tree],seen=new Set();
  while(pending.length){const node=pending.pop(),loc=node.sourceCodeLocation;if(loc?.endTag)matched.add(loc.endTag.startOffset);if(node.namespaceURI==='http://www.w3.org/1999/xhtml'&&loc?.startTag&&!loc.endTag&&!optional.has(node.tagName)&&!voids.has(node.tagName)&&!seen.has(loc.startTag.startOffset)){seen.add(loc.startTag.startOffset);add(loc.startTag.startOffset,loc.startTag.endOffset,'Falta cerrar la etiqueta <'+node.tagName+'>.');}if(node.content)pending.push(node.content);if(node.childNodes)pending.push(...node.childNodes);}
  for(const [start,tag]of closing)if(!matched.has(start)&&!optional.has(tag.name))add(start,tag.loc.endOffset,'Etiqueta de cierre </'+tag.name+'> sin apertura correspondiente.');
 }
 }return {diagnostics:diagnostics.sort((a,b)=>['html','css','js'].indexOf(a.file)-['html','css','js'].indexOf(b.file)||a.from-b.from)};}
