package es.aula.examen;
import java.util.*;
public final class SqlPolicy {
 public record Token(String text,char kind,int offset){String upper(){return text.toUpperCase(Locale.ROOT);}boolean word(String value){return kind=='w'&&upper().equals(value);}boolean identifier(){return kind=='w'||kind=='i';}}
 public record Query(String sql,String table){}
 public record Script(List<String> statements,int tables){}
 private static final Set<String> UNSAFE=Set.of("INSERT","UPDATE","DELETE","REPLACE","CREATE","ALTER","DROP","TRUNCATE","RENAME","GRANT","REVOKE","SET","USE","CALL","DO","LOAD","HANDLER","INTO","OUTFILE","DUMPFILE","LOCK","UNLOCK","PROCEDURE","PREPARE","EXECUTE","DEALLOCATE","COMMIT","ROLLBACK","START","BEGIN","FLUSH","KILL","SHUTDOWN","INSTALL","UNINSTALL");
 private static final Set<String> FUNCTIONS=Set.of("SLEEP","BENCHMARK","GET_LOCK","RELEASE_LOCK","RELEASE_ALL_LOCKS","IS_FREE_LOCK","IS_USED_LOCK","LOAD_FILE","MASTER_POS_WAIT","SOURCE_POS_WAIT","WAIT_FOR_EXECUTED_GTID_SET","WAIT_UNTIL_SQL_THREAD_AFTER_GTIDS");
 private SqlPolicy(){}
 public static String table(String name){if(name==null||!name.matches("[A-Za-z_][A-Za-z0-9_]{0,63}"))throw new IllegalArgumentException("Nombre de tabla no permitido.");return name;}
 public static String quote(String name){return "`"+table(name)+"`";}
 // MySQL quoting with backslash escapes; sessions use a fixed non-ANSI SQL mode.
 static List<Token> tokens(String sql){List<Token> out=new ArrayList<>();for(int i=0;i<sql.length();){char c=sql.charAt(i);
  if(Character.isWhitespace(c)||(i==0&&c=='\uFEFF')){i++;continue;}
  if(c=='#'||(c=='-'&&i+2<sql.length()&&sql.charAt(i+1)=='-'&&Character.isWhitespace(sql.charAt(i+2)))){while(i<sql.length()&&sql.charAt(i)!='\n')i++;continue;}
  if(c=='/'&&i+1<sql.length()&&sql.charAt(i+1)=='*'){if(i+2<sql.length()&&(sql.charAt(i+2)=='!'||sql.charAt(i+2)=='+'))throw new IllegalArgumentException("No se admiten comentarios ejecutables ni pistas del optimizador.");int end=sql.indexOf("*/",i+2);if(end<0)throw new IllegalArgumentException("Comentario sin cerrar.");i=end+2;continue;}
  if(c=='\''||c=='"'||c=='`'){int start=i;char quote=c;StringBuilder value=new StringBuilder();boolean closed=false;i++;while(i<sql.length()){char next=sql.charAt(i++);if(next=='\\'&&quote!='`'){if(i>=sql.length())throw new IllegalArgumentException("Literal sin cerrar.");value.append(sql.charAt(i++));}else if(next==quote){if(i<sql.length()&&sql.charAt(i)==quote){value.append(quote);i++;}else{closed=true;break;}}else value.append(next);}if(!closed)throw new IllegalArgumentException("Literal o identificador sin cerrar.");out.add(new Token(value.toString(),quote=='`'?'i':'s',start));continue;}
  if(Character.isLetter(c)||c=='_'){int start=i++;while(i<sql.length()&&(Character.isLetterOrDigit(sql.charAt(i))||sql.charAt(i)=='_'||sql.charAt(i)=='$'))i++;out.add(new Token(sql.substring(start,i),'w',start));continue;}
  if(Character.isDigit(c)){int start=i++;while(i<sql.length()&&(Character.isDigit(sql.charAt(i))||sql.charAt(i)=='.'||Character.isLetter(sql.charAt(i))))i++;out.add(new Token(sql.substring(start,i),'n',start));continue;}
  if(c=='\0'||Character.isISOControl(c))throw new IllegalArgumentException("Carácter no permitido.");out.add(new Token(String.valueOf(c),'p',i));i++;
 }return out;}
 static void dangerous(List<Token> tokens){for(int i=0;i<tokens.size();i++){Token t=tokens.get(i);if(t.kind=='p'&&(t.text.equals("@")||t.text.equals(":")))throw new IllegalArgumentException("No se admiten variables ni asignaciones.");if(t.identifier()&&Set.of("MYSQL","SYS","INFORMATION_SCHEMA","PERFORMANCE_SCHEMA").contains(t.upper()))throw new IllegalArgumentException("Solo se puede consultar la base del ejercicio.");if(t.identifier()&&FUNCTIONS.contains(t.upper())&&i+1<tokens.size()&&tokens.get(i+1).text.equals("("))throw new IllegalArgumentException("Función no permitida en el examen.");}}
 public static Query query(String sql){if(sql==null||sql.isBlank()||sql.length()>65536)throw new IllegalArgumentException("Escribe una consulta de hasta 65 536 caracteres.");List<Token> all=tokens(sql);if(!all.isEmpty()&&all.get(all.size()-1).text.equals(";")&&all.get(all.size()-1).kind=='p')all=new ArrayList<>(all.subList(0,all.size()-1));if(all.isEmpty())throw new IllegalArgumentException("Escribe una consulta.");for(Token t:all)if(t.kind=='p'&&t.text.equals(";"))throw new IllegalArgumentException("Ejecuta una sola consulta cada vez.");dangerous(all);
  if(all.get(0).word("SELECT")||all.get(0).word("WITH")){for(Token t:all)if(t.kind=='w'&&UNSAFE.contains(t.upper()))throw new IllegalArgumentException("Solo se admiten consultas de lectura.");for(int i=0;i+1<all.size();i++)if(all.get(i).word("FOR")&&all.get(i+1).word("SHARE"))throw new IllegalArgumentException("No se admiten bloqueos de filas.");return new Query(sql,null);}
  String command;int at;
  if(all.size()==2&&(all.get(0).word("DESCRIBE")||all.get(0).word("DESC"))){command="DESCRIBE ";at=1;}
  else if(all.size()==2&&all.get(0).word("SHOW")&&all.get(1).word("TABLES"))return new Query("SHOW TABLES",null);
  else if(all.size()==4&&all.get(0).word("SHOW")&&(all.get(1).word("COLUMNS")||all.get(1).word("FIELDS"))&&(all.get(2).word("FROM")||all.get(2).word("IN"))){command="SHOW COLUMNS FROM ";at=3;}
  else if(all.size()==4&&all.get(0).word("SHOW")&&Set.of("INDEX","INDEXES","KEYS").contains(all.get(1).upper())&&(all.get(2).word("FROM")||all.get(2).word("IN"))){command="SHOW INDEX FROM ";at=3;}
  else if(all.size()==4&&all.get(0).word("SHOW")&&all.get(1).word("CREATE")&&all.get(2).word("TABLE")){command="SHOW CREATE TABLE ";at=3;}
  else throw new IllegalArgumentException("Usa SELECT, WITH…SELECT, DESCRIBE, SHOW TABLES, SHOW COLUMNS, SHOW INDEX o SHOW CREATE TABLE.");
  if(!all.get(at).identifier())throw new IllegalArgumentException("Indica un nombre de tabla.");String name=table(all.get(at).text);return new Query(command+quote(name),name);
 }
 public static Script script(String sql){if(sql==null||sql.isBlank()||sql.length()>1024*1024)throw new IllegalArgumentException("Script vacío o demasiado grande (máximo 1 MiB).");
  // Split on real semicolons, preserving quoted strings and comments through token boundaries.
  List<String> statements=split(sql);Set<String> tables=new HashSet<>();if(statements.isEmpty()||statements.size()>500)throw new IllegalArgumentException("El script debe contener entre 1 y 500 sentencias.");
  for(String part:statements){var t=tokens(part);dangerous(t);for(Token token:t){if(token.kind=='p'&&token.text.equals("."))throw new IllegalArgumentException("Usa nombres sin prefijo de base de datos.");if(token.kind=='w'&&Set.of("SELECT","USE","DATABASE","SCHEMA","OUTFILE","DUMPFILE","LOAD","CALL","TRIGGER","PROCEDURE","FUNCTION","EVENT","VIEW","DELIMITER","RENAME","TABLESPACE","DIRECTORY").contains(token.upper()))throw new IllegalArgumentException("El script solo admite CREATE TABLE, INSERT INTO…VALUES y ALTER TABLE.");}
   int nameAt;
   if(t.size()>3&&t.get(0).word("CREATE")&&t.get(1).word("TABLE")){nameAt=2;if(t.size()>6&&t.get(2).word("IF")&&t.get(3).word("NOT")&&t.get(4).word("EXISTS"))nameAt=5;tables.add(table(t.get(nameAt).text));}
   else if(t.size()>3&&t.get(0).word("INSERT")&&t.get(1).word("INTO")&&t.stream().anyMatch(x->x.word("VALUES")))nameAt=2;
   else if(t.size()>3&&t.get(0).word("ALTER")&&t.get(1).word("TABLE"))nameAt=2;
   else throw new IllegalArgumentException("El script solo admite CREATE TABLE, INSERT INTO…VALUES y ALTER TABLE.");
   if(!t.get(nameAt).identifier())throw new IllegalArgumentException("Nombre de tabla no válido.");table(t.get(nameAt).text);
  }if(tables.isEmpty()||tables.size()>100)throw new IllegalArgumentException("El script debe crear entre 1 y 100 tablas.");return new Script(List.copyOf(statements),tables.size());
 }
 static List<String> split(String sql){return split(sql,false);}
 static List<String> split(String sql,boolean directives){List<String> result=new ArrayList<>();int start=0;char quote=0;boolean line=false,block=false;String delimiter=";";for(int i=0;i<sql.length();i++){char c=sql.charAt(i);
  if(line){if(c=='\n')line=false;continue;}if(block){if(c=='*'&&i+1<sql.length()&&sql.charAt(i+1)=='/'){block=false;i++;}continue;}
  if(quote!=0){if(c=='\\'&&quote!='`'){i++;continue;}if(c==quote){if(i+1<sql.length()&&sql.charAt(i+1)==quote)i++;else quote=0;}continue;}
  if(directives&&(i==0||sql.charAt(i-1)=='\n')){
   int end=sql.indexOf('\n',i);if(end<0)end=sql.length();
   String command=sql.substring(i,end).strip();
   if(command.matches("(?i)DELIMITER(?:\\s.*)?")){
    if(!tokens(sql.substring(start,i)).isEmpty())throw new IllegalArgumentException("Termina la sentencia antes de DELIMITER.");
    delimiter=command.substring(9).strip();
    if(!Set.of(";","$$","//",";;","@@","|","##").contains(delimiter))throw new IllegalArgumentException("Delimitador no admitido.");
    start=Math.min(sql.length(),end+1);i=end;continue;
   }
  }
  if(sql.startsWith(delimiter,i)){String part=sql.substring(start,i);if(!tokens(part).isEmpty())result.add(part);i+=delimiter.length()-1;start=i+1;continue;}
  if(c=='\''||c=='"'||c=='`'){quote=c;continue;}if(c=='#'||(c=='-'&&i+2<sql.length()&&sql.charAt(i+1)=='-'&&Character.isWhitespace(sql.charAt(i+2)))){line=true;continue;}if(c=='/'&&i+1<sql.length()&&sql.charAt(i+1)=='*'){block=true;i++;continue;}

 }String last=sql.substring(start);if(!tokens(last).isEmpty())result.add(last);return result;}
}
