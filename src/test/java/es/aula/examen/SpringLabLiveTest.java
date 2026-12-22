package es.aula.examen;
import org.junit.jupiter.api.*;import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;import org.junit.jupiter.api.io.TempDir;import static org.junit.jupiter.api.Assertions.*;import com.fasterxml.jackson.databind.ObjectMapper;import java.nio.file.*;import java.nio.charset.StandardCharsets;import java.util.*;
/** Opt-in integration: requires rootless Podman, cgroup v2 and examen-spring:1. */
@EnabledIfEnvironmentVariable(named="EXAM_TEST_SPRING",matches="1")
class SpringLabLiveTest {
 @TempDir Path dir;
 @Test void javaRestartHtmlHotSavePostAndPrivatePreview()throws Exception{
  var json=new ObjectMapper();var a=new Admissions(dir.resolve("a.json").toString(),json);a.update(TestGroups.config(30,false,List.of("Ana","Luis"),List.of(),600));var tasks=new TaskCatalog(a,json,dir.resolve("tasks").toString());var t=tasks.create("Spring","spring");tasks.springProject(t.id(),SpringProject.upload(Files.readAllBytes(Path.of("examples/spring-basico.zip"))));var drafts=new TaskDrafts(a,tasks);a.update(TestGroups.config(30,true,List.of("Ana","Luis"),List.of(),600));var ana=a.admit("Ana");var luis=a.admit("Luis");var labs=new SpringLabs(a,tasks,drafts,new LinuxEngine("podman"),json,"localhost/examen-spring:2",2,384,dir.resolve("tasks").toString());
  try{
   labs.start(ana.id(),t.id(),0);var state=ready(labs,ana.id(),t.id());String token=state.preview().split("/")[2];assertTrue(page(labs,token,state.preview(),"GET",new byte[0]).contains("Hola desde Spring"));assertTrue(page(labs,token,state.preview()+"saludar","POST","nombre=Ana".getBytes()).contains("Hola, Ana"));
   var d=drafts.get(ana.id());var w=d.work().get(t.id());var files=new LinkedHashMap<>(w.spring());String template="src/main/resources/templates/inicio.html",controller="src/main/java/es/aula/demo/SaludoController.java";files.put(template,files.get(template).replace("Modifica este texto","HTML NUEVO"));files.put(controller,files.get(controller).replace("Hola desde Spring","JAVA NUEVO"));d=drafts.put(ana.id(),new TaskDrafts.Draft(d.revision(),t.id(),Map.of(t.id(),new TaskDrafts.Work(w.files(),0,"","","","","","",Map.of(),"",files))));var saved=labs.save(ana.id(),t.id(),d.revision());assertTrue(saved.restartRequired());String html=page(labs,token,state.preview(),"GET",new byte[0]);assertTrue(html.contains("HTML NUEVO"));assertTrue(html.contains("Hola desde Spring"));
   labs.start(ana.id(),t.id(),d.revision());var restarted=ready(labs,ana.id(),t.id());String newToken=restarted.preview().split("/")[2];assertFalse(token.equals(newToken));assertThrows(JavaWorkspaces.Gone.class,()->labs.preview(token,state.preview(),"GET",null,null,new byte[0]));assertTrue(page(labs,newToken,restarted.preview(),"GET",new byte[0]).contains("JAVA NUEVO"));
   labs.start(luis.id(),t.id(),0);var other=ready(labs,luis.id(),t.id());assertTrue(page(labs,other.preview().split("/")[2],other.preview(),"GET",new byte[0]).contains("Hola desde Spring"));
   a.revoke(ana.id());assertThrows(JavaWorkspaces.Gone.class,()->labs.preview(newToken,restarted.preview(),"GET",null,null,new byte[0]));
  }finally{labs.close();}
 }
 private static SpringLabs.State ready(SpringLabs labs,String permit,String task)throws Exception{for(int n=0;n<110;n++){var state=labs.status(permit,task);if(state.phase().equals("running"))return state;if(state.phase().equals("failed"))fail(state.message()+"\n"+state.log());Thread.sleep(1000);}throw new AssertionError("No arrancó Spring");}
 private static String page(SpringLabs labs,String token,String path,String method,byte[] body){var r=labs.preview(token,path,method,null,"application/x-www-form-urlencoded",body);assertEquals(200,r.status());return new String(Base64.getDecoder().decode(r.body()),StandardCharsets.UTF_8);}
}
