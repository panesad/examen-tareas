package es.aula.examen;
import org.springframework.stereotype.Service;
import org.springframework.beans.factory.annotation.Value;
import com.fasterxml.jackson.databind.ObjectMapper;
import javax.imageio.*;
import javax.imageio.stream.MemoryCacheImageInputStream;
import java.nio.file.*;
import java.io.*;
import java.text.Normalizer;
import java.util.*;
public class ImageCatalog {
 public static final int MAX_FILE=2*1024*1024,MAX_TOTAL=10*1024*1024,MAX_COUNT=50;
 public record Image(String name,String path,String mediaType,int width,int height,int size){}
 public record FileData(Image image,byte[] bytes){}
 private final boolean documents;
 private final Path directory;private final ObjectMapper mapper;
 private final Map<String,FileData> files=new TreeMap<>();private byte[] bundle;
 @org.springframework.beans.factory.annotation.Autowired
 public ImageCatalog(@Value("${images.directory:config/images}")String directory,ObjectMapper mapper)throws IOException{this(Path.of(directory),mapper);}
 ImageCatalog(Path directory,ObjectMapper mapper)throws IOException {
  this(directory,mapper,false);
 }
 ImageCatalog(Path directory,ObjectMapper mapper,boolean documents)throws IOException {
  this.documents=documents;
  this.directory=directory.toAbsolutePath();this.mapper=mapper;Files.createDirectories(this.directory);
  try(var entries=Files.list(this.directory)){
   for(Path f:entries.filter(path->Files.isRegularFile(path,LinkOption.NOFOLLOW_LINKS)&&!path.getFileName().toString().startsWith(".")&&!path.getFileName().toString().endsWith(":Zone.Identifier")).sorted().toList()){
    if(Files.size(f)>MAX_FILE)throw new IOException("Una imagen del catálogo supera el límite: "+f.getFileName());
    String name=f.getFileName().toString();if(!name.equals(safeName(name)))throw new IOException("Nombre de imagen no válido: "+name);
    byte[] bytes=Files.readAllBytes(f);files.put(name,new FileData(inspect(name,bytes),bytes));
   }
  }
  limits(0,0);publish();
 }
 private String safeName(String original){
  if(original==null||original.contains("/")||original.contains("\\")||original.contains(".."))throw new IllegalArgumentException("Nombre de imagen no válido.");
  String name=Normalizer.normalize(original,Normalizer.Form.NFKD).replaceAll("\\p{M}","").strip().toLowerCase(Locale.ROOT).replaceAll("\\s+","-");
  String extensions=documents?"png|jpg|jpeg|webp|pdf|md|txt":"png|jpg|jpeg|webp";
  if(!name.matches("[a-z0-9][a-z0-9_-]{0,79}\\.("+extensions+")"))throw new IllegalArgumentException("Nombre o extensión de archivo no permitidos.");
  return name;
 }
 private Image inspect(String name,byte[] bytes)throws IOException {
  if(bytes.length==0||bytes.length>MAX_FILE)throw new IllegalArgumentException("Cada archivo debe ocupar entre 1 byte y 2 MiB.");
  if(documents&&name.endsWith(".pdf")){
   if(bytes.length<5||!new String(bytes,0,5,java.nio.charset.StandardCharsets.US_ASCII).equals("%PDF-"))
    throw new IllegalArgumentException("El archivo no tiene una cabecera PDF válida.");
   return new Image(name,name,"application/pdf",0,0,bytes.length);
  }
  if(documents&&(name.endsWith(".md")||name.endsWith(".txt"))){
   try {
    var content=java.nio.charset.StandardCharsets.UTF_8.newDecoder().decode(java.nio.ByteBuffer.wrap(bytes));
    if(content.toString().indexOf(0)>=0)throw new IllegalArgumentException("El archivo debe ser texto UTF-8.");
   } catch(java.nio.charset.CharacterCodingException e){throw new IllegalArgumentException("El archivo debe ser texto UTF-8.",e);}
   return new Image(name,name,"text/plain;charset=UTF-8",0,0,bytes.length);
  }
  try(var input=new MemoryCacheImageInputStream(new ByteArrayInputStream(bytes))){
   var readers=ImageIO.getImageReaders(input);if(!readers.hasNext())throw new IllegalArgumentException("El archivo no es una imagen válida.");
   ImageReader reader=readers.next();try{
    reader.setInput(input,true,true);String format=reader.getFormatName().toLowerCase(Locale.ROOT);String ext=name.substring(name.lastIndexOf('.')+1);
    if(!(format.equals("png")&&ext.equals("png")||format.equals("jpeg")&&(ext.equals("jpg")||ext.equals("jpeg"))||format.equals("webp")&&ext.equals("webp")))throw new IllegalArgumentException("La extensión no coincide con el contenido real de la imagen.");
    int width=reader.getWidth(0),height=reader.getHeight(0);
    if(width<1||height<1||width>4096||height>4096||(long)width*height>8_000_000)throw new IllegalArgumentException("Máximo 4096 px por lado y 8 millones de píxeles.");
    if(reader.read(0)==null)throw new IllegalArgumentException("No se pudo decodificar la imagen.");
    return new Image(name,"imagenes/"+name,"image/"+format,width,height,bytes.length);
   }catch(javax.imageio.IIOException|IndexOutOfBoundsException e){throw new IllegalArgumentException("El archivo de imagen está dañado.",e);}finally{reader.dispose();}
  }
 }
 private void limits(int count,int size){if(files.size()+count>MAX_COUNT||files.values().stream().mapToLong(f->f.bytes().length).sum()+size>MAX_TOTAL)throw new IllegalArgumentException("Catálogo máximo: 50 archivos y 10 MiB en total.");}
 private void publish()throws IOException{Map<String,String> urls=new TreeMap<>();for(var f:files.values())if(f.image().mediaType().startsWith("image/"))urls.put(f.image().path(),"data:"+f.image().mediaType()+";base64,"+Base64.getEncoder().encodeToString(f.bytes()));bundle=mapper.writeValueAsBytes(Map.of("images",urls));}
 public synchronized List<Image> list(){return files.values().stream().map(FileData::image).toList();}
 public synchronized byte[] bundle(){return bundle;}
 public synchronized FileData get(String name){if(!safeName(name).equals(name))throw new IllegalArgumentException("Nombre no válido.");return files.get(name);}
 public synchronized Image upload(String original,byte[] bytes)throws IOException{
  String name=safeName(original);if(files.containsKey(name))throw new IllegalArgumentException("Ya existe "+name+". Elimina el archivo anterior si quieres sustituirla.");
  limits(1,bytes.length);Image image=inspect(name,bytes);Path temp=Files.createTempFile(directory,".upload-",".tmp");
  try{Files.write(temp,bytes);Files.move(temp,directory.resolve(name),StandardCopyOption.ATOMIC_MOVE);}finally{Files.deleteIfExists(temp);}
  files.put(name,new FileData(image,bytes));publish();return image;
 }
 public synchronized boolean delete(String name)throws IOException{FileData data=get(name);if(data==null)return false;Files.delete(directory.resolve(name));files.remove(name);publish();return true;}
}
