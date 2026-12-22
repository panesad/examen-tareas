package es.aula.examen;

import java.io.*;import java.util.*;import java.util.zip.*;import java.nio.charset.*;import java.util.regex.*;

/** Fixed source manifest. Paths are validated before touching a host/container filesystem. */
public final class SpringProject {
 public static final int MAX_FILES=100,MAX_FILE=65536,MAX_BYTES=2*1024*1024;
 public record Entry(String path,String data,boolean text,boolean editable){}
 public record Project(List<Entry> files,String mainClass){}
 public static Project empty(){return new Project(List.of(),"");}
 static String path(String path){if(path==null||path.length()>220||!path.matches("src/main/(java|resources)/[A-Za-z0-9_./-]+")||path.contains("//")||Arrays.asList(path.split("/")).stream().anyMatch(x->x.equals(".")||x.equals(".."))||path.endsWith("/")||path.contains(":"))throw new IllegalArgumentException("Ruta Spring no permitida: usa src/main/java o src/main/resources, sin enlaces ni rutas especiales.");return path;}
 static boolean editablePath(String p){return p.startsWith("src/main/java/")&&p.endsWith(".java")||p.startsWith("src/main/resources/templates/")&&p.endsWith(".html")||p.startsWith("src/main/resources/static/")&&(p.endsWith(".css")||p.endsWith(".js")||p.endsWith(".html"));}
 static byte[] bytes(Entry e){try{return Base64.getDecoder().decode(e.data());}catch(Exception ex){throw new IllegalArgumentException("Archivo Spring no válido.");}}
 static String text(Entry e){try{return StandardCharsets.UTF_8.newDecoder().decode(java.nio.ByteBuffer.wrap(bytes(e))).toString();}catch(CharacterCodingException ex){throw new IllegalArgumentException("Los archivos editables deben ser texto UTF-8.");}}
 public static Project checked(Project p){
  if(p==null||p.files()==null||p.files().size()>MAX_FILES)throw new IllegalArgumentException("Máximo 100 archivos Spring.");
  Set<String> names=new HashSet<>();int total=0;String main="";int mains=0;
  for(var e:p.files()){
   if(e==null)throw new IllegalArgumentException("Archivo vacío.");String name=path(e.path());if(!names.add(name.toLowerCase(Locale.ROOT)))throw new IllegalArgumentException("Ruta repetida: "+name);
   byte[] b=bytes(e);total+=b.length;if(b.length>MAX_FILE||total>MAX_BYTES)throw new IllegalArgumentException("Máximo 64 KiB por archivo y 2 MiB por proyecto.");
   if(e.editable()&&(!e.text()||!editablePath(name)))throw new IllegalArgumentException("Solo se pueden editar Java, plantillas HTML y recursos HTML/CSS/JS.");
   if(e.text()){String s=text(e);if(name.endsWith(".java")&&s.contains("@SpringBootApplication")){
    var pkg=Pattern.compile("(?m)^\\s*package\\s+([A-Za-z_$][\\w$]*(?:\\.[A-Za-z_$][\\w$]*)*)\\s*;").matcher(s);
    String cls=name.substring(name.lastIndexOf('/')+1,name.length()-5);if(!pkg.find())throw new IllegalArgumentException("La clase principal necesita un paquete.");main=pkg.group(1)+"."+cls;mains++;
    if(e.editable())throw new IllegalArgumentException("La clase principal @SpringBootApplication debe quedar protegida.");
   }}
  }
  if(!p.files().isEmpty()&&mains!=1)throw new IllegalArgumentException("El proyecto debe tener una sola clase @SpringBootApplication (protegida).");
  Project result=new Project(List.copyOf(p.files()),main);validateWork(result,initial(result));return result;
 }
 public static String ddl(Project project,boolean script){
  String value=script?"validate":"update";
  for(var e:project.files())if(e.path().equals("src/main/resources/application.properties")){Properties properties=new Properties();try{properties.load(new StringReader(text(e)));}catch(IOException x){throw new IllegalArgumentException("Configuración Spring no válida.");}value=properties.getProperty("spring.jpa.hibernate.ddl-auto",value).strip();}
  if(!Set.of("none","validate","update","create","create-drop").contains(value))throw new IllegalArgumentException("ddl-auto debe ser none, validate, update, create o create-drop.");return value;
 }
 public static Project upload(byte[] zip)throws IOException{
  if(zip==null||zip.length>MAX_BYTES)throw new IllegalArgumentException("ZIP Spring: máximo 2 MiB.");List<Entry> files=new ArrayList<>();int total=0,entries=0;
  try(var in=new ZipInputStream(new ByteArrayInputStream(zip),StandardCharsets.UTF_8)){
   ZipEntry z;while((z=in.getNextEntry())!=null){if(++entries>200)throw new IllegalArgumentException("ZIP: demasiadas entradas.");String name=z.getName();if(z.isDirectory()){if(!name.startsWith("src/")||name.contains("..")||name.contains("\\"))throw new IllegalArgumentException("El ZIP debe contener src en su raíz.");continue;}path(name);
    byte[] data=in.readNBytes(MAX_FILE+1);total+=data.length;if(data.length>MAX_FILE||total>MAX_BYTES)throw new IllegalArgumentException("Proyecto demasiado grande.");
    boolean text=name.endsWith(".java")||name.endsWith(".html")||name.endsWith(".css")||name.endsWith(".js")||name.endsWith(".properties")||name.endsWith(".xml")||name.endsWith(".json")||name.endsWith(".txt");
    if(!text&&!name.matches(".*\\.(png|jpg|jpeg|webp|gif|ico|woff2?)$"))throw new IllegalArgumentException("Extensión no permitida: "+name);
    boolean editable=editablePath(name);String content=text?decode(data):"";if(content.contains("@SpringBootApplication"))editable=false;
    files.add(new Entry(name,Base64.getEncoder().encodeToString(data),text,editable));
   }
  }
  if(files.isEmpty())throw new IllegalArgumentException("El ZIP está vacío o no es válido.");return checked(new Project(files,""));
 }
 static String decode(byte[] b){try{return StandardCharsets.UTF_8.newDecoder().decode(java.nio.ByteBuffer.wrap(b)).toString();}catch(CharacterCodingException e){throw new IllegalArgumentException("Texto UTF-8 requerido.");}}
 public static Map<String,String> initial(Project p){var out=new LinkedHashMap<String,String>();for(var e:p.files())if(e.editable())out.put(e.path(),text(e));return Collections.unmodifiableMap(out);}
 public static void validateWork(Project p,Map<String,String> work){var expected=initial(p);if(work==null||!expected.keySet().equals(work.keySet()))throw new IllegalArgumentException("No se pueden crear, borrar ni cambiar rutas de archivos Spring.");int n=0;for(String s:work.values()){if(s==null||s.length()>MAX_FILE||s.getBytes(StandardCharsets.UTF_8).length>MAX_FILE)throw new IllegalArgumentException("Máximo 64 KiB por archivo Spring.");n+=s.length();}if(n>262144)throw new IllegalArgumentException("Máximo 256 Ki caracteres editables por tarea Spring.");}
 public static List<LinuxArchives.Item> materialize(Project p,Map<String,String> work){validateWork(p,work);var out=new ArrayList<LinuxArchives.Item>();for(var e:p.files())out.add(new LinuxArchives.Item(e.path(),e.editable()?work.get(e.path()).getBytes(StandardCharsets.UTF_8):bytes(e),0644,null,false));return out;}
 public static boolean has(TaskDrafts.Draft draft){return draft!=null&&draft.work().values().stream().anyMatch(w->!w.spring().isEmpty());}
 public static byte[] zip(TaskDrafts.Draft draft)throws IOException{var bytes=new ByteArrayOutputStream();try(var zip=new ZipOutputStream(bytes,StandardCharsets.UTF_8)){for(var task:draft.work().entrySet())for(var f:task.getValue().spring().entrySet().stream().sorted(Map.Entry.comparingByKey()).toList()){if(!task.getKey().matches("[a-f0-9]{32}"))throw new IllegalArgumentException("Tarea no válida.");path(f.getKey());zip.putNextEntry(new ZipEntry(task.getKey()+"/"+f.getKey()));zip.write(f.getValue().getBytes(StandardCharsets.UTF_8));zip.closeEntry();}}return bytes.toByteArray();}
}
