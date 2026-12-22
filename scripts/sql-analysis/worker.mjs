import {CharStreams,CommonTokenStream,BaseErrorListener} from 'antlr4ng';
import {MySqlLexer} from 'dt-sql-parser/dist/lib/mysql/MySqlLexer';
import {MySqlParser} from 'dt-sql-parser/dist/lib/mysql/MySqlParser';
export function analyzeSQL(source){
 if(typeof source!=='string'||source.length>65536)throw Error('Escribe un script de hasta 65536 caracteres.');
 const offsets=[0];let count=0;for(const ch of source){count+=ch.length;offsets.push(count);}const diagnostics=[],notices=[];
 class Listener extends BaseErrorListener{syntaxError(recognizer,token,line,column,message){if(diagnostics.length>=50)return;let from=token&&token.start>=0?offsets[Math.min(token.start,offsets.length-1)]:source.split('\n').slice(0,line-1).reduce((n,s)=>n+s.length+1,0)+Array.from(source.split('\n')[line-1]||'').slice(0,column).join('').length;let to=token&&token.stop>=token.start?offsets[Math.min(token.stop+1,offsets.length-1)]:from+1;from=Math.max(0,Math.min(source.length,from));if(from===source.length&&from)from--;to=Math.min(source.length,Math.max(from+1,to));const before=source.slice(0,from);const text=token?.type===-1?'':(token?.text||source.slice(from,to)).slice(0,45);const detail=token?.type===-1?'Sentencia incompleta al final del script.':message.startsWith('token recognition error')?'Carácter o literal no válido.':'Sintaxis no válida cerca de «'+text+'».';if(!diagnostics.some(d=>d.from===from&&d.message===detail))diagnostics.push({file:'sql-code',from,to,line:before.split('\n').length,column:from-before.lastIndexOf('\n'),message:detail});}}
 const listener=new Listener(),lexer=new MySqlLexer(CharStreams.fromString(source));lexer.removeErrorListeners();lexer.addErrorListener(listener);const tokens=new CommonTokenStream(lexer);tokens.fill();
 const words=tokens.getTokens().filter(t=>t.channel===0&&/^[A-Za-z_]+$/.test(t.text||'')).map(t=>t.text.toUpperCase());
 if(words.includes('DELIMITER')||words.some((w,i)=>w==='CREATE'&&['PROCEDURE','FUNCTION','TRIGGER','EVENT'].includes(words[i+1]))){return{diagnostics:[],notices:['No se analizan rutinas ni scripts con DELIMITER. Su sintaxis no se ha comprobado.']};}
 if(tokens.getTokens().some(t=>t.channel!==0&&(t.text||'').startsWith('/*!')))notices.push('El contenido de comentarios ejecutables MySQL no se ha comprobado.');
 const parser=new MySqlParser(tokens);parser.removeErrorListeners();parser.addErrorListener(listener);parser.buildParseTrees=false;parser.program();return{diagnostics,notices};
}
self.onmessage=event=>{try{self.postMessage(analyzeSQL(event.data.code));}catch{self.postMessage({error:'No se pudo completar el análisis SQL local. Su sintaxis no se ha comprobado.'});}};
