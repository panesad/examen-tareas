package es.aula.examen;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import java.io.IOException;
import java.nio.file.*;
import java.util.Set;

@Service
public class ExecutionSettings {
 public record Policy(String mode,int turns,int runSeconds,int inputSeconds,int interactiveLimit) {
  boolean allows(String requested){return Set.of("batch","interactive").contains(requested)&&(mode.equals("both")||mode.equals(requested));}
 }
 private final ObjectMapper mapper;
 private final Path file;
 private volatile Policy policy=new Policy("both",4,15,120,8);
 public ExecutionSettings(ObjectMapper mapper,@Value("${execution.settings-file:config/execution.json}") String file)throws IOException{
  this.mapper=mapper;this.file=Path.of(file).toAbsolutePath();
  if(Files.exists(this.file)){policy=mapper.readValue(this.file.toFile(),Policy.class);validate(policy);}
 }
 public Policy get(){var p=policy;return ClassroomRuntime.configured()?new Policy(p.mode(),ClassroomRuntime.limits().turns(),p.runSeconds(),p.inputSeconds(),ClassroomRuntime.limits().interactive()):p;}
 public synchronized Policy save(Policy next)throws IOException{
  if(next==null)throw new IllegalArgumentException("Configuración incompleta.");if(ClassroomRuntime.configured())next=new Policy(next.mode(),ClassroomRuntime.limits().turns(),next.runSeconds(),next.inputSeconds(),ClassroomRuntime.limits().interactive());validate(next);Files.createDirectories(file.getParent());Path temp=Files.createTempFile(file.getParent(),".execution-",".json");
  try{mapper.writeValue(temp.toFile(),next);Files.move(temp,file,StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING);policy=next;return next;}
  finally{Files.deleteIfExists(temp);}
 }
 private static void validate(Policy p){
  if(p==null||p.mode()==null||!Set.of("both","batch","interactive").contains(p.mode())||p.turns()<1||p.turns()>16||p.runSeconds()<1||p.runSeconds()>120||p.inputSeconds()<10||p.inputSeconds()>600||p.interactiveLimit()<1||p.interactiveLimit()>30)
   throw new IllegalArgumentException("Ajustes no válidos: turnos 1–16, ejecución 1–120 s, espera de entrada 10–600 s y programas interactivos 1–30.");
 }
}
