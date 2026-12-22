package es.aula.examen;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import java.nio.file.*;
import java.util.*;
import javax.tools.ToolProvider;
import static org.junit.jupiter.api.Assertions.*;
class JavaProjectTest {
 @TempDir Path dir;
 private JavaProject.Source file(String name){return new JavaProject.Source(name,"package examen; public class "+name.replace(".java","")+" {}");}
 @Test void acceptsTenButRejectsEleven(){var files=new ArrayList<JavaProject.Source>();files.add(file("Main.java"));for(int i=1;i<=9;i++)files.add(file("Clase"+i+".java"));assertDoesNotThrow(()->JavaProject.validate(files));files.add(file("Extra.java"));assertThrows(IllegalArgumentException.class,()->JavaProject.validate(files));}
 @Test void rejectsTraversalDuplicatesAndMissingMain(){assertThrows(IllegalArgumentException.class,()->JavaProject.validate(List.of(file("../Main.java"))));assertThrows(IllegalArgumentException.class,()->JavaProject.validate(List.of(file("Main.java"),file("main.java"))));assertThrows(IllegalArgumentException.class,()->JavaProject.validate(List.of(file("Persona.java"))));}
 @Test void requiresPackageAndTotalSizeLimit(){assertThrows(IllegalArgumentException.class,()->JavaProject.validate(List.of(new JavaProject.Source("Main.java","public class Main {}"))));assertThrows(IllegalArgumentException.class,()->JavaProject.validate(List.of(new JavaProject.Source("Main.java","package otro; public class Main {}"))));assertThrows(IllegalArgumentException.class,()->JavaProject.validate(List.of(new JavaProject.Source("Main.java","package examen;"+" ".repeat(65536)))));assertDoesNotThrow(()->JavaProject.validate(List.of(new JavaProject.Source("Main.java","/* comentario */\n// comentario\npackage examen; public class Main {}"))));}
 @Test void compilesInterdependentClassesInFixedPackage() throws Exception {
  var files=List.of(new JavaProject.Source("Main.java","package examen; public class Main {public static void main(String[] a){System.out.println(new Alumno().nombre());}}"),new JavaProject.Source("Persona.java","package examen; public class Persona {public String nombre(){return \"Ana\";}}"),new JavaProject.Source("Alumno.java","package examen; public class Alumno extends Persona {}"));
  JavaProject.validate(files);Path src=Files.createDirectory(dir.resolve("examen"));var args=new ArrayList<String>(List.of("-encoding","UTF-8","-d",dir.toString()));for(var f:files){Path path=src.resolve(f.name());Files.writeString(path,f.code());args.add(path.toString());}assertEquals(0,ToolProvider.getSystemJavaCompiler().run(null,null,null,args.toArray(String[]::new)));assertTrue(Files.exists(src.resolve("Alumno.class")));
 }
}
