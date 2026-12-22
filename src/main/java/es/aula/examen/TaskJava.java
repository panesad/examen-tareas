package es.aula.examen;
import org.springframework.stereotype.Service;import java.util.*;import java.io.*;
@Service public class TaskJava {
 private final Admissions admissions;private final TaskCatalog tasks;private final Map<String,Map<String,JavaWorkspaces.Workspace>> sessions=new HashMap<>();
 public TaskJava(Admissions a,TaskCatalog t){admissions=a;tasks=t;a.onRemoval(sessions::remove);}
 public JavaWorkspaces.Workspace get(String id,String task)throws IOException{synchronized(admissions){if(!admissions.isActive(id))throw new JavaWorkspaces.Gone();tasks.authorized(id,task);if(!Set.of("java","python").contains(tasks.get(task).type()))throw new IllegalArgumentException("Esta tarea no admite archivos.");var map=sessions.computeIfAbsent(id,k->new HashMap<>());if(!map.containsKey(task))map.put(task,new JavaWorkspaces.Workspace(tasks.input(task).snapshot()));return map.get(task);}}
 public void commit(String id,String task,JavaWorkspaces.Workspace w,Map<String,byte[]> output){synchronized(admissions){var map=sessions.get(id);if(map!=null&&map.get(task)==w)w.output.set(output);}}
}
