package es.aula.examen;
import org.junit.jupiter.api.*;import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;import org.junit.jupiter.api.io.TempDir;import static org.junit.jupiter.api.Assertions.*;
import com.fasterxml.jackson.databind.ObjectMapper;import java.nio.file.*;import java.time.Clock;import java.util.*;import java.sql.*;
/** Ejecutar expresamente con un coordinador dedicado a pruebas, nunca el de producción. */
@EnabledIfEnvironmentVariable(named="EXAM_TEST_SQL_FILE",matches=".+")
class TaskSqlLiveTest {
 @TempDir Path temp;
 List<String> databases(PrivateSqlSettings s)throws Exception{var out=new ArrayList<String>();try(var c=s.admin();var st=c.createStatement();var r=st.executeQuery("SHOW DATABASES")){while(r.next())if(r.getString(1).startsWith(s.prefix))out.add(r.getString(1));}return out;}
 @Test void mysqlCopiesAreMutableIsolatedResettableAndDeletedOnRevocationAndRestart()throws Exception{
  var mapper=new ObjectMapper();var a=new Admissions(temp.resolve("admissions.json"),mapper,Clock.systemUTC());var tasks=new TaskCatalog(a,mapper,temp.resolve("tasks").toString());var task=tasks.create("Datos","sql");var other=tasks.create("Otra","sql");String baseline="CREATE TABLE datos(id INT PRIMARY KEY, n INT); INSERT INTO datos VALUES(1,10);";tasks.script(task.id(),baseline);tasks.script(other.id(),baseline);
  var settings=new PrivateSqlSettings(System.getenv("EXAM_TEST_SQL_FILE"));assertTrue(settings.configured());
  try(var c=settings.admin();var st=c.createStatement()){assertThrows(SQLException.class,()->st.execute("CREATE DATABASE fuera_del_prefijo"));}
  var sql=new TaskSql(settings,tasks,a);try{sql.validateScript(baseline);assertThrows(IllegalArgumentException.class,()->sql.validateScript("CREATE TABLE mal(id INVALID_TYPE);"));assertTrue(databases(settings).isEmpty());a.update(TestGroups.config(30,true,List.of(),List.of("alumno-"),120));String first=a.admit("alumno-a").id(),second=a.admit("alumno-b").id();assertEquals(List.of("datos"),sql.status(first,task.id()).tables());sql.status(second,task.id());sql.status(first,other.id());assertEquals(3,databases(settings).size());var update=sql.run(first,task.id(),"UPDATE datos SET n=20; CREATE TABLE propia(id INT); INSERT INTO propia VALUES(1); ALTER TABLE propia ADD nombre VARCHAR(30); DELETE FROM propia WHERE id=1; SELECT n FROM datos;");assertTrue(update.completed());assertEquals("20",update.results().get(5).rows().get(0).get(0));assertEquals("10",sql.run(second,task.id(),"SELECT n FROM datos;").results().get(0).rows().get(0).get(0));assertEquals("10",sql.run(first,other.id(),"SELECT n FROM datos;").results().get(0).rows().get(0).get(0));String secondDb=sql.run(second,task.id(),"SELECT USER();").results().get(0).rows().get(0).get(0).split("@")[0];assertFalse(sql.run(first,task.id(),"SELECT * FROM `"+secondDb+"`.datos;").completed());var failed=sql.run(first,task.id(),"UPDATE datos SET n=30; SELECT inexistente FROM datos; UPDATE datos SET n=99;");assertFalse(failed.completed());assertEquals(2,failed.results().size());assertEquals("30",sql.run(first,task.id(),"SELECT n FROM datos;").results().get(0).rows().get(0).get(0));assertTrue(sql.run(first,task.id(),"SHOW TABLES; DESCRIBE datos; SHOW CREATE TABLE datos;").completed());sql.reset(first,task.id());assertEquals(List.of("datos"),sql.status(first,task.id()).tables());assertEquals("10",sql.run(first,task.id(),"SELECT n FROM datos;").results().get(0).rows().get(0).get(0));a.revoke(first);assertThrows(JavaWorkspaces.Gone.class,()->sql.run(first,task.id(),"SELECT 1"));long until=System.nanoTime()+5_000_000_000L;while(databases(settings).size()!=1&&System.nanoTime()<until)Thread.sleep(20);assertEquals(List.of(secondDb),databases(settings));
  }finally{sql.close();}assertTrue(databases(settings).isEmpty());
  // Simula el resto de una ejecución interrumpida: el nuevo arranque elimina solo su namespace.
  String orphan=settings.prefix+"w0011223344556677";try(var c=settings.admin();var st=c.createStatement()){st.execute("CREATE DATABASE `"+orphan+"`");st.execute("CREATE USER '"+orphan+"'@'localhost' IDENTIFIED BY 'temporary-test-only'");}var restart=new TaskSql(settings,tasks,a);try{assertTrue(databases(settings).isEmpty());}finally{restart.close();}
 }
 @Test void expandedSqlRespectsTaskOptInAndResetRemovesDefinedObjects()throws Exception{
  var mapper=new ObjectMapper();
  var admissions=new Admissions(temp.resolve("admissions.json"),mapper,Clock.systemUTC());
  var tasks=new TaskCatalog(admissions,mapper,temp.resolve("tasks").toString());
  var normal=tasks.create("Base","sql");var advanced=tasks.create("Rutinas","sql");
  var options=mapper.readValue("{\"procedures\":true}",TaskCatalog.Resources.class);
  tasks.update(advanced.id(),advanced.name(),"",true,List.of(),"",null,options);
  for(var task:List.of(normal,advanced))tasks.script(task.id(),"CREATE TABLE datos(id INT); INSERT INTO datos VALUES (1),(2);");
  admissions.update(TestGroups.config(30,true,List.of(),List.of("alumno-"),120));
  String ana=admissions.admit("alumno-a").id(),luis=admissions.admit("alumno-b").id();
  var settings=new PrivateSqlSettings(System.getenv("EXAM_TEST_SQL_FILE"));
  var sql=new TaskSql(settings,tasks,admissions);
  try{
   var views=sql.run(ana,normal.id(),"CREATE TABLE copia AS SELECT id FROM datos; INSERT INTO copia SELECT id FROM datos; CREATE VIEW v AS SELECT id FROM copia; SELECT COUNT(*) AS n FROM v;");
   assertTrue(views.completed(),views.toString());assertEquals(List.of(List.of("4")),views.results().get(3).rows());
   sql.reset(ana,normal.id());
   assertFalse(sql.run(ana,normal.id(),"SELECT * FROM v;").completed());
   String routine="CREATE PROCEDURE p(IN valor INT) BEGIN SELECT valor; SELECT COUNT(*) FROM datos; END";
   assertThrows(IllegalArgumentException.class,()->sql.run(ana,normal.id(),routine));
   var first=sql.run(ana,advanced.id(),"DELIMITER $$\n"+routine+"$$\nDELIMITER ;\nCALL p(7);");
   assertTrue(first.completed(),first.toString());assertEquals(2,first.results().stream().filter(result->!result.columns().isEmpty()).count());
   var other=sql.run(luis,advanced.id(),routine+"; CALL p(3);");assertTrue(other.completed(),other.toString());
   String cursor="CREATE PROCEDURE suma() BEGIN DECLARE fin BOOL DEFAULT FALSE; DECLARE valor INT; DECLARE total INT DEFAULT 0; DECLARE c CURSOR FOR SELECT id FROM datos ORDER BY id; DECLARE CONTINUE HANDLER FOR NOT FOUND SET fin = TRUE; OPEN c; WHILE NOT fin DO FETCH c INTO valor; IF NOT fin THEN SET total = total + valor; END IF; END WHILE; CLOSE c; SELECT total; END";
   var sum=sql.run(ana,advanced.id(),"DELIMITER $$\n"+cursor+"$$\nDELIMITER ;\nCALL suma();");
   assertTrue(sum.completed(),sum.toString());assertEquals(List.of(List.of("3")),sum.results().get(1).rows());
   String bounded="CREATE PROCEDURE comprobar_tope() BEGIN DECLARE pasos INT DEFAULT 0; WHILE TRUE DO SET pasos = pasos + 1; END WHILE; END";
   assertTrue(sql.run(ana,advanced.id(),bounded).completed());
   var limit=sql.run(ana,advanced.id(),"CALL comprobar_tope();");
   assertFalse(limit.completed());assertTrue(limit.results().get(0).error().contains("1000 iteraciones"),limit.toString());
   assertTrue(sql.run(ana,advanced.id(),"SELECT 1;").completed());
   assertTrue(sql.run(luis,advanced.id(),"CALL p(3);").completed());
   sql.reset(ana,advanced.id());
   assertFalse(sql.run(ana,advanced.id(),"CALL p(7);").completed());
   assertTrue(sql.run(luis,advanced.id(),"CALL p(3); DROP PROCEDURE p;").completed());
  }finally{sql.close();}
 }
}
