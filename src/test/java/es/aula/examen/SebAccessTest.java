package es.aula.examen;
import org.junit.jupiter.api.*;import org.springframework.boot.test.context.SpringBootTest;import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.beans.factory.annotation.Autowired;import org.springframework.test.context.DynamicPropertyRegistry;import org.springframework.test.context.DynamicPropertySource;import org.springframework.test.web.servlet.MockMvc;import org.springframework.mock.web.MockHttpSession;import org.springframework.boot.test.mock.mockito.MockBean;
import java.nio.file.*;import java.util.*;import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.*;import static org.mockito.Mockito.*;import static org.mockito.ArgumentMatchers.*;
@SpringBootTest @AutoConfigureMockMvc class SebAccessTest {
 static Path dir;static{try{dir=Files.createTempDirectory("seb-access-");Files.writeString(dir.resolve("admin.properties"),"passwordHash="+new org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder().encode("test-only-password")+"\n");}catch(Exception e){throw new RuntimeException(e);}}
 @DynamicPropertySource static void properties(DynamicPropertyRegistry r){r.add("admin.credentials-file",()->dir.resolve("admin.properties").toString());r.add("admissions.file",()->dir.resolve("admissions.json").toString());r.add("tasks.directory",()->dir.resolve("tasks").toString());r.add("tasks.deliveries-directory",()->dir.resolve("deliveries").toString());r.add("tasks.sql.credentials-file",()->dir.resolve("missing.properties").toString());r.add("seb.settings-file",()->dir.resolve("seb.json").toString());}
 @Autowired MockMvc mvc;@Autowired Admissions a;@Autowired SubmissionStore deliveries;@Autowired TaskCatalog tasks;@Autowired SebSettings seb;@MockBean Runner runner;
 final String key="c".repeat(64),origin="https://examen.appanes.es";
 String hash(String path){return SebSettings.hash(origin+path,key);}
 @BeforeEach void setup()throws Exception{a.revokeAll();deliveries.deleteAll();var prior=a.configuration();a.update(new Admissions.Config(prior.maxSessions(),false,prior.groups(),prior.timeoutSeconds(),prior.sessionMinutes()));a.update(TestGroups.config(30,false,List.of("Ana"),List.of(),120));seb.update(new SebSettings.Config(false,"",List.of()));for(var t:tasks.list())tasks.delete(t.id());tasks.create("Python","python");}
 @Test void localMailAndCorrectionsAreHiddenByDefaultWithoutChangingAdminAccess()throws Exception{mvc.perform(get("/admin/api/features")).andExpect(status().isUnauthorized());mvc.perform(get("/admin/api/features").with(user("admin").roles("ADMIN"))).andExpect(status().isOk()).andExpect(jsonPath("$.localTools").value(false));Assertions.assertTrue(new AdminFeatures(true).features().get("localTools"));}
 void require()throws Exception{seb.update(new SebSettings.Config(true,origin,List.of(key)));a.update(TestGroups.config(30,true,List.of("Ana"),List.of(),120));}
 @Test void enablingRejectsNormalBrowserAndFakeUserAgentButEntryAndAdminStayAccessible()throws Exception{require();mvc.perform(get("/entry.html")).andExpect(status().isOk());mvc.perform(get("/api/seb-status")).andExpect(status().isOk()).andExpect(jsonPath("$.required").value(true)).andExpect(jsonPath("$.verified").value(false)).andExpect(jsonPath("$.browserExamKeys").doesNotExist());mvc.perform(post("/api/entry").with(csrf()).header("User-Agent","SafeExamBrowser/3.10.2").contentType("application/json").content("{\"name\":\"Ana\"}")).andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("SEB_REQUIRED"));Assertions.assertTrue(a.sessions().isEmpty());mvc.perform(get("/admin/api/seb").with(user("admin").roles("ADMIN"))).andExpect(status().isOk());mvc.perform(get("/admin/login.html")).andExpect(status().isOk());}
 @Test void validBekAllowsEntryExecutionSaveAndSendButMissingOrReplayedHashNeverDoes()throws Exception{require();var session=new MockHttpSession();mvc.perform(post("/api/entry").session(session).with(csrf()).header(SebSettings.HEADER,hash("/api/entry")).contentType("application/json").content("{\"name\":\"Ana\"}")).andExpect(status().isOk());for(String path:List.of("/execution.js","/api/student/execution","/api/student/executions/current","/api/student/tasks","/api/student/draft","/api/student/tasks/x/images","/api/student/tasks/x/sql","/api/student/tasks/x/java-files"))mvc.perform(get(path).session(session)).andExpect(status().isForbidden());for(String path:List.of("/api/execute","/api/student/executions","/api/student/executions/test/input","/api/student/draft","/api/student/submit","/api/student/submission-preview","/api/student/tasks/x/sql/query","/api/student/tasks/x/sql/reset"))mvc.perform(post(path).session(session).with(csrf()).contentType("application/json").content("{}")).andExpect(status().isForbidden());verifyNoInteractions(runner);
  mvc.perform(get("/api/student/tasks").session(session).header(SebSettings.HEADER,hash("/api/entry"))).andExpect(status().isForbidden());mvc.perform(get("/api/student/draft").session(session).header(SebSettings.HEADER,hash("/api/student/draft"))).andExpect(status().isOk());
  when(runner.runJob(eq("python"),any(),anyString(),anyString(),any(),any())).thenAnswer(invocation->{var job=invocation.<ExecutionJobs.Job>getArgument(5);byte[] bytes="OK".getBytes();job.append(bytes,0,bytes.length);return new Runner.JavaRun(new Runner.Result("",0,false,false),Map.of(),"");});String body="{\"taskId\":\""+tasks.list().get(0).id()+"\",\"code\":\"print(1)\",\"stdin\":\"\"}";mvc.perform(post("/api/execute").session(session).with(csrf()).header(SebSettings.HEADER,hash("/api/execute")).header("X-Exam-Client","1").contentType("application/json").content(body)).andExpect(status().isOk()).andExpect(jsonPath("$.output").value("OK"));mvc.perform(post("/api/student/submit").session(session).with(csrf()).header(SebSettings.HEADER,hash("/api/student/submit")).contentType("application/json").content("{\"revision\":0}")).andExpect(status().isOk());mvc.perform(get("/app.js").session(session)).andExpect(status().isForbidden());mvc.perform(get("/").session(session)).andExpect(status().isFound()).andExpect(redirectedUrl("/entry.html?seb=required"));mvc.perform(get("/app.js").session(session).header(SebSettings.HEADER,hash("/app.js"))).andExpect(status().isOk());Assertions.assertEquals(1,a.sessions().size());}
 @Test void changingModeRequiresCsrfAndClosedAdmissionsAndNoSessions()throws Exception{
  seb.update(new SebSettings.Config(true,origin,List.of(key)));
  String path="/admin/api/exam-mode",off="{\"mode\":\"exam\"}";
  mvc.perform(put(path).with(user("admin").roles("ADMIN")).contentType("application/json").content(off)).andExpect(status().isForbidden());
  mvc.perform(put(path).with(user("admin").roles("ADMIN")).with(csrf()).contentType("application/json").content(off)).andExpect(status().isOk());
  Assertions.assertEquals(List.of(key),seb.configuration().browserExamKeys());
  var c=a.configuration();a.update(new Admissions.Config(30,true,c.groups(),120));
  mvc.perform(put(path).with(user("admin").roles("ADMIN")).with(csrf()).contentType("application/json").content(off)).andExpect(status().isBadRequest());
  mvc.perform(post("/api/entry").with(csrf()).contentType("application/json").content("{\"name\":\"Ana\"}")).andExpect(status().isOk());
  a.update(new Admissions.Config(30,false,c.groups(),120));
  mvc.perform(put(path).with(user("admin").roles("ADMIN")).with(csrf()).contentType("application/json").content(off)).andExpect(status().isBadRequest());
 }
 @Test void practiceCanReenterWithoutChangingPreviousDelivery()throws Exception{
  var c=a.configuration();
  a.update(new Admissions.Config(30,true,c.groups(),120));
  var previous=a.admit("Ana");a.revoke(previous.id());var locked=deliveries.list().get(0);
  a.update(new Admissions.Config(30,false,c.groups(),120));
  seb.changeMode("practice");a.update(new Admissions.Config(30,true,c.groups(),120));
  var session=new MockHttpSession();String name="{\"name\":\"Ana\"}";
  mvc.perform(post("/api/entry").session(session).with(csrf()).contentType("application/json").content(name)).andExpect(status().isOk());
  mvc.perform(get("/api/student/exam-mode").session(session)).andExpect(status().isOk()).andExpect(jsonPath("$.mode").value("practice"));
  for(String path:List.of("/api/student/submission-preview","/api/student/submit","/api/student/tasks/"+tasks.list().get(0).id()+"/restore"))
   mvc.perform(post(path).session(session).with(csrf()).contentType("application/json").content("{\"revision\":0}")).andExpect(status().isBadRequest());
  mvc.perform(post("/api/student/leave").session(session).with(csrf())).andExpect(status().isOk());
  mvc.perform(post("/api/entry").session(session).with(csrf()).contentType("application/json").content(name)).andExpect(status().isOk());
  Assertions.assertEquals(List.of(locked),deliveries.list());
 }
 @Test void emptySebModeCanBeConfiguredButCannotOpenAdmissions()throws Exception{
  seb.changeMode("seb");
  mvc.perform(put("/admin/api/admissions-open").with(user("admin").roles("ADMIN")).with(csrf()).contentType("application/json").content("{\"open\":true}")).andExpect(status().isBadRequest());
  mvc.perform(put("/admin/api/seb").with(user("admin").roles("ADMIN")).with(csrf()).contentType("application/json").content("{\"required\":false,\"examMode\":\"practice\",\"method\":\"BEK\",\"publicUrl\":\""+origin+"\",\"browserExamKeys\":[\""+key+"\"]}")).andExpect(status().isOk());
  Assertions.assertEquals("seb",seb.examMode());
  mvc.perform(put("/admin/api/admissions-open").with(user("admin").roles("ADMIN")).with(csrf()).contentType("application/json").content("{\"open\":true}")).andExpect(status().isOk());
 }

 @Test void ckAndExtraordinaryAdmissionAreIndependent()throws Exception{
  seb.update(new SebSettings.Config(true,origin,List.of(key),"CK",List.of("a".repeat(64))));
  a.update(TestGroups.config(30,true,List.of("Ana","Bea"),List.of(),120));
  String entry="/api/entry",student="{\"name\":\"Ana\"}";
  mvc.perform(post(entry).with(csrf()).header(SebSettings.HEADER,hash(entry)).contentType("application/json").content(student)).andExpect(status().isForbidden());
  var normal=new MockHttpSession();
  mvc.perform(post(entry).session(normal).with(csrf()).header(SebSettings.CK_HEADER,SebSettings.hash(origin+entry,"a".repeat(64))).contentType("application/json").content(student)).andExpect(status().isOk());
  var invitation=seb.invite("Bea","Equipo comprobado");
  var extra=new MockHttpSession();
  String body="{\"name\":\"Bea\",\"exceptionCode\":\""+invitation.code()+"\"}";
  mvc.perform(post(entry).session(extra).with(csrf()).contentType("application/json").content(body)).andExpect(status().isForbidden());
  mvc.perform(post(entry).session(extra).with(csrf()).header(SebSettings.CK_HEADER,"b".repeat(64)).contentType("application/json").content(body)).andExpect(status().isOk());
  mvc.perform(get("/api/student/tasks").session(extra).header(SebSettings.CK_HEADER,"b".repeat(64))).andExpect(status().isOk());
  mvc.perform(get("/api/student/tasks").session(extra)).andExpect(status().isForbidden());
  mvc.perform(post(entry).with(csrf()).header(SebSettings.CK_HEADER,"b".repeat(64)).contentType("application/json").content(body)).andExpect(status().isForbidden());
  Assertions.assertEquals("Bea",seb.history().get(0).name());
  Assertions.assertTrue(seb.exceptionalPermits().contains(extra.getAttribute(StudentGate.KEY)));
 }
}
