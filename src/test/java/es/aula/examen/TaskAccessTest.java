package es.aula.examen;
import org.junit.jupiter.api.*;import org.springframework.boot.test.context.SpringBootTest;import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.beans.factory.annotation.Autowired;import org.springframework.test.context.DynamicPropertyRegistry;import org.springframework.test.context.DynamicPropertySource;import org.springframework.test.web.servlet.MockMvc;import org.springframework.mock.web.MockHttpSession;
import java.nio.file.*;import java.util.*;import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.*;
@SpringBootTest @AutoConfigureMockMvc class TaskAccessTest {
 static Path dir;static{try{dir=Files.createTempDirectory("task-access-");Files.writeString(dir.resolve("admin.properties"),"passwordHash="+new org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder().encode("test-only-password")+"\n");}catch(Exception e){throw new RuntimeException(e);}}
 @DynamicPropertySource static void properties(DynamicPropertyRegistry r){r.add("admin.credentials-file",()->dir.resolve("admin.properties").toString());r.add("admissions.file",()->dir.resolve("admissions.json").toString());r.add("network.engine-file",()->dir.resolve("missing-network.html").toString());r.add("tasks.directory",()->dir.resolve("tasks").toString());r.add("tasks.deliveries-directory",()->dir.resolve("deliveries").toString());r.add("seb.settings-file",()->dir.resolve("seb.json").toString());r.add("tasks.sql.credentials-file",()->dir.resolve("missing.properties").toString());}
 @Autowired MockMvc mvc;@Autowired Admissions a;@Autowired SubmissionStore deliveries;@Autowired TaskCatalog tasks;
 @BeforeEach void reset()throws Exception{a.revokeAll();deliveries.deleteAll();var old=a.configuration();a.update(new Admissions.Config(old.maxSessions(),false,old.groups(),old.timeoutSeconds()));a.update(TestGroups.config(30,false,List.of("Ana"),List.of(),120));for(var t:tasks.list())tasks.delete(t.id());}
 @Test void protectedRoutesRequireStudentOrAdminAndCsrf()throws Exception{mvc.perform(get("/api/student/tasks")).andExpect(status().isUnauthorized());mvc.perform(get("/task-client.js")).andExpect(status().isFound());mvc.perform(get("/admin/api/tasks")).andExpect(status().isUnauthorized());mvc.perform(post("/admin/api/tasks").with(user("admin").roles("ADMIN")).contentType("application/json").content("{\"name\":\"P\",\"type\":\"python\"}")).andExpect(status().isForbidden());mvc.perform(post("/admin/api/tasks").with(user("admin").roles("ADMIN")).with(csrf()).contentType("application/json").content("{\"name\":\"P\",\"type\":\"python\"}")).andExpect(status().isOk());}
 @Test void officialPreviewSubmissionDownloadAndRevocation()throws Exception{var t=tasks.create("T","python");tasks.update(t.id(),"T","Oficial");a.update(TestGroups.config(30,true,List.of("Ana"),List.of(),120));var active=a.admit("Ana");var session=new MockHttpSession();session.setAttribute(StudentGate.KEY,active.id());mvc.perform(get("/api/student/draft").session(session)).andExpect(status().isOk()).andExpect(jsonPath("$.revision").value(0));mvc.perform(post("/api/student/submission-preview").session(session).with(csrf()).contentType("application/json").content("{\"revision\":0}")).andExpect(status().isOk()).andExpect(jsonPath("$.text").value(org.hamcrest.Matchers.containsString("Oficial")));mvc.perform(post("/api/student/submit").session(session).with(csrf()).contentType("application/json").content("{\"revision\":0}")).andExpect(status().isOk());mvc.perform(post("/admin/api/prepare").with(user("admin").roles("ADMIN")).with(csrf())).andExpect(status().isBadRequest());String list=mvc.perform(get("/admin/api/deliveries").with(user("admin").roles("ADMIN"))).andExpect(status().isOk()).andReturn().getResponse().getContentAsString();String id=new com.fasterxml.jackson.databind.ObjectMapper().readTree(list).get(0).get("id").asText();mvc.perform(get("/admin/api/deliveries/"+id+"/download").with(user("admin").roles("ADMIN"))).andExpect(status().isOk()).andExpect(header().string("Content-Disposition",org.hamcrest.Matchers.containsString(".txt"))).andExpect(content().string(org.hamcrest.Matchers.containsString("# Sesión: Ana")));a.revoke(active.id());mvc.perform(post("/api/student/submit").session(session).with(csrf()).contentType("application/json").content("{\"revision\":0}")).andExpect(status().isUnauthorized());mvc.perform(get("/admin/api/deliveries").with(user("admin").roles("ADMIN"))).andExpect(status().isOk());}

 @Test void groupAuthorizationProtectsListingDraftExecutionAndEveryResourceRoute()throws Exception{
  var groups=List.of(new Admissions.Group("a","A",List.of("Ana")),new Admissions.Group("b","B",List.of("Luis")),new Admissions.Group("c","C",List.of("Eva")));
  a.update(new Admissions.Config(30,false,groups,120));var allowed=tasks.create("Visible","python");tasks.update(allowed.id(),"Visible","Oficial A",false,List.of("a"));
  var hidden=tasks.create("Oculta","java");tasks.update(hidden.id(),"Oculta","Oficial B",false,List.of("b"));tasks.input(hidden.id()).upload("privado.csv","secreto".getBytes());
  a.update(new Admissions.Config(30,true,groups,120));var session=new MockHttpSession();mvc.perform(post("/api/entry").session(session).with(csrf()).contentType("application/json").content("{\"name\":\"Ana\"}")).andExpect(status().isOk());
  mvc.perform(get("/api/student/tasks").session(session)).andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(1)).andExpect(jsonPath("$[0].name").value("Visible"));
  for(String suffix:List.of("/images","/images-bundle","/images/x.png","/java-files","/java-files/content?area=entrada&path=privado.csv","/sql"))mvc.perform(get("/api/student/tasks/"+hidden.id()+suffix).session(session)).andExpect(status().isForbidden());
  for(String suffix:List.of("/sql/query","/sql/reset"))mvc.perform(post("/api/student/tasks/"+hidden.id()+suffix).session(session).with(csrf()).contentType("application/json").content("{}")).andExpect(status().isForbidden());
  mvc.perform(post("/api/execute").session(session).with(csrf()).header("X-Exam-Client","1").contentType("application/json").content("{\"taskId\":\""+hidden.id()+"\",\"code\":\"x\",\"stdin\":\"\"}")).andExpect(status().isForbidden());
  mvc.perform(post("/api/entry").with(csrf()).contentType("application/json").content("{\"name\":\"Eva\"}")).andExpect(status().isBadRequest());
  mvc.perform(get("/admin/api/deliveries").with(user("admin").roles("ADMIN"))).andExpect(status().isOk()).andExpect(jsonPath("$[0].initial").value(true)).andExpect(jsonPath("$[0].group").value("A")).andExpect(jsonPath("$[0].locked").value(false));
  mvc.perform(get("/api/student/draft").session(session)).andExpect(status().isOk()).andExpect(jsonPath("$.work."+hidden.id()).doesNotExist());
 }
 @Test void reloadKeepsSessionButLeaveLocksAndDeletingReleasesTheName()throws Exception{
  tasks.create("Python","python");a.update(TestGroups.config(30,true,List.of("Ana"),List.of(),120));var session=new MockHttpSession();var entry=post("/api/entry").session(session).with(csrf()).contentType("application/json").content("{\"name\":\"Ana\"}");mvc.perform(entry).andExpect(status().isOk());
  mvc.perform(get("/").session(session)).andExpect(status().isOk());mvc.perform(post("/api/entry").session(session).with(csrf()).contentType("application/json").content("{\"name\":\"Ana\"}")).andExpect(status().isOk());org.junit.jupiter.api.Assertions.assertEquals(1,deliveries.list().size());org.junit.jupiter.api.Assertions.assertFalse(deliveries.list().get(0).locked());
  mvc.perform(post("/api/student/leave").session(session).with(csrf())).andExpect(status().isOk());org.junit.jupiter.api.Assertions.assertTrue(deliveries.list().get(0).locked());
  mvc.perform(post("/api/entry").with(csrf()).contentType("application/json").content("{\"name\":\"ANA\"}")).andExpect(status().isBadRequest());
  String id=deliveries.list().get(0).id();mvc.perform(delete("/admin/api/deliveries/"+id).with(user("admin").roles("ADMIN")).with(csrf())).andExpect(status().isOk());
  mvc.perform(post("/api/entry").session(session).with(csrf()).contentType("application/json").content("{\"name\":\"Ana\"}")).andExpect(status().isOk());
  String permit=(String)session.getAttribute(StudentGate.KEY);mvc.perform(delete("/admin/api/deliveries").with(user("admin").roles("ADMIN")).with(csrf()).contentType("application/json").content("{\"ids\":[\""+id+"\"]}")).andExpect(status().isOk());org.junit.jupiter.api.Assertions.assertFalse(a.isActive(permit));mvc.perform(post("/api/student/submit").session(session).with(csrf()).contentType("application/json").content("{\"revision\":0}")).andExpect(status().isUnauthorized());
 }
 @Test void zipFilterIsAuthenticatedAndStreamsPlainTextEntries()throws Exception{
  var groups=List.of(new Admissions.Group("a","A",List.of("Ana")),new Admissions.Group("b","B",List.of("Luis")));a.update(new Admissions.Config(30,false,groups,120));tasks.create("Python","python");a.update(new Admissions.Config(30,true,groups,120));a.admit("Ana");a.admit("Luis");
  mvc.perform(get("/admin/api/deliveries?group=a").with(user("admin").roles("ADMIN"))).andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(1)).andExpect(jsonPath("$[0].name").value("Ana"));mvc.perform(get("/admin/api/deliveries/zip?group=a")).andExpect(status().isUnauthorized());
  var result=mvc.perform(get("/admin/api/deliveries/zip?ids="+deliveries.summaries("a").get(0).id()).with(user("admin").roles("ADMIN"))).andExpect(request().asyncStarted()).andReturn();byte[] data=mvc.perform(asyncDispatch(result)).andExpect(status().isOk()).andExpect(content().contentType("application/zip")).andReturn().getResponse().getContentAsByteArray();
  try(var zip=new java.util.zip.ZipInputStream(new java.io.ByteArrayInputStream(data))){org.junit.jupiter.api.Assertions.assertNotNull(zip.getNextEntry());String text=new String(zip.readAllBytes(),java.nio.charset.StandardCharsets.UTF_8);org.junit.jupiter.api.Assertions.assertTrue(text.contains("# Sesión: Ana"));org.junit.jupiter.api.Assertions.assertFalse(text.contains("Luis"));org.junit.jupiter.api.Assertions.assertNull(zip.getNextEntry());}
 }

 @Test void newAdministrationOperationsNeedAuthenticationCsrfAndCorrectionIsSandboxed()throws Exception{
  tasks.create("Python","python");a.update(TestGroups.config(30,true,List.of("Ana"),List.of(),120));var active=a.admit("Ana");String id=deliveries.list().get(0).id();
  mvc.perform(post("/admin/api/deliveries/"+id+"/unlock").with(user("admin").roles("ADMIN"))).andExpect(status().isForbidden());
  mvc.perform(get("/admin/api/deliveries/"+id+"/hash")).andExpect(status().isUnauthorized());mvc.perform(get("/admin/api/mail")).andExpect(status().isUnauthorized());
  mvc.perform(post("/admin/api/mail/preview").with(user("admin").roles("ADMIN")).contentType("application/json").content("{}")).andExpect(status().isForbidden());
  var file=new org.springframework.mock.web.MockMultipartFile("file","correccion.html","text/html","<script>alert(1)</script><p>Bien</p>".getBytes());mvc.perform(multipart("/admin/api/deliveries/"+id+"/correction").file(file).with(user("admin").roles("ADMIN")).with(csrf())).andExpect(status().isOk());
  mvc.perform(get("/admin/api/deliveries/"+id+"/correction").with(user("admin").roles("ADMIN"))).andExpect(status().isOk()).andExpect(header().string("Content-Security-Policy",org.hamcrest.Matchers.containsString("sandbox"))).andExpect(header().string("Content-Security-Policy",org.hamcrest.Matchers.containsString("default-src 'none'")));
  a.revoke(active.id());mvc.perform(post("/admin/api/deliveries/"+id+"/unlock").with(user("admin").roles("ADMIN")).with(csrf())).andExpect(status().isOk());mvc.perform(get("/admin/api/deliveries").with(user("admin").roles("ADMIN"))).andExpect(jsonPath("$[0].unlocked").value(true)).andExpect(jsonPath("$[0].correction").value(true));
  mvc.perform(get("/admin/api/csv/tasks?template=true").with(user("admin").roles("ADMIN"))).andExpect(status().isOk()).andExpect(header().string("Content-Disposition",org.hamcrest.Matchers.containsString("plantilla")));
 }
 @Test void quizSecretsNeverReachStudentAndAnalysisConfigurationIsEnforced()throws Exception{
  var t=tasks.create("Test","test");var spec=new Quiz.Spec(List.of(new Quiz.Question("q","Pregunta",false,List.of(new Quiz.Option("a","Uno"),new Quiz.Option("b","Dos")),List.of("b"))),true,true);
  tasks.update(t.id(),t.name(),"",true,List.of(),"",null,new TaskCatalog.Resources(false,false,false,false,false),spec);
  a.update(TestGroups.config(30,true,List.of("Ana"),List.of(),120));var active=a.admit("Ana");var session=new MockHttpSession();session.setAttribute(StudentGate.KEY,active.id());
  String json=mvc.perform(get("/api/student/tasks").session(session)).andExpect(status().isOk()).andExpect(jsonPath("$[0].quiz.questions[0].options.length()").value(2)).andReturn().getResponse().getContentAsString();org.junit.jupiter.api.Assertions.assertFalse(json.contains("correct"));
  mvc.perform(put("/admin/api/analysis").session(session).with(csrf()).contentType("application/json").content("{\"java\":true,\"python\":true}")).andExpect(status().isUnauthorized());
  mvc.perform(post("/api/student/analyze").session(session).with(csrf()).contentType("application/json").content("{\"taskId\":\""+t.id()+"\",\"code\":\"x\"}")).andExpect(status().isBadRequest());
  mvc.perform(post("/api/student/submission-preview").session(session).with(csrf()).contentType("application/json").content("{\"revision\":0}")).andExpect(status().isOk()).andExpect(jsonPath("$.text").value(org.hamcrest.Matchers.not(org.hamcrest.Matchers.containsString("CORRECCIÓN DEL TEST"))));
  mvc.perform(post("/api/student/submit").session(session).with(csrf()).contentType("application/json").content("{\"revision\":0}")).andExpect(status().isOk()).andExpect(jsonPath("$.text").doesNotExist());
  org.junit.jupiter.api.Assertions.assertTrue(deliveries.list().get(0).text().contains("Nota: 0,00"));
  a.revoke(active.id());mvc.perform(post("/api/student/analyze").session(session).with(csrf()).contentType("application/json").content("{}")).andExpect(status().isUnauthorized());
 }


 @Test void networkRoutesRequirePermitGroupAndCsrf()throws Exception{
  var t=tasks.create("Redes","network");
  mvc.perform(get("/api/student/tasks/"+t.id()+"/network/simulator")).andExpect(status().isUnauthorized());
  mvc.perform(get("/network.js")).andExpect(status().isFound());
  var file=new org.springframework.mock.web.MockMultipartFile("file","initial.netsim.json","application/json",NetworkLab.empty("INICIAL").getBytes(java.nio.charset.StandardCharsets.UTF_8));
  mvc.perform(multipart("/admin/api/tasks/"+t.id()+"/network-initial").file(file).with(user("admin").roles("ADMIN"))).andExpect(status().isForbidden());
  mvc.perform(multipart("/admin/api/tasks/"+t.id()+"/network-initial").file(file).with(user("admin").roles("ADMIN")).with(csrf())).andExpect(status().isOk());
  a.update(TestGroups.config(30,true,List.of("Ana"),List.of(),300));var active=a.admit("Ana");var session=new MockHttpSession();session.setAttribute(StudentGate.KEY,active.id());
  mvc.perform(get("/api/student/tasks/"+t.id()+"/network/simulator").session(session)).andExpect(status().isServiceUnavailable()).andExpect(header().string("Content-Security-Policy",org.hamcrest.Matchers.containsString("connect-src 'none'")));
  mvc.perform(get("/api/student/tasks/"+"f".repeat(32)+"/network/simulator").session(session)).andExpect(status().isForbidden());
  a.revoke(active.id());mvc.perform(get("/api/student/tasks/"+t.id()+"/network/simulator").session(session)).andExpect(status().isUnauthorized());
 }

 @Test void databaseHintsExposeNamesOnlyAndDiagramRequiresItsFlag()throws Exception{
  var j=tasks.create("Java","java");var q=tasks.create("SQL","sql");tasks.update(j.id(),j.name(),"",true,List.of(),"",null,new TaskCatalog.Resources(false,false,false,false,false,false,true,false));tasks.script(j.id(),"CREATE TABLE datos(id INT);");
  a.update(TestGroups.config(30,true,List.of("Ana"),List.of(),300));var active=a.admit("Ana");var session=new MockHttpSession();session.setAttribute(StudentGate.KEY,active.id());
  mvc.perform(get("/api/student/tasks/"+j.id()+"/database").session(session)).andExpect(status().isOk()).andExpect(jsonPath("$.ready").value(false)).andExpect(jsonPath("$.variables",org.hamcrest.Matchers.hasItem("AULA_DB_PASSWORD"))).andExpect(jsonPath("$.password").doesNotExist()).andExpect(jsonPath("$.credentials").doesNotExist());
  mvc.perform(get("/api/student/tasks/"+q.id()+"/sql/diagram").session(session)).andExpect(status().isBadRequest());
  mvc.perform(get("/api/student/tasks/"+q.id()+"/sql/diagram/layout").session(session)).andExpect(status().isBadRequest());
  mvc.perform(put("/api/student/tasks/"+q.id()+"/sql/diagram/layout").session(session).contentType("application/json").content("{}" )).andExpect(status().isForbidden());
  a.revoke(active.id());mvc.perform(get("/api/student/tasks/"+j.id()+"/database").session(session)).andExpect(status().isUnauthorized());
 }

 @Test void springManifestAndSubmissionAreAuthorizedAndProtected()throws Exception{
  var t=tasks.create("Spring","spring");byte[] seed=SpringProjectTest.zip(SpringProjectTest.source());
  mvc.perform(multipart("/admin/api/tasks/"+t.id()+"/spring-project").file(new org.springframework.mock.web.MockMultipartFile("file","src.zip","application/zip",seed)).with(user("admin").roles("ADMIN")).with(csrf())).andExpect(status().isOk()).andExpect(jsonPath("$.mainClass").value("a.App"));
  a.update(TestGroups.config(30,true,List.of("Ana"),List.of(),300));var active=a.admit("Ana");var session=new MockHttpSession();session.setAttribute(StudentGate.KEY,active.id());
  mvc.perform(get("/api/student/tasks/"+t.id()+"/spring-project").session(session)).andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(4));
  mvc.perform(post("/api/student/tasks/"+t.id()+"/spring/save").session(session).contentType("application/json").content("{\"revision\":0}")).andExpect(status().isForbidden());
  mvc.perform(post("/api/student/tasks/"+t.id()+"/spring/save").session(session).with(csrf()).contentType("application/json").content("{\"revision\":0}")).andExpect(status().isOk()).andExpect(jsonPath("$.phase").value("stopped"));
  mvc.perform(post("/api/student/submit").session(session).with(csrf()).contentType("application/json").content("{\"revision\":0}")).andExpect(status().isOk());String id=deliveries.list().get(0).id();
  mvc.perform(get("/admin/api/deliveries/"+id+"/spring").with(user("admin").roles("ADMIN"))).andExpect(status().isOk()).andExpect(header().string("Content-Type","application/zip"));
  mvc.perform(get("/lab-preview/"+"a".repeat(64)+"/")).andExpect(status().isUnauthorized()).andExpect(header().string("Content-Security-Policy",org.hamcrest.Matchers.containsString("sandbox allow-scripts allow-forms")));
  mvc.perform(post("/lab-preview/"+"a".repeat(64)+"/saludar")).andExpect(status().isUnauthorized());
  a.revoke(active.id());mvc.perform(get("/api/student/tasks/"+t.id()+"/spring-project").session(session)).andExpect(status().isUnauthorized());
 }

 @Test void springLimitsRequireAdminAndCsrfAndValidateTheirRelationships()throws Exception{
  mvc.perform(get("/admin/api/spring-execution")).andExpect(status().isUnauthorized());
  mvc.perform(put("/admin/api/spring-execution").with(user("admin").roles("ADMIN")).contentType("application/json").content("{\"maxInstances\":5,\"startTurns\":2,\"minMinutes\":3,\"maxMinutes\":0}")).andExpect(status().isForbidden());
  mvc.perform(put("/admin/api/spring-execution").with(user("admin").roles("ADMIN")).with(csrf()).contentType("application/json").content("{\"maxInstances\":5,\"startTurns\":2,\"minMinutes\":3,\"maxMinutes\":0}")).andExpect(status().isOk()).andExpect(jsonPath("$.maxInstances").value(5));
  mvc.perform(put("/admin/api/spring-execution").with(user("admin").roles("ADMIN")).with(csrf()).contentType("application/json").content("{\"maxInstances\":1,\"startTurns\":2,\"minMinutes\":3,\"maxMinutes\":0}")).andExpect(status().isBadRequest());
  mvc.perform(get("/admin/api/spring-execution").with(user("admin").roles("ADMIN"))).andExpect(status().isOk()).andExpect(jsonPath("$.maxInstances").value(5));
 }

 @Test void springDatabaseResourcesRequireItsFlagAndKeepInspectionReadOnly()throws Exception{
  var t=tasks.create("JPA","spring");tasks.update(t.id(),t.name(),"",true,List.of(),"",null,new TaskCatalog.Resources(false,false,false,false,false,false,true,false));tasks.script(t.id(),"CREATE TABLE productos(id BIGINT PRIMARY KEY);");
  mvc.perform(delete("/admin/api/tasks/"+t.id()+"/sql").with(user("admin").roles("ADMIN")).with(csrf())).andExpect(status().isOk());org.junit.jupiter.api.Assertions.assertNull(tasks.script(t.id()));
  a.update(TestGroups.config(30,true,List.of("Ana"),List.of(),300));var student=a.admit("Ana");var session=new MockHttpSession();session.setAttribute(StudentGate.KEY,student.id());
  mvc.perform(get("/api/student/tasks/"+t.id()+"/sql/diagram/layout").session(session)).andExpect(status().isOk());
  mvc.perform(get("/api/student/tasks/"+t.id()+"/spring/database/rows").param("table","productos; DROP DATABASE mysql").session(session)).andExpect(status().isBadRequest());
  mvc.perform(get("/api/student/tasks/"+t.id()+"/spring/database/rows").param("table","productos").param("page","201").session(session)).andExpect(status().isBadRequest());
  mvc.perform(post("/api/student/tasks/"+t.id()+"/sql/query").session(session).with(csrf()).contentType("application/json").content("{\"sql\":\"SELECT 1\"}")).andExpect(status().isBadRequest());
  a.revoke(student.id());mvc.perform(get("/api/student/tasks/"+t.id()+"/sql/diagram/layout").session(session)).andExpect(status().isUnauthorized());
 }
}
