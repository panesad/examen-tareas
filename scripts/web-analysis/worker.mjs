import {analyzeWeb} from './parser.mjs';
self.onmessage=event=>{try{self.postMessage(analyzeWeb(event.data.editors));}catch{self.postMessage({error:'No se pudo completar el análisis. Revisa el tamaño del código e inténtalo de nuevo.'});}};
