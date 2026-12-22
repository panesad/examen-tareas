package es.aula.examen;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.*;import org.junit.jupiter.api.io.TempDir;
import java.nio.file.*;import java.time.Clock;import java.util.*;import java.io.*;import java.util.zip.*;
import static org.junit.jupiter.api.Assertions.*;
class NetworkLabTest {
 @TempDir Path dir;ObjectMapper mapper=new ObjectMapper();
 @Test void jsonYamlAndUnsafeInputs(){
  String json=NetworkLab.empty("Práctica");NetworkLab.validate(json);assertTrue(NetworkLab.parse(json).contains("Práctica"));
  String yaml="format: netsim-lab\nversion: 1\nseed: 1\nlab:\n  id: lab-test\n  name: Prueba\n  devices: []\n  links: []\n  notes: []\n";
  assertEquals("Prueba",mapperValue(NetworkLab.parse(yaml)));
  for(String bad:List.of("{}","!!java.net.URL [https://example.org]",json.replace("\"seed\":1","\"__proto__\":{}"),"x".repeat(NetworkLab.MAX_CHARS+1)))assertThrows(IllegalArgumentException.class,()->NetworkLab.parse(bad));
  assertThrows(IllegalArgumentException.class,()->NetworkLab.parse("format: netsim-lab\nversion: 1\nlab: &a [*a]"));
 }
 String mapperValue(String text){try{return mapper.readTree(text).path("lab").path("name").asText();}catch(IOException e){throw new RuntimeException(e);}}
 @Test void sessionCopiesSubmissionRestoreUnlockAndZip()throws Exception{
  var a=new Admissions(dir.resolve("admissions.json"),mapper,Clock.systemUTC());
  var tasks=new TaskCatalog(a,mapper,dir.resolve("tasks").toString());
  var t=tasks.create("01 Redes","network");tasks.networkInitial(t.id(),NetworkLab.empty("INICIAL"));
  var second=tasks.create("02 Redes","network");
  var drafts=new TaskDrafts(a,tasks);var store=new SubmissionStore(a,tasks,drafts,mapper,dir.resolve("deliveries").toString());
  a.update(TestGroups.config(30,true,List.of("Ana","Luis"),List.of(),300));
  var ana=a.admit("Ana");var luis=a.admit("Luis");var before=drafts.get(ana.id());
  assertEquals("INICIAL",mapperValue(before.work().get(t.id()).network()));
  assertFalse(drafts.get(ana.id()).work().get(second.id()).network().isEmpty());
  var changed=new LinkedHashMap<>(before.work());var w=changed.get(t.id());changed.put(t.id(),new TaskDrafts.Work(w.files(),0,w.code(),w.stdin(),w.html(),w.css(),w.js(),"",w.answers(),NetworkLab.empty("SOLO ANA")));
  var saved=drafts.put(ana.id(),new TaskDrafts.Draft(before.revision(),t.id(),changed));
  assertEquals("INICIAL",mapperValue(drafts.get(luis.id()).work().get(t.id()).network()));
  assertThrows(IllegalArgumentException.class,()->tasks.networkInitial(t.id(),NetworkLab.empty("PROHIBIDO")));
  var delivered=store.submit(ana.id(),saved.revision());assertTrue(delivered.text().contains("SOLO ANA"));assertTrue(store.hasNetwork(delivered.id()));
  var bytes=store.network(delivered.id());try(var zip=new ZipInputStream(new ByteArrayInputStream(bytes))){assertEquals(t.id()+".netsim.json",zip.getNextEntry().getName());assertEquals("SOLO ANA",mapperValue(new String(zip.readAllBytes(),java.nio.charset.StandardCharsets.UTF_8)));}
  var out=new ByteArrayOutputStream();store.zip("",out);try(var zip=new ZipInputStream(new ByteArrayInputStream(out.toByteArray()))){boolean found=false;for(ZipEntry e;(e=zip.getNextEntry())!=null;)if(e.getName().endsWith("-redes.zip"))found=true;assertTrue(found);}
  a.revoke(ana.id());assertThrows(JavaWorkspaces.Gone.class,()->drafts.get(ana.id()));store.unlock(delivered.id());var again=a.admit("Ana");assertEquals("SOLO ANA",mapperValue(drafts.get(again.id()).work().get(t.id()).network()));
  var restored=store.restore(again.id(),t.id(),drafts.get(again.id()).revision());assertEquals("SOLO ANA",mapperValue(restored.work().get(t.id()).network()));
 }
 @Test void missingEngineIs503AndTaskResourcesPersist()throws Exception{
  var a=new Admissions(dir.resolve("a.json"),mapper,Clock.systemUTC());var tasks=new TaskCatalog(a,mapper,dir.resolve("tasks").toString());var t=tasks.create("Redes","network");
  var api=new NetworkApi(tasks,null,dir.resolve("missing.html").toString());assertEquals(503,api.simulator(t.id()).getStatusCode().value());
  tasks.networkInitial(t.id(),NetworkLab.empty("Inicial"));assertTrue(tasks.hasNetworkInitial(t.id()));var restarted=new TaskCatalog(a,mapper,dir.resolve("tasks").toString());assertEquals("Inicial",mapperValue(restarted.networkInitial(t.id())));
  tasks.networkInitial(t.id(),null);assertFalse(tasks.hasNetworkInitial(t.id()));
  Path engine=dir.resolve("engine.html");Files.writeString(engine,"<html>Redes</html>");var ready=new NetworkApi(tasks,null,engine.toString()).simulator(t.id());assertEquals(200,ready.getStatusCode().value());assertInstanceOf(org.springframework.core.io.Resource.class,ready.getBody());
 }
 @Test void legacyWorkDefaultsNetworkToEmpty()throws Exception{
  var work=TaskDrafts.initial("python");var tree=mapper.valueToTree(work);((com.fasterxml.jackson.databind.node.ObjectNode)tree).remove("network");assertEquals("",mapper.treeToValue(tree,TaskDrafts.Work.class).network());
 }

 @Test void csvKeepsNetworkTypeAndRetainsExistingInitialAsset()throws Exception{
  var a=new Admissions(dir.resolve("a.json"),mapper,Clock.systemUTC());var tasks=new TaskCatalog(a,mapper,dir.resolve("tasks").toString());var t=tasks.create("Redes","network");tasks.networkInitial(t.id(),NetworkLab.empty("MI TOPOLOGIA"));
  var csv=new CsvApi(a,tasks);byte[] bytes=csv.export("tasks",false).getBody();String text=new String(bytes,java.nio.charset.StandardCharsets.UTF_8);assertTrue(text.contains("network"));assertFalse(text.contains("MI TOPOLOGIA"));
  var file=new org.springframework.mock.web.MockMultipartFile("file","tasks.csv","text/csv",bytes);csv.upload("tasks",file,true);assertEquals("MI TOPOLOGIA",mapperValue(tasks.networkInitial(t.id())));
 }
}
