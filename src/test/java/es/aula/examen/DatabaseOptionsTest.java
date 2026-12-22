package es.aula.examen;
import org.junit.jupiter.api.*;import org.junit.jupiter.api.io.TempDir;import com.fasterxml.jackson.databind.ObjectMapper;import java.nio.file.*;import java.util.*;import java.time.Clock;import static org.junit.jupiter.api.Assertions.*;
class DatabaseOptionsTest {
 @TempDir Path dir;ObjectMapper mapper=new ObjectMapper();
 @Test void flagsDefaultOffPersistAndOnlyApplyToExpectedTypes()throws Exception{
  var a=new Admissions(dir.resolve("a.json"),mapper,Clock.systemUTC());var tasks=new TaskCatalog(a,mapper,dir.resolve("tasks").toString());var j=tasks.create("Java","java");var p=tasks.create("Python","python");var q=tasks.create("SQL","sql");
  assertFalse(tasks.get(j.id()).resources().database());assertFalse(tasks.get(q.id()).resources().diagram());assertThrows(IllegalArgumentException.class,()->tasks.script(j.id(),"CREATE TABLE t(id INT);"));
  var db=new TaskCatalog.Resources(false,false,false,true,false,false,true,false);tasks.update(j.id(),j.name(),"",true,List.of(),"",null,db);tasks.script(j.id(),"CREATE TABLE t(id INT);");assertTrue(tasks.get(j.id()).resources().files());assertTrue(tasks.get(j.id()).resources().database());assertEquals("CREATE TABLE t(id INT);",tasks.script(j.id()));
  var diagram=new TaskCatalog.Resources(false,false,false,false,false,false,false,true);tasks.update(q.id(),q.name(),"",true,List.of(),"",null,diagram);assertThrows(IllegalArgumentException.class,()->tasks.update(p.id(),p.name(),"",true,List.of(),"",null,diagram));
  var old=mapper.readTree("{\"glossary\":false,\"statementImages\":false,\"initial\":false,\"files\":false,\"webImages\":false}");var flags=mapper.treeToValue(old,TaskCatalog.Resources.class);assertFalse(flags.database());assertFalse(flags.diagram());
  var restarted=new TaskCatalog(a,mapper,dir.resolve("tasks").toString());assertTrue(restarted.get(j.id()).resources().database());assertTrue(restarted.get(q.id()).resources().diagram());
  var csv=new CsvApi(a,tasks);String text=new String(csv.export("tasks",false).getBody(),java.nio.charset.StandardCharsets.UTF_8);assertTrue(text.contains("database"));assertTrue(text.contains("diagram"));
 }
 @Test void layoutsArePerPermitAndTaskAndNeverPartOfDelivery()throws Exception{
  var a=new Admissions(dir.resolve("a.json"),mapper,Clock.systemUTC());var tasks=new TaskCatalog(a,mapper,dir.resolve("tasks").toString());var t=tasks.create("SQL","sql");tasks.update(t.id(),t.name(),"",true,List.of(),"",null,new TaskCatalog.Resources(false,false,false,false,false,false,false,true));var drafts=new TaskDrafts(a,tasks);var store=new SubmissionStore(a,tasks,drafts,mapper,dir.resolve("out").toString());var layouts=new DiagramLayouts(a,tasks);a.update(TestGroups.config(30,true,List.of("Ana","Luis"),List.of(),300));var ana=a.admit("Ana");var luis=a.admit("Luis");
  var positions=Map.of("clientes",new DiagramLayouts.Position(310,220,true));layouts.put(ana.id(),t.id(),new DiagramLayouts.Layout(positions,.8,10,20));assertTrue(layouts.get(luis.id(),t.id()).positions().isEmpty());assertEquals(310,layouts.get(ana.id(),t.id()).positions().get("clientes").x());assertFalse(store.preview(ana.id(),0).contains("clientes"));assertThrows(IllegalArgumentException.class,()->layouts.put(ana.id(),t.id(),new DiagramLayouts.Layout(positions,Double.NaN,0,0)));a.revoke(ana.id());assertThrows(JavaWorkspaces.Gone.class,()->layouts.get(ana.id(),t.id()));
 }
}
