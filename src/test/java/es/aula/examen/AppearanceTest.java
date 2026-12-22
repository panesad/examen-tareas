package es.aula.examen;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import java.nio.file.Path;
import static org.junit.jupiter.api.Assertions.*;
class AppearanceTest {
 @TempDir Path temp;
 @Test void savesReloadsAndRejectsInvalidTheme()throws Exception{
  Path file=temp.resolve("config/appearance.json");
  var mapper=new ObjectMapper();var settings=new Appearance(mapper,file.toString());
  assertEquals("light",settings.get().theme());
  settings.save(new Appearance.Setting("dark"));
  assertEquals("dark",new Appearance(mapper,file.toString()).get().theme());
  assertThrows(IllegalArgumentException.class,()->settings.save(new Appearance.Setting("invalid")));
  assertEquals("dark",new Appearance(mapper,file.toString()).get().theme());
  settings.save(new Appearance.Setting("light"));
  assertEquals("light",new Appearance(mapper,file.toString()).get().theme());
 }
}
