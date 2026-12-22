package es.aula.examen;
import org.junit.jupiter.api.*;import org.junit.jupiter.api.io.TempDir;import static org.junit.jupiter.api.Assertions.*;import com.fasterxml.jackson.databind.ObjectMapper;import java.nio.file.*;
class SpringExecutionSettingsTest {
 @TempDir Path dir;
 @Test void defaultsPersistAndInvalidSettingsLeaveFileUntouched()throws Exception{
  var mapper=new ObjectMapper();var file=dir.resolve("settings.json");var s=new SpringExecutionSettings(mapper,file.toString(),10);assertEquals(new SpringExecutionSettings.Policy(10,2,3,0),s.get());var saved=new SpringExecutionSettings.Policy(5,2,3,10);s.save(saved);String before=Files.readString(file);assertEquals(saved,new SpringExecutionSettings(mapper,file.toString(),30).get());
  for(var bad:new SpringExecutionSettings.Policy[]{new SpringExecutionSettings.Policy(0,2,3,0),new SpringExecutionSettings.Policy(31,2,3,0),new SpringExecutionSettings.Policy(1,2,3,0),new SpringExecutionSettings.Policy(10,0,3,0),new SpringExecutionSettings.Policy(10,9,3,0),new SpringExecutionSettings.Policy(10,2,0,0),new SpringExecutionSettings.Policy(10,2,3,2),new SpringExecutionSettings.Policy(10,2,3,1441)})assertThrows(IllegalArgumentException.class,()->s.save(bad));assertEquals(before,Files.readString(file));assertEquals(saved,s.get());
 }
}
