package es.aula.examen;
import org.springframework.web.bind.annotation.*;import org.springframework.stereotype.Service;import jakarta.servlet.http.HttpSession;import java.util.*;
@Service public class DiagramLayouts {
 public record Position(double x,double y,boolean collapsed){}
 public record Layout(Map<String,Position> positions,double zoom,double panX,double panY){}
 private final Admissions admissions;private final TaskCatalog tasks;private final Map<String,Map<String,Layout>> data=new HashMap<>();
 public DiagramLayouts(Admissions a,TaskCatalog t){admissions=a;tasks=t;a.onRemoval(data::remove);}
 private void check(String permit,String task){var t=tasks.authorized(permit,task);if(!(t.type().equals("sql")&&t.resources().diagram()||t.type().equals("spring")&&t.resources().database()))throw new IllegalArgumentException("El diagrama no está activado.");}
 public Layout get(String permit,String task){synchronized(admissions){check(permit,task);return data.getOrDefault(permit,Map.of()).getOrDefault(task,new Layout(Map.of(),1,20,20));}}
 public Layout put(String permit,String task,Layout value){synchronized(admissions){check(permit,task);if(value==null||value.positions()==null||value.positions().size()>30||!Double.isFinite(value.zoom())||value.zoom()<.2||value.zoom()>2||!finite(value.panX())||!finite(value.panY()))throw new IllegalArgumentException("Distribución no válida.");for(var e:value.positions().entrySet()){var p=e.getValue();if(e.getKey()==null||e.getKey().length()>64||p==null||!finite(p.x())||!finite(p.y())||p.x()<0||p.y()<0)throw new IllegalArgumentException("Posición no válida.");}Layout copy=new Layout(Map.copyOf(value.positions()),value.zoom(),value.panX(),value.panY());data.computeIfAbsent(permit,k->new HashMap<>()).put(task,copy);return copy;}}
 private static boolean finite(double n){return Double.isFinite(n)&&Math.abs(n)<=20000;}
 @RestController public static class Api{
  private final DiagramLayouts layouts;public Api(DiagramLayouts l){layouts=l;}
  @GetMapping("/api/student/tasks/{task}/sql/diagram/layout")public Layout get(@PathVariable String task,HttpSession s){return layouts.get((String)s.getAttribute(StudentGate.KEY),task);}
  @PutMapping("/api/student/tasks/{task}/sql/diagram/layout")public Layout put(@PathVariable String task,HttpSession s,@RequestBody Layout v){return layouts.put((String)s.getAttribute(StudentGate.KEY),task,v);}
 }
}
