package es.aula.examen;
import org.junit.jupiter.api.*;import org.junit.jupiter.api.io.TempDir;import static org.junit.jupiter.api.Assertions.*;
import com.fasterxml.jackson.databind.ObjectMapper;import java.nio.file.*;
class AnalysisSettingsTest {
 @TempDir Path root;
 @Test void globalPolicyPersistsAndControlsAllAnalyzers()throws Exception{
  var file=root.resolve("analysis.json");var mapper=new ObjectMapper();
  var settings=new AnalysisSettings(mapper,file.toString());
  assertFalse(settings.get().enabled());
  settings.save(mapper.readValue("{\"enabled\":true}",AnalysisSettings.Policy.class));
  var loaded=new AnalysisSettings(mapper,file.toString());
  assertTrue(loaded.get().java()&&loaded.get().python()&&loaded.get().web()&&loaded.get().sql());
  assertTrue(loaded.allows("java"));assertTrue(loaded.allows("python"));
  assertFalse(loaded.allows("web"));assertFalse(loaded.allows("sql"));
  assertThrows(IllegalArgumentException.class,()->loaded.save(null));
  loaded.save(mapper.readValue("{\"enabled\":false,\"java\":true,\"python\":true,\"web\":true,\"sql\":true}",AnalysisSettings.Policy.class));
  assertFalse(loaded.get().java()||loaded.get().python()||loaded.get().web()||loaded.get().sql());
 }
 @Test void readsMixedAndIncompleteLegacyPoliciesWithoutEnablingNewAnalyzers()throws Exception{
  var file=root.resolve("legacy-analysis.json");var mapper=new ObjectMapper();
  Files.writeString(file,"{\"java\":true,\"python\":false}");
  assertFalse(new AnalysisSettings(mapper,file.toString()).get().enabled());
  Files.writeString(file,"{\"java\":true,\"python\":true,\"web\":true,\"sql\":true}");
  assertTrue(new AnalysisSettings(mapper,file.toString()).get().enabled());
 }
 @Test void missingContainerRuntimeIsAnAnalysisErrorAndReleasesTheSlot()throws Exception{
  var mapper=new ObjectMapper();var admissions=new Admissions(root.resolve("a.json"),mapper,java.time.Clock.systemUTC());var tasks=new TaskCatalog(admissions,mapper,root.resolve("tasks").toString());var task=tasks.create("P","python");
  admissions.update(TestGroups.config(30,true,java.util.List.of("Ana"),java.util.List.of(),300));String owner=admissions.admit("Ana").id();var session=new org.springframework.mock.web.MockHttpSession();session.setAttribute(StudentGate.KEY,owner);
  var settings=new AnalysisSettings(mapper,root.resolve("analysis.json").toString());settings.save(new AnalysisSettings.Policy(true));var api=new AnalysisApi(settings,admissions,tasks,mapper,root.resolve("missing-podman").toString(),"java","python");
  for(int i=0;i<2;i++){var error=assertThrows(IllegalArgumentException.class,()->api.analyze(session,new AnalysisApi.Request(task.id(),"print(1)",null)));assertTrue(error.getMessage().contains("Podman"));}
 }

}
