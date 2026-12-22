package es.aula.examen;
import org.junit.jupiter.api.*;import org.junit.jupiter.api.io.TempDir;import static org.junit.jupiter.api.Assertions.*;
import com.fasterxml.jackson.databind.*;import org.springframework.mock.web.MockMultipartFile;
import java.nio.file.*;import java.nio.charset.StandardCharsets;import java.util.*;import java.time.Clock;
class LearningTasksTest {
 @TempDir Path root;ObjectMapper mapper=new ObjectMapper();Admissions a;TaskCatalog tasks;TaskDrafts drafts;SubmissionStore store;
 @BeforeEach void setup()throws Exception{a=new Admissions(root.resolve("admissions.json"),mapper,Clock.systemUTC());tasks=new TaskCatalog(a,mapper,root.resolve("tasks").toString());drafts=new TaskDrafts(a,tasks);store=new SubmissionStore(a,tasks,drafts,mapper,root.resolve("deliveries").toString());}
 Quiz.Spec quiz(){return new Quiz.Spec(List.of(new Quiz.Question("q1","Única",false,List.of(new Quiz.Option("a","Uno"),new Quiz.Option("b","Dos")),List.of("b")),new Quiz.Question("q2","Múltiple",true,List.of(new Quiz.Option("a","A"),new Quiz.Option("b","B"),new Quiz.Option("c","C")),List.of("a","c")),new Quiz.Question("q3","Vacía",false,List.of(new Quiz.Option("a","Sí"),new Quiz.Option("b","No")),List.of("a"))),true,true);}
 TaskCatalog.Task test()throws Exception{var t=tasks.create("Cuestionario","test");return tasks.update(t.id(),t.name(),"Enunciado",true,List.of(),"",null,new TaskCatalog.Resources(false,false,false,false,false,true),quiz());}
 String enter()throws Exception{a.update(TestGroups.config(30,true,List.of(),List.of("alumno-"),300));return a.admit("alumno-ana").id();}
 @Test void exactMultiScoringAndStableShuffleDoNotRevealKeys()throws Exception{
  var t=test();var publicQuiz=Quiz.student(t.quiz(),"student/task");assertEquals(publicQuiz,Quiz.student(t.quiz(),"student/task"));String json=mapper.writeValueAsString(publicQuiz);assertFalse(json.contains("correct"));
  String score=Quiz.correction(t,Map.of("q1",List.of("b"),"q2",List.of("a")));assertTrue(score.contains("Acertadas: 1"));assertTrue(score.contains("Falladas: 2"));assertTrue(score.contains("Sin responder: 3"));assertTrue(score.contains("Nota: 3,33"));
  assertThrows(IllegalArgumentException.class,()->Quiz.answers(t.quiz(),Map.of("unknown",List.of("a"))));assertThrows(IllegalArgumentException.class,()->Quiz.answers(t.quiz(),Map.of("q1",List.of("a","b"))));assertThrows(IllegalArgumentException.class,()->Quiz.answers(t.quiz(),Map.of("q2",List.of("a","a"))));
 }
 @Test void scratchIsVolatilePreviewHidesScoreAndStoredDeliveryContainsCorrection()throws Exception{
  var t=test();var development=tasks.create("Texto","development");String id=enter();var old=drafts.get(id);var work=new LinkedHashMap<>(old.work());var w=work.get(t.id());
  work.put(t.id(),new TaskDrafts.Work(w.files(),0,"","","","","","SECRETO-BORRADOR",Map.of("q1",List.of("b"),"q2",List.of("a","c"))));
  w=work.get(development.id());String prose="  Párrafo uno\n\n    segundo";work.put(development.id(),new TaskDrafts.Work(w.files(),0,prose,"","","",""));
  var saved=drafts.put(id,new TaskDrafts.Draft(old.revision(),t.id(),work));assertEquals("SECRETO-BORRADOR",drafts.get(id).work().get(t.id()).scratch());
  String preview=store.preview(id,saved.revision());assertFalse(preview.contains("CORRECCIÓN DEL TEST"));assertFalse(preview.contains("SECRETO-BORRADOR"));assertTrue(preview.contains(prose));
  var delivery=store.submit(id,saved.revision());assertTrue(delivery.text().contains("Nota: 6,67"));assertFalse(delivery.text().contains("SECRETO-BORRADOR"));assertFalse(Files.readString(root.resolve("deliveries").resolve(delivery.id()+".json")).contains("SECRETO-BORRADOR"));
  assertTrue(drafts.get(id).work().get(t.id()).scratch().contains("SECRETO"));
  store.restore(id,t.id(),saved.revision());assertEquals("SECRETO-BORRADOR",drafts.get(id).work().get(t.id()).scratch());
 }
 @Test void extendedCsvRoundTripsAndNineAndFiveColumnFilesRemainValid()throws Exception{
  var t=test();var csv=new CsvApi(a,tasks);byte[] encoded=csv.export("tasks",false).getBody();var rows=CsvApi.parse(new String(encoded,StandardCharsets.UTF_8));assertEquals(12,rows.get(0).size());
  csv.upload("tasks",new MockMultipartFile("file","tasks.csv","text/csv",encoded),true);var restored=tasks.get(t.id());assertEquals(t.quiz(),restored.quiz());assertTrue(restored.resources().scratch());
  for(int count:List.of(5,9)){var header=List.of("nombre","tipo","enunciado","glosario","grupos","codigo_inicial","html_inicial","css_inicial","js_inicial").subList(0,count);var row=List.of("Antigua"+count,"python","texto","","*","print(1)","","","").subList(0,count);csv.upload("tasks",new MockMultipartFile("file","old.csv","text/csv",CsvApi.csv(List.of(header,row)).getBytes(StandardCharsets.UTF_8)),true);}
  assertEquals(3,tasks.list().size());
 }
 @Test void oldJsonWithStrictPrimitiveChecksStillLoadsAndInvalidQuizDoesNotSave()throws Exception{
  var t=tasks.create("Python","python");var node=mapper.readTree(root.resolve("tasks/tasks.json").toFile());var task=(com.fasterxml.jackson.databind.node.ObjectNode)node.get(0);task.remove("quiz");((com.fasterxml.jackson.databind.node.ObjectNode)task.get("resources")).remove("scratch");mapper.writeValue(root.resolve("tasks/tasks.json").toFile(),node);
  var strict=mapper.copy().enable(DeserializationFeature.FAIL_ON_NULL_FOR_PRIMITIVES);var loaded=new TaskCatalog(a,strict,root.resolve("tasks").toString());assertFalse(loaded.get(t.id()).resources().scratch());
  var invalid=new Quiz.Spec(Collections.nCopies(51,quiz().questions().get(0)),false,false);assertThrows(IllegalArgumentException.class,()->tasks.update(t.id(),"P","",true,List.of(),"",null,t.resources(),invalid));assertEquals("Python",tasks.get(t.id()).name());
 }
}
