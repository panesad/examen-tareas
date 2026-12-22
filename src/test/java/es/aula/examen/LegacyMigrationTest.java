package es.aula.examen;
import com.fasterxml.jackson.databind.*;import org.junit.jupiter.api.*;import org.junit.jupiter.api.io.TempDir;import java.nio.file.*;import static org.junit.jupiter.api.Assertions.*;
class LegacyMigrationTest {
 @TempDir Path dir;
 ObjectMapper strict(){return new ObjectMapper().enable(DeserializationFeature.FAIL_ON_NULL_FOR_PRIMITIVES);}
 @Test void oldAdmissionsDefaultDurationWithoutRelaxingStrictValidation()throws Exception{Files.writeString(dir.resolve("admissions.json"),"{\"maxSessions\":30,\"open\":false,\"groups\":[],\"timeoutSeconds\":300}");var a=new Admissions(dir.resolve("admissions.json"),strict(),new AdmissionsTest.Time());assertEquals(0,a.configuration().sessionMinutes());assertEquals(300,a.configuration().timeoutSeconds());}
 @Test void oldDeliveryRemainsLockedWithoutUnlockField()throws Exception{var m=strict();var a=new Admissions(dir.resolve("a.json"),m,new AdmissionsTest.Time());var tasks=new TaskCatalog(a,m,dir.resolve("tasks").toString());var drafts=new TaskDrafts(a,tasks);Path root=Files.createDirectory(dir.resolve("deliveries"));String id="a".repeat(64);var delivery=new SubmissionStore.Delivery(id,"ana","g","G","2026-11-04T00:00:00Z","original",false,false);var node=m.createObjectNode();node.set("delivery",m.valueToTree(delivery));node.put("owner","old-session");m.writeValue(root.resolve(id+".json").toFile(),node);var store=new SubmissionStore(a,tasks,drafts,m,root.toString());assertTrue(store.get(id).locked());assertFalse(store.resumable(id));assertEquals("original",store.get(id).text());}
}
