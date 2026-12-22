package es.aula.examen;
import org.junit.jupiter.api.*;import org.junit.jupiter.api.io.TempDir;import com.fasterxml.jackson.databind.ObjectMapper;import java.nio.file.*;import java.util.*;import static org.junit.jupiter.api.Assertions.*;
class SqlTablesOptionTest{
 @TempDir Path dir;
 @Test void optionDefaultsMigratesPersistsAndBlocksSchemaEndpoint()throws Exception{
  var mapper=new ObjectMapper();var a=new Admissions(dir.resolve("a.json").toString(),mapper);var tasks=new TaskCatalog(a,mapper,dir.resolve("tasks").toString());var t=tasks.create("SQL","sql");assertFalse(t.resources().tables());var old=mapper.readValue("{\"glossary\":false,\"statementImages\":false,\"initial\":false,\"files\":false,\"webImages\":false}",TaskCatalog.Resources.class);assertTrue(old.tables());var flags=new TaskCatalog.Resources(false,false,false,false,false,false,false,false,false);tasks.update(t.id(),t.name(),"",true,List.of(),"",null,flags);assertFalse(new TaskCatalog(a,mapper,dir.resolve("tasks").toString()).get(t.id()).resources().tables());var sql=new TaskSql(new PrivateSqlSettings(dir.resolve("missing.properties").toString()),tasks,a);try{a.update(TestGroups.config(30,true,List.of("Ana"),List.of(),300));var ana=a.admit("Ana");assertThrows(IllegalArgumentException.class,()->sql.sqlSchema(ana.id(),t.id()));assertEquals(1,StudentSqlPolicy.script("SHOW TABLES;").size());assertEquals(1,StudentSqlPolicy.script("DESCRIBE departamentos;").size());}finally{sql.close();}
 }
}
