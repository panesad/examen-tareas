package es.aula.examen;
import org.junit.jupiter.api.*;import static org.junit.jupiter.api.Assertions.*;import java.util.*;import java.io.*;
class LinuxArchivesTest {
 @Test void outputPreservesContentsPermissionsAndLinkMetadata()throws Exception{
  var items=List.of(new LinuxArchives.Item("carpeta",new byte[0],0750,null,true),new LinuxArchives.Item("carpeta/a.txt","hola\n".getBytes(),0600,null,false),new LinuxArchives.Item("enlace",new byte[0],0777,"/etc/passwd",false));
  var tar=LinuxArchives.tar(items);var got=LinuxArchives.fromTar(tar);assertEquals(3,got.size());assertEquals(0600,got.get(1).mode());assertEquals("/etc/passwd",got.get(2).link());assertArrayEquals("hola\n".getBytes(),got.get(1).data());
  byte[] bundle=LinuxArchives.zip(Map.of("abc",got));var round=LinuxArchives.task(bundle,"abc");assertEquals(3,round.size());assertEquals(0600,round.get(1).mode());assertEquals("/etc/passwd",round.get(2).link());assertNull(LinuxArchives.task(bundle,"other"));
  assertThrows(IllegalArgumentException.class,()->LinuxArchives.initial(bundle));
 }
 @Test void initialRejectsTraversalRepeatedPathsAndFileParents()throws Exception{
  for(String name:List.of("../a","/tmp/a","a/../../b","a\\b","C:/a","a/./b","a//b"))assertThrows(IllegalArgumentException.class,()->LinuxArchives.path(name));
  assertThrows(IllegalArgumentException.class,()->LinuxArchives.readZip(zip(List.of("a","a")),false));
  assertThrows(IllegalArgumentException.class,()->LinuxArchives.readZip(zip(List.of("a","a/b")),false));
 }
 @Test void initialIsBoundedAfterDecompression()throws Exception{
  byte[] big=new byte[LinuxArchives.MAX_BYTES+1];var initial=LinuxArchives.zip(Map.of("task",List.of(new LinuxArchives.Item("large",big,0644,null,false))));
  assertTrue(initial.length<100000);assertThrows(IllegalArgumentException.class,()->LinuxArchives.initial(initial));
 }
 @Test void emptyLabHasMarkerAndCanBeRecovered()throws Exception{var bundle=LinuxArchives.zip(Map.of("empty",List.of()));assertNotNull(LinuxArchives.task(bundle,"empty"));assertEquals(0,LinuxArchives.task(bundle,"empty").size());}
 @Test void longWorkPathsSurviveTaskPrefixInBundle()throws Exception{String name="directorio/"+"a".repeat(225);byte[] zip=LinuxArchives.zip(Map.of("a".repeat(32),List.of(new LinuxArchives.Item(name,new byte[0],0644,null,false))));assertEquals(name,LinuxArchives.task(zip,"a".repeat(32)).get(0).path());}
 private static byte[] zip(List<String> names)throws IOException{var out=new ByteArrayOutputStream();try(var zip=new org.apache.commons.compress.archivers.zip.ZipArchiveOutputStream(out)){for(String name:names){zip.putArchiveEntry(new org.apache.commons.compress.archivers.zip.ZipArchiveEntry(name));zip.write(1);zip.closeArchiveEntry();}}return out.toByteArray();}
}
