package es.aula.examen;

import java.util.*;
import static es.aula.examen.StudentSqlPolicy.*;

final class StudentProcedures {
 private static final Set<String> TYPES=Set.of("BOOL","BOOLEAN","TINYINT","SMALLINT","MEDIUMINT","INT","INTEGER","BIGINT","DECIMAL","DEC","NUMERIC","FLOAT","DOUBLE","REAL","CHAR","VARCHAR","DATE","TIME","DATETIME","TIMESTAMP","TEXT");
 private static final Set<String> EXPRESSION_BLOCKED=Set.of("SET","SELECT","WITH","INSERT","UPDATE","DELETE","CREATE","ALTER","DROP","REPLACE","TRUNCATE","SHOW","DESCRIBE","INTO");
 private static final String LOOP_COUNTER="__aula_loop_steps";
 private static final int MAX_ITERATIONS=1000;
 private final String source;
 private final List<SqlPolicy.Token> tokens;
 private final Set<String> locals=new HashSet<>();
 private final Set<String> cursors=new HashSet<>();
 private final List<Integer> loopStarts=new ArrayList<>();
 private int position,statements;
 private boolean handler;

 private StudentProcedures(String source,List<SqlPolicy.Token> tokens,int position){
  this.source=source;this.tokens=tokens;this.position=position;
 }

 static String validate(String sql,List<SqlPolicy.Token> t){
  safe(t,Set.of("PROCEDURE","CALL","BEGIN","INVOKER","DO","HANDLER"));
  if(t.stream().anyMatch(token->token.identifier()&&token.text().equalsIgnoreCase(LOOP_COUNTER)))
   throw invalid("Nombre reservado en el procedimiento.");
  if(at(t,0,"DROP")){
   int name=optionalIfExists(t,2);
   localName(t,name);
   if(t.size()!=name+1)throw invalid("Indica un solo procedimiento.");
   return sql;
  }
  if(at(t,0,"CALL")){
   localName(t,1);
   var parser=new StudentProcedures(sql,t,2);
   parser.expect("(");
   if(!parser.is(")"))do{parser.argument();}while(parser.take(","));
   parser.expect(")");
   parser.end();
   return sql;
  }
  localName(t,2);
  var parser=new StudentProcedures(sql,t,3);
  parser.expect("(");
  if(!parser.is(")"))do{parser.take("IN");parser.declareName();parser.type();}while(parser.take(","));
  parser.expect(")");
  boolean explicit=parser.take("SQL");
  if(explicit){parser.expect("SECURITY");parser.expect("INVOKER");}
  int begin=parser.position;
  parser.expect("BEGIN");
  parser.body(0,true);
  parser.expect("END");
  parser.end();
  return parser.withLoopLimit(begin,explicit);
 }

 private String withLoopLimit(int begin,boolean explicit){
  StringBuilder sql=new StringBuilder(source);
  String guard=" SET "+LOOP_COUNTER+" = "+LOOP_COUNTER+" + 1; IF "+LOOP_COUNTER+" > "+MAX_ITERATIONS
   +" THEN SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'Limite de 1000 iteraciones por llamada'; END IF; ";
  for(int index=loopStarts.size()-1;index>=0;index--)sql.insert(loopStarts.get(index),guard);
  int offset=tokens.get(begin).offset();
  if(!loopStarts.isEmpty())sql.insert(offset+5," DECLARE "+LOOP_COUNTER+" INT DEFAULT 0; ");
  if(!explicit)sql.insert(offset,"SQL SECURITY INVOKER ");
  return sql.toString();
 }

 private boolean is(String value){return at(tokens,position,value)||punctuation(tokens,position,value);}
 private boolean take(String value){if(!is(value))return false;position++;return true;}
 private void expect(String value){if(!take(value))throw invalid("Se esperaba "+value+" en el procedimiento.");}
 private void end(){if(position!=tokens.size())throw invalid("Contenido adicional en la sentencia de procedimiento.");}
 private void declareName(){
  localName(tokens,position);
  if(!locals.add(tokens.get(position++).upper())||locals.size()>32)
   throw invalid("Parámetro o variable local repetida, o se ha superado el máximo de 32.");
 }
 private void type(){
  if(position>=tokens.size()||tokens.get(position).kind()!='w'||!TYPES.contains(tokens.get(position++).upper()))
   throw invalid("Tipo de parámetro o variable no admitido.");
  if(take("(")){
   number();if(take(","))number();expect(")");
  }
  take("UNSIGNED");
 }
 private void number(){
  if(position>=tokens.size()||tokens.get(position).kind()!='n'||!tokens.get(position++).text().matches("[0-9]+"))
   throw invalid("Indica una longitud o precisión numérica.");
 }
 private void argument(){
  boolean signed=take("-")||take("+");
  if(position>=tokens.size())throw invalid("Indica un argumento literal.");
  var token=tokens.get(position++);
  if(token.kind()=='n'&&token.text().matches("[0-9]+(?:\\.[0-9]*)?(?:[eE][0-9]+)?"))return;
  if(!signed&&(token.kind()=='s'||token.word("NULL")||token.word("TRUE")||token.word("FALSE")))return;
  throw invalid("CALL admite argumentos literales: números, cadenas, booleanos o NULL.");
 }
 private void declaration(){
  if(take("CONTINUE")){
   if(handler)throw invalid("Solo se admite un manejador NOT FOUND.");
   expect("HANDLER");expect("FOR");expect("NOT");expect("FOUND");expect("SET");
   localVariable();expect("=");argument();expect(";");
   handler=true;
   return;
  }
  if(at(tokens,position+1,"CURSOR")){
   if(handler)throw invalid("Declara los cursores antes del manejador.");
   localName(tokens,position);
   if(!cursors.add(tokens.get(position++).upper())||cursors.size()>4)throw invalid("Nombre de cursor repetido o máximo de cuatro cursores superado.");
   expect("CURSOR");expect("FOR");
   int start=position;
   while(position<tokens.size()&&!is(";"))position++;
   if(position==tokens.size()||start==position)throw invalid("Indica el SELECT del cursor.");
   String query=source.substring(tokens.get(start).offset(),tokens.get(position).offset());
   if(!at(tokens,start,"SELECT")&&!at(tokens,start,"WITH"))throw invalid("El cursor requiere una consulta SELECT.");
   validateRoutineStatement(query,SqlPolicy.tokens(query));
   expect(";");
   return;
  }
  if(!cursors.isEmpty()||handler)throw invalid("Declara las variables antes de los cursores y del manejador.");
  do{declareName();}while(take(","));
  type();if(take("DEFAULT"))expressionUntil(";");
  expect(";");
 }

 private void localVariable(){
  if(position>=tokens.size()||!tokens.get(position).identifier()||!locals.contains(tokens.get(position++).upper()))
   throw invalid("Indica un parámetro o variable local declarada.");
 }

 private void cursor(){
  if(position>=tokens.size()||!tokens.get(position).identifier()||!cursors.contains(tokens.get(position++).upper()))
   throw invalid("Indica un cursor declarado en el procedimiento.");
 }

 private void body(int depth,boolean declarations){
  if(depth>8)throw invalid("Máximo ocho niveles de anidación de IF o WHILE.");
  while(position<tokens.size()&&!is("END")&&!is("ELSE")&&!is("ELSEIF")){
   if(++statements>50)throw invalid("Máximo 50 instrucciones por procedimiento.");
   if(declarations&&take("DECLARE")){
    declaration();
    continue;
   }
   declarations=false;
   if(take("IF")){
    expressionUntil("THEN");expect("THEN");body(depth+1,false);
    while(take("ELSEIF")){expressionUntil("THEN");expect("THEN");body(depth+1,false);}
    if(take("ELSE"))body(depth+1,false);
    expect("END");expect("IF");expect(";");
   }else if(take("WHILE")){
    expressionUntil("DO");
    loopStarts.add(tokens.get(position).offset()+2);
    expect("DO");body(depth+1,false);
    expect("END");expect("WHILE");expect(";");
   }else if(take("OPEN")||take("CLOSE")){
    cursor();expect(";");
   }else if(take("FETCH")){
    if(take("NEXT"))expect("FROM");
    else take("FROM");
    cursor();expect("INTO");
    do{localVariable();}while(take(","));
    expect(";");
   }else if(take("SET")){
    localVariable();
    expect("=");expressionUntil(";");expect(";");
   }else{
    int start=position;
    while(position<tokens.size()&&!is(";"))position++;
    if(position==tokens.size())throw invalid("Termina cada instrucción del procedimiento con punto y coma.");
    String sql=source.substring(tokens.get(start).offset(),tokens.get(position).offset());
    validateRoutineStatement(sql,SqlPolicy.tokens(sql));
    position++;
   }
  }
 }
 private void expressionUntil(String delimiter){
  int start=position, depth=0;
  while(position<tokens.size()&&!(depth==0&&is(delimiter))){
   var token=tokens.get(position);
   if(is(";")||(is(",")&&depth==0)||token.kind()=='w'&&EXPRESSION_BLOCKED.contains(token.upper()))
    throw invalid("La expresión del procedimiento no está permitida.");
   if(is("("))depth++;
   if(is(")")&&--depth<0)throw invalid("Paréntesis sin abrir.");
   position++;
  }
  if(position==start||depth!=0||position==tokens.size())throw invalid("Expresión incompleta en el procedimiento.");
 }
}
