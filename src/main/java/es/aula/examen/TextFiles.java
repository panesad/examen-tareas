package es.aula.examen;
import java.nio.*;
import java.nio.charset.*;
import java.util.*;
import java.io.*;
import org.apache.commons.compress.archivers.tar.*;
public final class TextFiles {
 public static final int TOTAL=1024*1024,VIEW=128*1024,COUNT=50;
 public record Item(String path,int size){}
 public record Content(String path,String text,boolean truncated){}
 private TextFiles(){}
 public static String path(String name){
  if(name==null||name.startsWith("/")||name.contains("\\"))throw new IllegalArgumentException("Ruta no permitida.");
  String[] parts=name.split("/",-1);if(parts.length>6)throw new IllegalArgumentException("Ruta demasiado profunda.");
  for(String part:parts)if(!part.matches("[A-Za-z0-9_][A-Za-z0-9_.-]{0,79}")||part.equals(".."))throw new IllegalArgumentException("Ruta no permitida.");return name;
 }
 public static String utf8(byte[] data){try{return StandardCharsets.UTF_8.newDecoder().onMalformedInput(CodingErrorAction.REPORT).onUnmappableCharacter(CodingErrorAction.REPORT).decode(ByteBuffer.wrap(data)).toString();}catch(CharacterCodingException e){throw new IllegalArgumentException("El archivo no es texto UTF-8.");}}
 public static List<Item> list(Map<String,byte[]> files){return files.entrySet().stream().sorted(Map.Entry.comparingByKey()).map(e->new Item(e.getKey(),e.getValue().length)).toList();}
 public static Content content(String name,Map<String,byte[]> files){path(name);byte[] data=files.get(name);if(data==null)throw new IllegalArgumentException("El archivo no existe.");String text=utf8(data);boolean truncated=text.length()>VIEW;return new Content(name,truncated?text.substring(0,VIEW):text,truncated);}
 public static Map<String,byte[]> unpack(byte[] bytes)throws IOException{
  Map<String,byte[]> files=new TreeMap<>();long total=0;
  try(var tar=new TarArchiveInputStream(new ByteArrayInputStream(bytes))){TarArchiveEntry entry;
   while((entry=tar.getNextEntry())!=null){if(entry.getLinkFlag()==TarConstants.LF_DIR)continue;if((entry.getLinkFlag()!=TarConstants.LF_NORMAL&&entry.getLinkFlag()!=TarConstants.LF_OLDNORM)||entry.isSparse()||entry.isSymbolicLink()||entry.isLink())throw new IOException("No se admiten enlaces ni archivos especiales en /salida.");
    String name=entry.getName();while(name.startsWith("./"))name=name.substring(2);
    try{path(name);}catch(IllegalArgumentException e){throw new IOException("Nombre de archivo de salida no permitido.");}
    if(entry.getSize()<0||entry.getSize()>TOTAL||files.size()>=COUNT||total+entry.getSize()>TOTAL||files.containsKey(name))throw new IOException("La salida supera los límites de archivos.");
    byte[] data=tar.readNBytes((int)entry.getSize());if(data.length!=entry.getSize())throw new IOException("Archivo incompleto.");total+=data.length;files.put(name,data);
   }
  }
  return Collections.unmodifiableMap(files);
 }
}
