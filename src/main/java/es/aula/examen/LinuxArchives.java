package es.aula.examen;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import org.apache.commons.compress.archivers.tar.*;
import org.apache.commons.compress.archivers.zip.*;
import org.apache.commons.compress.utils.SeekableInMemoryByteChannel;

/** Validates archives in memory. Never extracts student paths on the server. */
final class LinuxArchives {
 static final int MAX_BYTES=10*1024*1024, MAX_ITEMS=1000, MAX_TOTAL=20*1024*1024;
 record Item(String path,byte[] data,int mode,String link,boolean directory){}
 static String path(String value){
  if(value==null||value.isBlank()||value.length()>300||value.startsWith("/")||value.contains("\\")||value.contains(":")||value.chars().anyMatch(c->c<32||c==127))throw new IllegalArgumentException("Ruta ZIP no válida.");
  String name=value.endsWith("/")?value.substring(0,value.length()-1):value;
  for(String part:name.split("/",-1))if(part.isBlank()||part.equals(".")||part.equals(".."))throw new IllegalArgumentException("El ZIP debe contener rutas relativas sin . ni ...");
  return name;
 }
 static List<Item> readZip(byte[] bytes,boolean links)throws IOException{
  if(bytes.length>MAX_TOTAL+8*1024*1024)throw new IllegalArgumentException("ZIP demasiado grande.");
  var items=new ArrayList<Item>();var names=new HashSet<String>();long size=0;
  try(var zip=ZipFile.builder().setSeekableByteChannel(new SeekableInMemoryByteChannel(bytes)).get()){
   var entries=zip.getEntries();while(entries.hasMoreElements()){
    var e=entries.nextElement();String name=path(e.getName());if(!names.add(name)||items.size()>=MAX_ITEMS*30)throw new IllegalArgumentException("Entradas ZIP repetidas o demasiadas.");
    if(!zip.canReadEntryData(e))throw new IllegalArgumentException("ZIP cifrado o formato no compatible.");
    int mode=e.getUnixMode(),kind=mode&0170000;
    if(kind!=0&&kind!=0100000&&kind!=0040000&&!(links&&kind==0120000))throw new IllegalArgumentException("El ZIP inicial solo admite archivos y carpetas, sin enlaces.");
    boolean dir=e.isDirectory();byte[] content;
    try(var in=zip.getInputStream(e)){content=in.readNBytes((int)Math.min(MAX_TOTAL-size+1,MAX_BYTES+1));if(in.read()!=-1)throw new IllegalArgumentException("El ZIP supera el tamaño permitido.");}
    size+=content.length;if(size>MAX_TOTAL)throw new IllegalArgumentException("El ZIP supera 20 MiB descomprimido.");
    String link=kind==0120000?new String(content,StandardCharsets.UTF_8):null;
    items.add(new Item(name,link==null?content:new byte[0],mode==0?(dir?0755:0644):mode&0777,link,dir));
   }
  }
  // A directory cannot also be a file or link: this also prevents extraction through links.
  Map<String,Item> byName=new HashMap<>();for(var e:items)byName.put(e.path(),e);
  for(var e:items){String parent=e.path();while(parent.contains("/")){parent=parent.substring(0,parent.lastIndexOf('/'));if(byName.containsKey(parent)&&!byName.get(parent).directory())throw new IllegalArgumentException("Una ruta atraviesa un archivo o enlace.");}}
  return items;
 }
 static List<Item> initial(byte[] bytes)throws IOException{if(bytes==null)return List.of();if(bytes.length>MAX_BYTES)throw new IllegalArgumentException("ZIP inicial: máximo 10 MiB.");var items=readZip(bytes,false);long size=items.stream().mapToLong(x->x.data().length).sum();if(items.size()>MAX_ITEMS||size>MAX_BYTES||items.stream().anyMatch(i->i.path().length()>240))throw new IllegalArgumentException("ZIP inicial: máximo 1000 entradas y 10 MiB descomprimidos.");return items;}
 static byte[] tar(List<Item> items)throws IOException{
  var out=new ByteArrayOutputStream();try(var tar=new TarArchiveOutputStream(out,StandardCharsets.UTF_8.name())){tar.setLongFileMode(TarArchiveOutputStream.LONGFILE_POSIX);for(var i:items){var e=new TarArchiveEntry(i.path()+(i.directory()?"/":""),i.link()!=null?TarConstants.LF_SYMLINK:i.directory()?TarConstants.LF_DIR:TarConstants.LF_NORMAL);e.setMode(i.mode()&0777);e.setUserId(1001);e.setGroupId(1001);if(i.link()!=null)e.setLinkName(i.link());else if(!i.directory())e.setSize(i.data().length);tar.putArchiveEntry(e);if(!i.directory()&&i.link()==null)tar.write(i.data());tar.closeArchiveEntry();}}return out.toByteArray();
 }
 static List<Item> fromTar(byte[] bytes)throws IOException{
  var items=new ArrayList<Item>();long total=0;Set<String> names=new HashSet<>();
  try(var tar=new TarArchiveInputStream(new ByteArrayInputStream(bytes),StandardCharsets.UTF_8.name())){TarArchiveEntry e;while((e=tar.getNextEntry())!=null){String name=path(e.getName());if(name.length()>240)throw new IllegalArgumentException("Ruta de archivo demasiado larga.");if(items.size()>=MAX_ITEMS||!names.add(name))throw new IllegalArgumentException("Máximo 1000 entradas por laboratorio.");if(!e.isFile()&&!e.isDirectory()&&!e.isSymbolicLink())throw new IllegalArgumentException("Tipo de archivo no admitido en la entrega Linux.");if(e.getSize()>MAX_BYTES||e.getSize()<0||total+e.getSize()>MAX_BYTES)throw new IllegalArgumentException("Máximo 10 MiB por laboratorio.");byte[] data=tar.readNBytes((int)e.getSize());if(data.length!=e.getSize())throw new IOException("Archivo incompleto.");total+=data.length;items.add(new Item(name,data,e.getMode()&0777,e.isSymbolicLink()?e.getLinkName():null,e.isDirectory()));}}
  return items;
 }
 static byte[] zip(Map<String,List<Item>> tasks)throws IOException{return zip(tasks,Map.of());}
 static byte[] zip(Map<String,List<Item>> tasks,Map<String,String> names)throws IOException{
  long total=tasks.values().stream().flatMap(Collection::stream).mapToLong(i->i.data().length+(i.link()==null?0:i.link().getBytes(StandardCharsets.UTF_8).length)).sum();if(total>MAX_TOTAL)throw new IllegalArgumentException("Los laboratorios superan 20 MiB en total. Reduce sus archivos antes de enviar.");
  var out=new ByteArrayOutputStream();try(var zip=new ZipArchiveOutputStream(out)){zip.setEncoding("UTF-8");zip.putArchiveEntry(new ZipArchiveEntry("LEEME.txt"));var text=new StringBuilder("Archivos de /home/alumno/trabajo, por tarea.\nLos permisos y enlaces se conservan como metadatos Unix del ZIP.\nLos enlaces no se siguen: no contienen una copia del destino.\n\n");for(String id:tasks.keySet())text.append(id).append("/ = ").append(names.getOrDefault(id,id)).append("\n");zip.write(text.toString().getBytes(StandardCharsets.UTF_8));zip.closeArchiveEntry();for(var task:tasks.entrySet()){zip.putArchiveEntry(new ZipArchiveEntry(task.getKey()+"/"));zip.closeArchiveEntry();for(var i:task.getValue()){var e=new ZipArchiveEntry(task.getKey()+"/"+i.path()+(i.directory()?"/":""));e.setUnixMode((i.link()!=null?0120000:i.directory()?0040000:0100000)|(i.mode()&0777));zip.putArchiveEntry(e);if(i.link()!=null)zip.write(i.link().getBytes(StandardCharsets.UTF_8));else zip.write(i.data());zip.closeArchiveEntry();}}}if(out.size()>MAX_TOTAL+8*1024*1024)throw new IllegalArgumentException("El ZIP Linux es demasiado grande. Reduce el número o el tamaño de los archivos.");return out.toByteArray();
 }
 static List<Item> task(byte[] bundle,String id)throws IOException{if(bundle==null)return null;var all=readZip(bundle,true);if(all.stream().noneMatch(i->i.path().equals(id)&&i.directory()))return null;return all.stream().filter(i->i.path().startsWith(id+"/")).map(i->new Item(i.path().substring(id.length()+1),i.data(),i.mode(),i.link(),i.directory())).toList();}
}
