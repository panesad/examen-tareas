// Rutas virtuales del catálogo: sin solicitudes desde la vista previa aislada.
const PreviewImages=(()=>{
 function resolve(path,map){const key=String(path).trim().replace(/^\.\//,'').replace(/^\/imagenes\//,'imagenes/');return Object.prototype.hasOwnProperty.call(map,key)?map[key]:String(path);}
 function css(text,map){return String(text).replace(/url\(\s*(?:"([^"]*)"|'([^']*)'|([^)]*?))\s*\)/gi,(original,a,b,c)=>{const value=(a??b??c).trim(),next=resolve(value,map);return next===value?original:`url("${next}")`;});}
 function srcset(text,map){return text.split(',').map(item=>item.replace(/^(\s*)(\S+)/,(_,space,url)=>space+resolve(url,map))).join(',');}
 function html(text,map){if(!Object.keys(map).length)return text;const template=document.createElement('template');template.innerHTML=text;for(const el of template.content.querySelectorAll('img,input[type="image"],source,video')){for(const attr of ['src','poster'])if(el.hasAttribute(attr))el.setAttribute(attr,resolve(el.getAttribute(attr),map));if(el.hasAttribute('srcset'))el.setAttribute('srcset',srcset(el.getAttribute('srcset'),map));}for(const el of template.content.querySelectorAll('[style]'))el.setAttribute('style',css(el.getAttribute('style'),map));for(const el of template.content.querySelectorAll('style'))el.textContent=css(el.textContent,map);return template.innerHTML;}
 function install(){
  const map=window.__examImages||{};
  function resolve(path){const key=String(path).trim().replace(/^\.\//,'').replace(/^\/imagenes\//,'imagenes/');return Object.prototype.hasOwnProperty.call(map,key)?map[key]:String(path);}
  function css(text){return String(text).replace(/url\(\s*(?:"([^"]*)"|'([^']*)'|([^)]*?))\s*\)/gi,(original,a,b,c)=>{const value=(a??b??c).trim(),next=resolve(value);return next===value?original:`url("${next}")`;});}
  window.imagen=path=>resolve(String(path).startsWith('imagenes/')?path:'imagenes/'+path);
  const descriptor=Object.getOwnPropertyDescriptor(HTMLImageElement.prototype,'src');
  Object.defineProperty(HTMLImageElement.prototype,'src',{...descriptor,set(value){descriptor.set.call(this,resolve(value));}});
  const original=Element.prototype.setAttribute;Element.prototype.setAttribute=function(name,value){if(String(name).toLowerCase()==='src'&&this instanceof HTMLImageElement)value=resolve(value);if(String(name).toLowerCase()==='style')value=css(value);return original.call(this,name,value);};
  const setProperty=CSSStyleDeclaration.prototype.setProperty;CSSStyleDeclaration.prototype.setProperty=function(name,value,priority){return setProperty.call(this,name,css(value),priority);};
  for(const property of ['background','backgroundImage','cssText']){const d=Object.getOwnPropertyDescriptor(CSSStyleDeclaration.prototype,property);if(d?.set&&d.configurable)Object.defineProperty(CSSStyleDeclaration.prototype,property,{...d,set(value){d.set.call(this,css(value));}});}
  function adjust(el){if(el.nodeType!==1)return;if(el instanceof HTMLImageElement){const src=el.getAttribute('src');if(src&&resolve(src)!==src)el.setAttribute('src',resolve(src));}const style=el.getAttribute('style');if(style&&css(style)!==style)original.call(el,'style',css(style));if(el.tagName==='STYLE'&&css(el.textContent)!==el.textContent)el.textContent=css(el.textContent);}
  function adjustTree(el){adjust(el);if(el.querySelectorAll)for(const child of el.querySelectorAll('img,[style],style'))adjust(child);}
  new MutationObserver(records=>{for(const record of records){if(record.type==='attributes')adjust(record.target);else{adjust(record.target);for(const n of record.addedNodes)adjustTree(n);}}}).observe(document.documentElement,{childList:true,subtree:true,attributes:true,attributeFilter:['src','style']});
 }
 return {resolve,css,html,install};
})();
