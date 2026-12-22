package es.aula.examen;
import org.springframework.stereotype.Service;
import java.util.*;
/** Borradores solo en RAM, asociados al permiso y eliminados con él. */
public class SessionDrafts {
 public record State(String statement,boolean statementOpen,String mode,List<JavaProject.Source> javaFiles,int activeJava,String javaStdin,String pythonCode,String pythonStdin,String html,String css,String js,String sql){}
 public record Draft(long revision,State state){}
 public static class Conflict extends RuntimeException{}
 private final Admissions admissions;private final Map<String,Draft> drafts=new HashMap<>();
 public SessionDrafts(Admissions admissions){this.admissions=admissions;admissions.onRemoval(id->{synchronized(admissions){drafts.remove(id);}});}
 public Draft get(String id){synchronized(admissions){check(id);return drafts.getOrDefault(id,new Draft(0,null));}}
 public Draft put(String id,Draft next){synchronized(admissions){check(id);validate(next.state());Draft old=drafts.getOrDefault(id,new Draft(0,null));if(next.revision()!=old.revision())throw new Conflict();State s=next.state();State copy=new State(s.statement(),s.statementOpen(),s.mode(),List.copyOf(s.javaFiles()),s.activeJava(),s.javaStdin(),s.pythonCode(),s.pythonStdin(),s.html(),s.css(),s.js(),s.sql());Draft saved=new Draft(old.revision()+1,copy);drafts.put(id,saved);return saved;}}
 private void check(String id){if(id==null||!admissions.isActive(id))throw new JavaWorkspaces.Gone();}
 private static void text(String s,int limit){if(s==null||s.length()>limit)throw new IllegalArgumentException("Borrador demasiado grande o incompleto.");}
 static void validate(State s){
  if(s==null||s.mode()==null||!Set.of("java","python","web","sql").contains(s.mode()))throw new IllegalArgumentException("Lenguaje no válido.");
  text(s.statement(),32768);text(s.javaStdin(),16384);text(s.pythonStdin(),16384);text(s.pythonCode(),65536);text(s.html(),65536);text(s.css(),65536);text(s.js(),65536);text(s.sql(),65536);
  var files=s.javaFiles();if((s.mode().equals("sql")||s.mode().equals("web"))&&files!=null&&!files.isEmpty()&&files.get(0)!=null&&TaskSources.primary(s.mode()).equals(files.get(0).name())){TaskSources.validate(s.mode(),files,s.activeJava());return;}if(files==null||files.isEmpty()||files.size()>10||s.activeJava()<0||s.activeJava()>=files.size()||files.get(0)==null||!("Main.java".equals(files.get(0).name())||!s.mode().equals("java")&&"main.py".equals(files.get(0).name())))throw new IllegalArgumentException("Archivos Java no válidos.");
  if(!s.mode().equals("java")&&"main.py".equals(files.get(0).name())){PythonProject.validate(files,false);return;}
  Set<String> names=new HashSet<>();long total=0;
  for(var f:files){if(f==null||f.name()==null||f.name().length()>80||!f.name().matches("[A-Za-z_][A-Za-z0-9_]*\\.java")||f.name().equalsIgnoreCase("Entorno.java")||!names.add(f.name().toLowerCase(Locale.ROOT)))throw new IllegalArgumentException("Nombre Java no válido.");text(f.code(),65536);total+=f.code().length();}
  // Se admiten borradores vacíos o con errores de sintaxis; no se ejecutan aquí.
  if(total>65536)throw new IllegalArgumentException("El borrador Java supera 65 536 caracteres.");
 }
 @jakarta.annotation.PreDestroy public void clear(){synchronized(admissions){drafts.clear();}}
}
