package es.aula.examen;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import java.nio.file.*;import java.io.*;
@Service public class AnalysisSettings {
 public record Policy(Boolean java,Boolean python,Boolean web,Boolean sql,Boolean enabled){
  public Policy{
   boolean active=enabled==null?Boolean.TRUE.equals(java)&&Boolean.TRUE.equals(python)&&Boolean.TRUE.equals(web)&&Boolean.TRUE.equals(sql):enabled;
   java=python=active;web=sql=enabled=active;
  }
  public Policy(boolean java,boolean python,Boolean web,Boolean sql){this(java,python,web,sql,null);}
  public Policy(boolean enabled){this(false,false,false,false,enabled);}
 }
 private final ObjectMapper mapper;private final Path file;private volatile Policy value=new Policy(false);
 public AnalysisSettings(ObjectMapper m,@Value("${analysis.settings-file:config/analysis.json}")String path)throws IOException{mapper=m;file=Path.of(path).toAbsolutePath();if(Files.exists(file))value=m.readValue(file.toFile(),Policy.class);}
 public Policy get(){return value;}
 public synchronized Policy save(Policy next)throws IOException{if(next==null)throw new IllegalArgumentException("Configuración incompleta.");Files.createDirectories(file.getParent());Path tmp=Files.createTempFile(file.getParent(),".analysis-",".json");try{mapper.writeValue(tmp.toFile(),next);Files.move(tmp,file,StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING);value=next;return value;}finally{Files.deleteIfExists(tmp);}}
 public boolean allows(String type){return value.enabled()&&("java".equals(type)||"python".equals(type));}
}
