package es.aula.examen;
import org.springframework.stereotype.Service;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicReference;
import java.util.concurrent.locks.ReentrantLock;
public class JavaWorkspaces {
 public static class Gone extends RuntimeException{}
 public static final class Workspace {
  final Map<String,byte[]> input;final AtomicReference<Map<String,byte[]>> output=new AtomicReference<>(Map.of());final ReentrantLock execution=new ReentrantLock();
  Workspace(Map<String,byte[]> input){this.input=input;}
 }
 private final Admissions admissions;private final InputFiles initial;private final ConcurrentMap<String,Workspace> sessions=new ConcurrentHashMap<>();
 public JavaWorkspaces(Admissions admissions,InputFiles initial){this.admissions=admissions;this.initial=initial;admissions.onRemoval(sessions::remove);}
 public Workspace prepare(String id){if(id==null||!admissions.isActive(id))throw new Gone();Workspace w=sessions.computeIfAbsent(id,key->new Workspace(initial.snapshot()));if(!admissions.isActive(id)){sessions.remove(id,w);throw new Gone();}return w;}
 public void commit(String id,Workspace w,Map<String,byte[]> output){if(sessions.get(id)==w)w.output.set(output);}
 public List<TextFiles.Item> list(String id,String area){var w=prepare(id);return TextFiles.list(area.equals("entrada")?w.input:w.output.get());}
 public TextFiles.Content content(String id,String area,String path){var w=prepare(id);return TextFiles.content(path,area.equals("entrada")?w.input:w.output.get());}
 @jakarta.annotation.PreDestroy public void clear(){sessions.clear();}
}
