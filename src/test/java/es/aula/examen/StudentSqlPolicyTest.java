package es.aula.examen;
import org.junit.jupiter.api.Test;import static org.junit.jupiter.api.Assertions.*;import java.util.*;
class StudentSqlPolicyTest {
 @Test void supportsMutableStatementsAndSemicolonsInLiterals(){var parts=StudentSqlPolicy.script("CREATE TABLE notas(id INT, texto VARCHAR(20)); INSERT INTO notas VALUES(1,'a;b'); UPDATE notas SET texto='hola'; DELETE FROM notas WHERE id=1; ALTER TABLE notas ADD n INT; SHOW TABLES; DESCRIBE notas; DROP TABLE notas;");assertEquals(8,parts.size());assertTrue(parts.get(1).contains("a;b"));}
 @Test void rejectsServerAndAccountOperationsAndResourceAmplification(){for(String sql:List.of("CREATE DATABASE other","DROP DATABASE other","GRANT SELECT ON *.* TO 'x'","CREATE USER x","SET @x=1","SELECT SLEEP(1)","SELECT * FROM mysql.user","LOAD DATA INFILE '/etc/passwd' INTO TABLE t","CREATE TABLE t(a INT) ENGINE=MEMORY","CREATE PROCEDURE p() SELECT 1","DELETE FROM t; USE mysql;"))assertThrows(IllegalArgumentException.class,()->StudentSqlPolicy.script(sql),sql);}
 @Test void commentsDoNotBypassAndQuotedWordsRemainData(){assertThrows(IllegalArgumentException.class,()->StudentSqlPolicy.script("/*!50000 DROP DATABASE x */"));assertEquals(1,StudentSqlPolicy.script("INSERT INTO t VALUES('DROP DATABASE; GRANT'); -- final\n").size());assertThrows(IllegalArgumentException.class,()->StudentSqlPolicy.script("SELECT 1;".repeat(101)));}
 @Test void copiesRowsAndCreatesInvokerViews(){
  var parts=StudentSqlPolicy.script("CREATE TABLE copia AS SELECT id FROM t; INSERT INTO copia SELECT id FROM t; CREATE VIEW v AS SELECT id FROM copia; SHOW CREATE VIEW v; DROP VIEW v;");
  assertEquals(5,parts.size());assertTrue(parts.get(2).contains("CREATE SQL SECURITY INVOKER VIEW"));
 }
 @Test void proceduresRequireOptInAndAcceptDelimiterOrSelection(){
  String definition="CREATE PROCEDURE p(IN n INT) BEGIN DECLARE x INT DEFAULT 0; IF n > 0 THEN SET x = n; ELSE SET x = 1; END IF; SELECT x; END";
  assertThrows(IllegalArgumentException.class,()->StudentSqlPolicy.script(definition));
  assertTrue(StudentSqlPolicy.script(definition,true).get(0).contains("SQL SECURITY INVOKER BEGIN"));
  assertEquals(3,StudentSqlPolicy.script("DELIMITER $$\n"+definition+"$$\nDELIMITER ;\nCALL p(3); DROP PROCEDURE p;",true).size());
  assertThrows(IllegalArgumentException.class,()->StudentSqlPolicy.script("CALL p(3);"));
 }
 @Test void routinesKeepAdministrativeStatementsAndDefinerContextsUnavailable(){
  for(String sql:List.of("CREATE SQL SECURITY DEFINER VIEW v AS SELECT 1","CREATE PROCEDURE p(OUT n INT) BEGIN SELECT 1; END","CREATE PROCEDURE p() BEGIN CALL q(); END","CREATE PROCEDURE p() BEGIN SET undeclared = 1; END","CREATE PROCEDURE p() BEGIN LOOP SELECT 1; END LOOP; END","CREATE PROCEDURE p() BEGIN SELECT 1; END; CALL other.p()"))
   assertThrows(IllegalArgumentException.class,()->StudentSqlPolicy.script(sql,true),sql);
 }
 @Test void cursorAndWhileAreAllowedOnlyInsideOptedInProcedures(){
  String definition="CREATE PROCEDURE resumen() BEGIN DECLARE fin BOOL DEFAULT FALSE; DECLARE valor INT; DECLARE c CURSOR FOR SELECT id FROM datos; DECLARE CONTINUE HANDLER FOR NOT FOUND SET fin = TRUE; OPEN c; WHILE NOT fin DO FETCH c INTO valor; END WHILE; CLOSE c; END";
  assertThrows(IllegalArgumentException.class,()->StudentSqlPolicy.script(definition));
  var sql=StudentSqlPolicy.script(definition,true).get(0);
  assertTrue(sql.contains("DECLARE __aula_loop_steps INT DEFAULT 0;"));
  assertTrue(sql.contains("WHILE NOT fin DO SET __aula_loop_steps"));
  assertThrows(IllegalArgumentException.class,()->StudentSqlPolicy.script("CREATE PROCEDURE p() BEGIN DECLARE __aula_loop_steps INT; END",true));
  assertThrows(IllegalArgumentException.class,()->StudentSqlPolicy.script("CREATE PROCEDURE p() BEGIN FETCH inexistente INTO x; END",true));
 }
}
