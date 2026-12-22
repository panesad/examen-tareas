package es.aula.examen;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.web.bind.annotation.*;
import java.io.IOException;
import java.nio.file.*;
import java.util.Map;

@RestController
public class Appearance {
 private final Path file; private final ObjectMapper mapper; private volatile String theme;
 public record Setting(String theme){}
 public Appearance(ObjectMapper mapper,@Value("${appearance.file:config/appearance.json}")String path)throws IOException{
  this.mapper=mapper;file=Path.of(path).toAbsolutePath();
  theme=Files.exists(file)?checked(mapper.readValue(file.toFile(),Setting.class)):"light";
 }
 private static String checked(Setting value){
  if(value==null||!("light".equals(value.theme())||"dark".equals(value.theme())||"both".equals(value.theme())))
   throw new IllegalArgumentException("Selecciona Claro, Oscuro o Ambos.");
  return value.theme();
 }
 @GetMapping({"/admin/api/appearance","/api/appearance"})
 public Setting get(){return new Setting(theme);}
 @PutMapping("/admin/api/appearance")
 public synchronized Map<String,Boolean> save(@RequestBody Setting setting)throws IOException{
  String next=checked(setting);Files.createDirectories(file.getParent());
  Path tmp=Files.createTempFile(file.getParent(),".appearance-",".tmp");
  try{
   mapper.writeValue(tmp.toFile(),new Setting(next));
   Files.move(tmp,file,StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING);
   theme=next;return Map.of("saved",true);
  }finally{Files.deleteIfExists(tmp);}
 }
}
