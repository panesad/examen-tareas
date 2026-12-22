package es.aula.examen;
import java.util.*;
import java.util.regex.Pattern;
public final class JavaProject {
 private JavaProject() {}
 public record Source(String name, String code) {}
 private static final Pattern NAME=Pattern.compile("[A-Za-z_][A-Za-z0-9_]*\\.java");
 private static final Pattern PACKAGE=Pattern.compile("(?s)^(?:\\s|//[^\\n]*(?:\\n|$)|/\\*.*?\\*/)*package\\s+examen\\s*;");
 public static void validate(List<Source> files) {
  if(files==null || files.isEmpty() || files.size()>10)throw new IllegalArgumentException("Java requiere entre 1 y 10 archivos.");
  Set<String> names=new HashSet<>();long total=0;
  for(Source f:files){
   if(f==null || f.name()==null || !NAME.matcher(f.name()).matches())throw new IllegalArgumentException("Nombre Java no válido. Usa nombres como Persona.java, sin rutas.");
   if(f.name().equalsIgnoreCase("Entorno.java"))throw new IllegalArgumentException("Entorno.java está reservado para las rutas del ejercicio.");
   if(!names.add(f.name().toLowerCase(Locale.ROOT)))throw new IllegalArgumentException("Hay nombres de archivo duplicados.");
   if(f.code()==null || f.code().isBlank())throw new IllegalArgumentException("El archivo "+f.name()+" está vacío.");
   if(!PACKAGE.matcher(f.code()).find())throw new IllegalArgumentException(f.name()+" debe comenzar con package examen; (se permiten comentarios previos).");
   total+=f.code().length();
  }
  if(files.stream().noneMatch(f->f.name().equals("Main.java")))throw new IllegalArgumentException("Main.java es obligatorio.");
  if(total>65536)throw new IllegalArgumentException("El proyecto supera los 65 536 caracteres de código.");
 }
}
