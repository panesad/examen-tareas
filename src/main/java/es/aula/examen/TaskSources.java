package es.aula.examen;
import java.util.*;
final class TaskSources {
 static final String DISABLE="No puedes desactivar «Múltiples archivos» mientras haya archivos iniciales adicionales. Elimínalos de la configuración o conserva la opción activada.";
 static boolean supported(String type){return Set.of("java","python","sql","web").contains(type);}
 static String primary(String type){return switch(type){case "java"->"Main.java";case "python"->"main.py";case "sql"->"main.sql";case "web"->"index.html";default->"Main.java";};}
 static String extension(String type){return type.equals("sql")?".sql":".html";}
 static List<JavaProject.Source> flat(String type,List<JavaProject.Source> files,String code){if(files==null||files.isEmpty()||files.stream().allMatch(f->f!=null&&f.name()!=null&&(f.name().endsWith(".java")||f.name().endsWith(".py"))))return List.of(new JavaProject.Source(primary(type),code==null?"":code));return files;}
 static void validate(String type,List<JavaProject.Source> files,int active){if(files==null||files.isEmpty()||files.size()>10||active<0||active>=files.size()||files.get(0)==null||!primary(type).equals(files.get(0).name()))throw new IllegalArgumentException("Proyecto de archivos no válido.");var names=new HashSet<String>();int total=0;for(var f:files){if(f==null||f.name()==null||f.name().length()>80||!f.name().matches(type.equals("sql")?"[A-Za-z_][A-Za-z0-9_-]*\\.sql":"[A-Za-z_][A-Za-z0-9_-]*\\.html")||!names.add(f.name().toLowerCase(Locale.ROOT))||f.code()==null)throw new IllegalArgumentException("Nombre de archivo no válido o repetido.");total+=f.code().length();}if(total>65536)throw new IllegalArgumentException("Máximo 65536 caracteres entre los archivos de la tarea.");}
}
