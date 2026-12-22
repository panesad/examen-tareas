package es.aula.examen;

import java.util.*;

public final class StudentSqlPolicy {
 private static final Set<String> BLOCKED=Set.of("GRANT","REVOKE","USE","CALL","DO","LOAD","OUTFILE","DUMPFILE","INFILE","LOCK","UNLOCK","HANDLER","PREPARE","EXECUTE","DEALLOCATE","COMMIT","ROLLBACK","START","BEGIN","FLUSH","KILL","SHUTDOWN","INSTALL","UNINSTALL","TRIGGER","PROCEDURE","FUNCTION","EVENT","VIEW","DATABASE","SCHEMA","TABLESPACE","DIRECTORY","ENGINE","PARTITION","TEMPORARY","DELIMITER","DEFINER","INVOKER");
 private static final Set<String> WRITES=Set.of("INSERT","UPDATE","DELETE");
 private StudentSqlPolicy(){}

 public static List<String> script(String sql){return script(sql,false);}

 public static List<String> script(String sql,boolean routines){
  if(sql==null||sql.isBlank()||sql.length()>65536)throw invalid("Escribe un script de hasta 65 536 caracteres.");
  List<String> parts=SqlPolicy.split(sql,routines), output=new ArrayList<>();
  for(int i=0;i<parts.size();i++){
   String part=parts.get(i);
   List<SqlPolicy.Token> t=SqlPolicy.tokens(part);
   if(routines&&at(t,0,"CREATE")&&at(t,1,"PROCEDURE")&&!(at(t,t.size()-1,"END")&&(at(t,t.size()-2,"BEGIN")||t.stream().anyMatch(x->x.kind()=='p'&&x.text().equals(";"))))){
    StringBuilder joined=new StringBuilder(part);
    while(i+1<parts.size()){
     String next=parts.get(++i);
     joined.append(';').append(next);
     List<SqlPolicy.Token> ending=SqlPolicy.tokens(next);
     if(ending.size()==1&&at(ending,0,"END"))break;
    }
    part=joined.toString();t=SqlPolicy.tokens(part);
   }
   output.add(statement(part,t,routines));
   if(output.size()>100)throw invalid("Máximo 100 sentencias por ejecución.");
  }
  if(output.isEmpty())throw invalid("Escribe al menos una sentencia.");
  return output;
 }

 static boolean at(List<SqlPolicy.Token> tokens,int index,String word){
  return index>=0&&index<tokens.size()&&tokens.get(index).word(word);
 }
 static boolean punctuation(List<SqlPolicy.Token> t,int i,String value){
  return i<t.size()&&t.get(i).kind()=='p'&&t.get(i).text().equals(value);
 }
 static int wordIndex(List<SqlPolicy.Token> t,int from,String word){
  for(int i=from;i<t.size();i++)if(at(t,i,word))return i;
  return -1;
 }
 static IllegalArgumentException invalid(String message){return new IllegalArgumentException(message);}
 static void safe(List<SqlPolicy.Token> tokens,Set<String> exceptions){
  SqlPolicy.dangerous(tokens);
  for(var token:tokens)if(token.kind()=='w'&&BLOCKED.contains(token.upper())&&!exceptions.contains(token.upper()))
   throw invalid("Instrucción no permitida: "+token.text());
 }
 static void localName(List<SqlPolicy.Token> t,int index){
  if(index>=t.size()||!t.get(index).identifier()||punctuation(t,index+1,"."))throw invalid("Usa un nombre sin prefijo de base de datos.");
  SqlPolicy.table(t.get(index).text());
 }
 private static String statement(String sql,List<SqlPolicy.Token> t,boolean routines){
  if(t.isEmpty())throw invalid("Escribe una sentencia.");
  boolean create=at(t,0,"CREATE"),drop=at(t,0,"DROP"),show=at(t,0,"SHOW");
  if((create||drop)&&at(t,1,"PROCEDURE")||at(t,0,"CALL")){
   if(!routines)throw invalid("Los procedimientos no están habilitados en esta tarea.");
   return StudentProcedures.validate(sql,t);
  }
  if(create&&(at(t,1,"VIEW")||at(t,1,"SQL"))){
   int view=at(t,1,"VIEW")?1:4;
   if(view==4&&!(at(t,2,"SECURITY")&&at(t,3,"INVOKER")&&at(t,4,"VIEW")))
    throw invalid("Usa CREATE VIEW o CREATE SQL SECURITY INVOKER VIEW.");
   localName(t,view+1);
   int as=wordIndex(t,view+2,"AS");
   if(as<0)throw invalid("Indica la consulta de la vista después de AS.");
   safe(t.subList(0,as+1),Set.of("VIEW","INVOKER"));
   readQuery(sql,t,as+1);
   if(view==4)return sql;
   int offset=t.get(1).offset();
   return sql.substring(0,offset)+"SQL SECURITY INVOKER "+sql.substring(offset);
  }
  if(drop&&at(t,1,"VIEW")||show&&at(t,1,"CREATE")&&at(t,2,"VIEW")){
   safe(t,Set.of("VIEW"));
   int name=drop?optionalIfExists(t,2):3;
   localName(t,name);
   if(t.size()!=name+1)throw invalid("Indica una sola vista de tu base.");
   return sql;
  }
  safe(t,Set.of());
  switch(t.get(0).upper()){
   case "SELECT","WITH","SHOW","DESCRIBE","DESC" -> SqlPolicy.query(sql);
   case "CREATE" -> {
    if(t.size()<3||!(at(t,1,"TABLE")||at(t,1,"INDEX")||at(t,1,"UNIQUE")))throw invalid("CREATE solo admite tablas, vistas e índices.");
    int select=wordIndex(t,2,"SELECT");
    if(select>=0){
     if(!at(t,1,"TABLE"))throw invalid("SELECT solo se admite al crear una tabla o una vista.");
     int name=at(t,2,"IF")&&at(t,3,"NOT")&&at(t,4,"EXISTS")?5:2;
     localName(t,name);
     int query=wordIndex(t,name+1,"WITH");
     readQuery(sql,t,query>=0&&query<select?query:select);
    }
   }
   case "ALTER","DROP" -> {
    if(t.size()<3||!(at(t,1,"TABLE")||at(t,1,"INDEX")))throw invalid("Solo se pueden modificar o eliminar tablas e índices.");
   }
   case "TRUNCATE" -> {if(!at(t,1,"TABLE"))throw invalid("Usa TRUNCATE TABLE.");}
   case "INSERT" -> {
    if(t.size()<4||!at(t,1,"INTO"))throw invalid("Usa INSERT INTO … VALUES o INSERT INTO … SELECT.");
    int select=wordIndex(t,3,"SELECT");
    if(select>=0){
     localName(t,2);
     int with=wordIndex(t,3,"WITH");
     readQuery(sql,t,with>=0&&with<select?with:select);
    }else if(wordIndex(t,3,"VALUES")<0)throw invalid("Usa INSERT INTO … VALUES o INSERT INTO … SELECT.");
   }
   case "UPDATE","DELETE" -> { }
   default -> throw invalid("Sentencia no permitida en el editor SQL.");
  }
  return sql;
 }
 static int optionalIfExists(List<SqlPolicy.Token> t,int i){return at(t,i,"IF")&&at(t,i+1,"EXISTS")?i+2:i;}
 private static void readQuery(String sql,List<SqlPolicy.Token> t,int start){
  if(!at(t,start,"SELECT")&&!at(t,start,"WITH"))throw invalid("Indica una consulta SELECT.");
  safe(t.subList(start,t.size()),Set.of());
  SqlPolicy.query(sql.substring(t.get(start).offset()));
 }
 static void validateRoutineStatement(String sql,List<SqlPolicy.Token> t){
  if(t.isEmpty()||!(at(t,0,"SELECT")||at(t,0,"WITH")||WRITES.contains(t.get(0).upper())))
   throw invalid("El procedimiento admite SELECT, INSERT, UPDATE, DELETE, DECLARE, SET e IF.");
  statement(sql,t,false);
 }
}
