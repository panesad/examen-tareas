package es.aula.examen;
import org.springframework.stereotype.Service;
import org.springframework.beans.factory.annotation.Value;
import java.nio.file.*;
import java.text.Normalizer;
import java.io.*;
import java.util.*;
public class InputFiles {
 private final Path directory;private Map<String,byte[]> files=Map.of();
 @org.springframework.beans.factory.annotation.Autowired
 public InputFiles(@Value("${java.input-directory:config/java-input}")String directory)throws IOException{this(Path.of(directory));}
 InputFiles(Path directory)throws IOException{this.directory=directory.toAbsolutePath();Files.createDirectories(this.directory);Map<String,byte[]> load=new TreeMap<>();try(var paths=Files.list(this.directory)){for(Path f:paths.filter(p->Files.isRegularFile(p,LinkOption.NOFOLLOW_LINKS)&&!p.getFileName().toString().startsWith(".")&&!p.getFileName().toString().endsWith(":Zone.Identifier")).toList()){String name=safeName(f.getFileName().toString());if(!name.equals(f.getFileName().toString())||Files.size(f)>256*1024)throw new IOException("Archivo inicial no válido: "+name);byte[] data=Files.readAllBytes(f);checkText(data);load.put(name,data);}}checkLimits(load);files=Collections.unmodifiableMap(load);}
 static String safeName(String original){if(original==null||original.contains("/")||original.contains("\\")||original.contains(".."))throw new IllegalArgumentException("Nombre no permitido.");String name=Normalizer.normalize(original,Normalizer.Form.NFKD).replaceAll("\\p{M}","").strip().toLowerCase(Locale.ROOT).replaceAll("\\s+","-");if(!name.matches("[a-z0-9][a-z0-9_-]{0,79}\\.(txt|csv|json|xml|log|properties)"))throw new IllegalArgumentException("Usa TXT, CSV, JSON, XML, LOG o PROPERTIES, sin rutas.");return name;}
 private static void checkText(byte[] data){if(data.length>256*1024)throw new IllegalArgumentException("Máximo 256 KiB por archivo inicial.");String text=TextFiles.utf8(data);if(text.chars().anyMatch(c->Character.isISOControl(c)&&c!='\n'&&c!='\r'&&c!='\t'))throw new IllegalArgumentException("El archivo contiene datos binarios o caracteres de control.");}
 private static void checkLimits(Map<String,byte[]> data){if(data.size()>30||data.values().stream().mapToLong(b->b.length).sum()>TextFiles.TOTAL)throw new IllegalArgumentException("Máximo 30 archivos iniciales y 1 MiB en total.");}
 public synchronized Map<String,byte[]> snapshot(){return files;}
 public synchronized List<TextFiles.Item> list(){return TextFiles.list(files);}
 public synchronized TextFiles.Content content(String name){return TextFiles.content(name,files);}
 public synchronized String upload(String original,byte[] data)throws IOException{String name=safeName(original);checkText(data);if(files.containsKey(name))throw new IllegalArgumentException("Ya existe ese archivo. Elimina el anterior para sustituirlo.");Map<String,byte[]> next=new TreeMap<>(files);next.put(name,data);checkLimits(next);Path temp=Files.createTempFile(directory,".upload-",".tmp");try{Files.write(temp,data);Files.move(temp,directory.resolve(name),StandardCopyOption.ATOMIC_MOVE);}finally{Files.deleteIfExists(temp);}files=Collections.unmodifiableMap(next);return name;}
 public synchronized boolean delete(String name)throws IOException{if(!safeName(name).equals(name))throw new IllegalArgumentException("Nombre no permitido.");if(!files.containsKey(name))return false;Files.delete(directory.resolve(name));Map<String,byte[]> next=new TreeMap<>(files);next.remove(name);files=Collections.unmodifiableMap(next);return true;}
}
