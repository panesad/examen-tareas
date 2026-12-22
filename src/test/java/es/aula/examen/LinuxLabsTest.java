package es.aula.examen;
import org.junit.jupiter.api.*;import org.junit.jupiter.api.io.TempDir;import static org.junit.jupiter.api.Assertions.*;import com.fasterxml.jackson.databind.ObjectMapper;import java.nio.file.*;import java.io.*;import java.util.*;import java.util.concurrent.*;
class LinuxLabsTest {
 @TempDir Path dir;AdmissionsTest.Time clock=new AdmissionsTest.Time();Admissions admissions;TaskCatalog catalog;TaskDrafts drafts;SubmissionStore store;LinuxLabs labs;FakeEngine engine;TaskCatalog.Task one,two;String ana,bob;
 @BeforeEach void prepare()throws Exception{
  var mapper=new ObjectMapper();admissions=new Admissions(dir.resolve("admissions.json"),mapper,clock);admissions.update(new Admissions.Config(30,false,List.of(new Admissions.Group("g","G",List.of("ana","bob"))),300,0));catalog=new TaskCatalog(admissions,mapper,dir.resolve("tasks").toString());one=catalog.create("01 Ficheros","linux");two=catalog.create("02 Procesos","linux");drafts=new TaskDrafts(admissions,catalog);store=new SubmissionStore(admissions,catalog,drafts,mapper,dir.resolve("deliveries").toString());engine=new FakeEngine();labs=new LinuxLabs(admissions,catalog,engine,dir.resolve("tasks").toString(),dir.resolve("deliveries").toString(),"localhost/examen-linux:1",60,128);
  var f=SubmissionStore.class.getDeclaredField("linux");f.setAccessible(true);f.set(store,labs);var c=admissions.configuration();admissions.update(new Admissions.Config(30,true,c.groups(),300,0));ana=admissions.admit("ana").id();bob=admissions.admit("bob").id();
 }
 @AfterEach void close(){labs.close();}
 @Test void labsArePrivateAndReopeningReusesContainerAndInputIsIdempotent()throws Exception{
  var first=labs.start(ana,one.id());assertTrue(first.running());labs.start(ana,one.id());assertEquals(1,engine.runs.size());labs.start(bob,one.id());labs.start(ana,two.id());assertEquals(3,engine.runs.size());assertEquals(3,engine.runs.stream().map(a->a.get(a.indexOf("--name")+1)).distinct().count());
  var args=engine.runs.get(0);for(String flag:List.of("--network=none","--read-only","--cap-drop=ALL","--security-opt=no-new-privileges","--memory=128m","--pids-limit=48"))assertTrue(args.contains(flag));assertFalse(args.contains("--privileged"));assertFalse(args.contains("--volume"));assertTrue(args.contains("1001:1001"));
  assertEquals(1,labs.input(ana,one.id(),first.terminal(),1,"eAo=",null,null));assertEquals(1,labs.input(ana,one.id(),first.terminal(),1,"eAo=",null,null));assertThrows(LinuxLabs.Failure.class,()->labs.input(ana,one.id(),first.terminal(),3,"eAo=",null,null));assertThrows(LinuxLabs.Failure.class,()->labs.input(bob,one.id(),first.terminal(),1,"eAo=",null,null));
  admissions.revoke(ana);assertThrows(JavaWorkspaces.Gone.class,()->labs.screen(ana,one.id(),first.terminal(),0));assertTrue(labs.screen(bob,one.id(),"",0).running());
 }
 @Test void submitCollectsZipAndUnlockSeedsNewSessionFromLastDelivery()throws Exception{
  labs.start(ana,one.id());var d=store.submit(ana,0);assertTrue(store.hasLinux(d.id()));var items=LinuxArchives.task(store.linux(d.id()),one.id());assertArrayEquals("resultado".getBytes(),items.get(0).data());assertEquals(0600,items.get(0).mode());assertNotNull(LinuxArchives.task(store.linux(d.id()),two.id()));assertTrue(d.text().contains(one.id()));
  var zip=new ByteArrayOutputStream();store.zip("",zip);try(var z=new java.util.zip.ZipInputStream(new ByteArrayInputStream(zip.toByteArray()))){boolean nested=false;java.util.zip.ZipEntry e;while((e=z.getNextEntry())!=null)nested|=e.getName().endsWith("-linux.zip");assertTrue(nested);}
  admissions.revoke(ana);store.unlock(d.id());ana=admissions.admit("ana").id();engine.imports.clear();labs.start(ana,one.id());assertArrayEquals("resultado".getBytes(),engine.imports.get(0).get(0).data());
  labs.reset(ana,one.id(),false);assertTrue(engine.imports.get(1).isEmpty());labs.reset(ana,one.id(),true);assertArrayEquals("resultado".getBytes(),engine.imports.get(2).get(0).data());store.delete(d.id());assertFalse(store.hasLinux(d.id()));
 }
 @Test void expirySubmitsBeforeDestroyAndFailureDoesNotKeepExpiredSessionOpen()throws Exception{
  labs.start(ana,one.id());store.submit(ana,0);engine.failExport=true;clock.now=clock.now.plusSeconds(301);admissions.cleanup();assertFalse(admissions.isActive(ana));var d=store.get(LinuxLabs.deliveryId("ana"));assertTrue(d.locked());assertTrue(d.text().contains("no se pudieron recoger"));assertArrayEquals("resultado".getBytes(),LinuxArchives.task(store.linux(d.id()),one.id()).get(0).data());
 }
 @Test void practiceNeverLoadsAnOldExamArchive()throws Exception{labs.start(ana,one.id());var d=store.submit(ana,0);admissions.revoke(ana);store.unlock(d.id());var field=LinuxLabs.class.getDeclaredField("practice");field.setAccessible(true);field.set(labs,(java.util.function.BooleanSupplier)()->true);ana=admissions.admit("ana").id();engine.imports.clear();labs.start(ana,one.id());assertTrue(engine.imports.get(0).isEmpty());assertThrows(IllegalArgumentException.class,()->labs.reset(ana,one.id(),true));}
 @Test void corruptPreviousZipDoesNotPreventExpiryClosingTheSession()throws Exception{labs.start(ana,one.id());var d=store.submit(ana,0);Files.write(dir.resolve("deliveries").resolve(d.id()+".linux.zip"),new byte[]{1,2,3});engine.failExport=true;clock.now=clock.now.plusSeconds(301);admissions.cleanup();assertFalse(admissions.isActive(ana));assertTrue(store.get(d.id()).locked());assertTrue(store.get(d.id()).text().contains("tampoco pudo recuperarse"));}
 static class FakeEngine extends LinuxEngine {
  final List<List<String>> runs=new CopyOnWriteArrayList<>();final List<List<LinuxArchives.Item>> imports=new CopyOnWriteArrayList<>();boolean failExport;
  FakeEngine(){super("not-used");}
  @Override Result exec(List<String> args,byte[] input,int seconds,int max)throws IOException{
   if(args.get(0).equals("info"))return new Result(0,"true\n".getBytes(),"");
   if(args.get(0).equals("run")){if(args.stream().anyMatch(value->value.matches(".*(?:uid|gid)=[0-9]+.*")))throw new IOException("unknown mount option uid/gid");assertEquals("/",args.get(args.indexOf("--workdir")+1));assertTrue(args.contains("/home:rw,nosuid,nodev,size=32m,mode=1777"));runs.add(List.copyOf(args));}
   if(args.contains("tar"))imports.add(LinuxArchives.fromTar(input));
   if(args.contains("/opt/archive.py"))return failExport?new Result(2,new byte[0],"Límite de archivos"):new Result(0,LinuxArchives.tar(List.of(new LinuxArchives.Item("respuesta.txt","resultado".getBytes(),0600,null,false))),"");
   return new Result(0,new byte[0],"");
  }
  @Override Process start(List<String> args){return new MemoryProcess();}
 }
 static class MemoryProcess extends Process {
  final PipedInputStream input=new PipedInputStream();final PipedOutputStream keep;boolean alive=true;
  MemoryProcess(){try{keep=new PipedOutputStream(input);}catch(IOException e){throw new UncheckedIOException(e);}}
  public OutputStream getOutputStream(){return new ByteArrayOutputStream();}public InputStream getInputStream(){return input;}public InputStream getErrorStream(){return new ByteArrayInputStream(new byte[0]);}public int waitFor(){return 0;}public int exitValue(){if(alive)throw new IllegalThreadStateException();return 0;}public boolean isAlive(){return alive;}public void destroy(){alive=false;try{keep.close();}catch(IOException ignored){}}public Process destroyForcibly(){destroy();return this;}
 }
}
