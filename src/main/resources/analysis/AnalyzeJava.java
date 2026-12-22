import javax.tools.*;
import java.nio.file.*;import java.util.*;
class AnalyzeJava {
 static String quote(String s){var b=new StringBuilder("\"");for(char c:s.toCharArray()){switch(c){case '"'->b.append("\\\"");case '\\'->b.append("\\\\");case '\n'->b.append("\\n");case '\r'->b.append("\\r");case '\t'->b.append("\\t");default->{if(c<32)b.append(String.format("\\u%04x",(int)c));else b.append(c);}}}return b.append('"').toString();}
 public static void main(String[] args)throws Exception{
  var compiler=ToolProvider.getSystemJavaCompiler();var diagnostics=new DiagnosticCollector<JavaFileObject>();
  try(var manager=compiler.getStandardFileManager(diagnostics,Locale.ENGLISH,java.nio.charset.StandardCharsets.UTF_8);var files=Files.list(Path.of("/submission/examen"))){
   var units=manager.getJavaFileObjectsFromPaths(files.filter(p->p.toString().endsWith(".java")).sorted().toList());
   compiler.getTask(null,manager,diagnostics,List.of("-classpath","/opt/mysql-connector-j.jar","-proc:none","-encoding","UTF-8","-d","/work","-Xmaxerrs","50"),null,units).call();
   var rows=new ArrayList<String>();for(var d:diagnostics.getDiagnostics())if(d.getKind()==Diagnostic.Kind.ERROR){String file=d.getSource()==null?"Main.java":Path.of(d.getSource().toUri()).getFileName().toString();rows.add("{\"file\":"+quote(file)+",\"line\":"+d.getLineNumber()+",\"column\":"+d.getColumnNumber()+",\"from\":"+d.getStartPosition()+",\"to\":"+d.getEndPosition()+",\"message\":"+quote(d.getMessage(Locale.ENGLISH))+"}");}
   System.out.print("{\"diagnostics\":["+String.join(",",rows)+"]}");
  }
 }
}
