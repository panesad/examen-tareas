package es.aula.examen;
import org.springframework.web.bind.annotation.*;import org.springframework.web.multipart.MultipartFile;import org.springframework.http.*;
import jakarta.servlet.http.HttpSession;import java.util.*;import java.io.*;import java.nio.charset.StandardCharsets;
@RestController public class TaskApi {
 private final Admissions a;private final TaskCatalog tasks;private final TaskDrafts drafts;private final SubmissionStore deliveries;private final TaskJava java;
 public TaskApi(Admissions a,TaskCatalog t,TaskDrafts d,SubmissionStore s,TaskJava j){this.a=a;tasks=t;drafts=d;deliveries=s;java=j;}
 public record NewTask(String name,String type){}public record EditTask(String name,String statement,boolean allGroups,List<String> groupIds,String glossary,TaskCatalog.Initial initial,TaskCatalog.Resources resources,Quiz.Spec quiz,LocalTerminal.Options localOptions){}public record Revision(long revision){}public record Run(String taskId,String code,String stdin,List<JavaProject.Source> files){}
 private String permit(HttpSession s){String id=(String)s.getAttribute(StudentGate.KEY);drafts.check(id);return id;}
 @GetMapping("/admin/api/tasks")public List<TaskCatalog.Task> tasks(){return tasks.list();}
 @GetMapping("/api/student/tasks")public List<Map<String,Object>> studentTasks(HttpSession s){String owner=permit(s);return tasks.forPermit(owner).stream().map(t->{Map<String,Object> row=new LinkedHashMap<>();row.put("id",t.id());row.put("name",t.name());row.put("type",t.type());row.put("statement",t.statement());row.put("glossary",t.resources().glossary()?t.glossary():"");row.put("resources",t.resources());if(Set.of("java","python","web","sql").contains(t.type()))row.put("initialWork",TaskDrafts.initial(t));if(t.type().equals("test"))row.put("quiz",Quiz.student(t.quiz(),owner+"/"+t.id()));return row;}).toList();}

 @PostMapping("/admin/api/tasks")public TaskCatalog.Task create(@RequestBody NewTask t)throws IOException{return tasks.create(t.name(),t.type());}
 @PutMapping("/admin/api/tasks/{id}")public TaskCatalog.Task edit(@PathVariable String id,@RequestBody EditTask t)throws IOException{
  synchronized(a){
   var old=tasks.get(id);
   var local=t.localOptions();
   if(local!=null){
    tasks.require(id,"local");
    if(!local.initialZip().isEmpty())LocalTerminal.validateInitialZip(local.initialZip());
   }
   return tasks.update(id,t.name(),t.statement(),t.allGroups(),t.groupIds(),t.glossary(),t.initial()==null?old.initial():t.initial(),t.resources(),t.quiz()==null?old.quiz():t.quiz(),local);
  }
 }
 @DeleteMapping("/admin/api/tasks/{id}")public Map<String,Boolean> delete(@PathVariable String id)throws IOException{tasks.delete(id);return Map.of("deleted",true);}
 @PostMapping("/admin/api/prepare")public Map<String,Boolean> prepare()throws IOException{synchronized(a){if(!a.sessions().isEmpty())throw new IllegalArgumentException("Hay sesiones activas. No se pueden editar tareas.");var c=a.configuration();a.update(new Admissions.Config(c.maxSessions(),false,c.groups(),c.timeoutSeconds(),c.sessionMinutes()));return Map.of("closed",true);}}
 @GetMapping("/api/student/draft")public TaskDrafts.Draft draft(HttpSession s){return drafts.get(permit(s));}
 @PutMapping("/api/student/draft")public TaskDrafts.Draft save(HttpSession s,@RequestBody TaskDrafts.Draft d){return drafts.put(permit(s),d);}
 @PostMapping("/api/student/submission-preview")public Map<String,String> preview(HttpSession s,@RequestBody Revision r){return Map.of("text",deliveries.preview(permit(s),r.revision()));}
 @PostMapping("/api/student/submit")public Map<String,String> submit(HttpSession s,@RequestBody Revision r)throws IOException{var d=deliveries.submit(permit(s),r.revision());return Map.of("submittedAt",d.submittedAt(),"name",d.name());}
 @GetMapping("/admin/api/deliveries")public List<Map<String,Object>> deliveries(@RequestParam(defaultValue="")String group)throws IOException{var rows=new ArrayList<Map<String,Object>>();for(var d:deliveries.summaries(group))rows.add(row("id",d.id(),"name",d.name(),"groupId",d.groupId(),"group",d.group(),"submittedAt",d.submittedAt(),"initial",d.initial(),"locked",d.locked(),"unlocked",deliveries.resumable(d.id()),"correction",deliveries.hasCorrection(d.id()),"linux",deliveries.hasLinux(d.id()),"network",deliveries.hasNetwork(d.id()),"spring",deliveries.hasSpring(d.id())));return rows;}
 private static Map<String,Object> row(Object... pairs){var map=new LinkedHashMap<String,Object>();for(int i=0;i<pairs.length;i+=2)map.put((String)pairs[i],pairs[i+1]);return map;}
 @GetMapping("/admin/api/deliveries/zip")public ResponseEntity<org.springframework.web.servlet.mvc.method.annotation.StreamingResponseBody> zip(@RequestParam List<String> ids)throws IOException{deliveries.selection(ids);return ResponseEntity.ok().contentType(MediaType.parseMediaType("application/zip")).header("Content-Disposition","attachment; filename=\"entregas.zip\"").body(out->deliveries.zipSelected(ids,out));}
 @PostMapping("/admin/api/deliveries/zip")public ResponseEntity<org.springframework.web.servlet.mvc.method.annotation.StreamingResponseBody> zipSelected(@RequestBody DeliveryApi.Selection selected)throws IOException{return zip(selected.ids());}
 @GetMapping("/admin/api/deliveries/{id}")public SubmissionStore.Delivery delivery(@PathVariable String id)throws IOException{return deliveries.get(id);}
 @GetMapping("/admin/api/deliveries/{id}/download")public ResponseEntity<byte[]> download(@PathVariable String id)throws IOException{return ResponseEntity.ok().contentType(new MediaType("text","plain",StandardCharsets.UTF_8)).header("Content-Disposition","attachment; filename=\"entrega-"+id+".txt\"").body(deliveries.get(id).text().getBytes(StandardCharsets.UTF_8));}
 @DeleteMapping("/admin/api/deliveries/{id}")public Map<String,Boolean> remove(@PathVariable String id)throws IOException{deliveries.delete(id);return Map.of("deleted",true);}
 @DeleteMapping("/admin/api/deliveries")public Map<String,Boolean> removeAll(@RequestBody DeliveryApi.Selection selection)throws IOException{deliveries.deleteSelected(selection.ids());return Map.of("deleted",true);}
 @GetMapping({"/admin/api/tasks/{task}/images","/api/student/tasks/{task}/images"})public List<ImageCatalog.Image> images(@PathVariable String task,jakarta.servlet.http.HttpServletRequest req)throws IOException{return req.getRequestURI().startsWith("/api/student/")&&!tasks.get(task).resources().webImages()?List.of():tasks.images(task).list();}
 @GetMapping("/api/student/tasks/{task}/images-bundle")public ResponseEntity<byte[]> bundle(@PathVariable String task)throws IOException{return ResponseEntity.ok().contentType(MediaType.APPLICATION_JSON).body(tasks.get(task).resources().webImages()?tasks.images(task).bundle():"{\"images\":{}}".getBytes(StandardCharsets.UTF_8));}
 @GetMapping({"/admin/api/tasks/{task}/images/{name}","/api/student/tasks/{task}/images/{name}"})public ResponseEntity<?> image(@PathVariable String task,@PathVariable String name,jakarta.servlet.http.HttpServletRequest req)throws IOException{if(req.getRequestURI().startsWith("/api/student/")&&!tasks.get(task).resources().webImages())return ResponseEntity.notFound().build();var f=tasks.images(task).get(name);return f==null?ResponseEntity.notFound().build():ResponseEntity.ok().contentType(MediaType.parseMediaType(f.image().mediaType())).body(f.bytes());}
 @PostMapping("/admin/api/tasks/{task}/images")public ImageCatalog.Image image(@PathVariable String task,@RequestParam("file")MultipartFile f)throws IOException{if(f.getSize()>ImageCatalog.MAX_FILE)throw new IllegalArgumentException("Máximo 2 MiB por imagen.");return tasks.mutate(task,"web",()->tasks.images(task).upload(f.getOriginalFilename(),f.getBytes()));}
 @DeleteMapping("/admin/api/tasks/{task}/images/{name}")public Map<String,Boolean> imageDelete(@PathVariable String task,@PathVariable String name)throws IOException{return Map.of("deleted",tasks.mutate(task,"web",()->tasks.images(task).delete(name)));}
 @GetMapping({"/admin/api/tasks/{task}/statement-images","/api/student/tasks/{task}/statement-images"})
 public List<ImageCatalog.Image> statementImages(@PathVariable String task,jakarta.servlet.http.HttpServletRequest req)throws IOException{return StudentGate.requestPath(req).startsWith("/api/student/")&&!tasks.get(task).resources().statementImages()?List.of():tasks.statementList(task);}
 @GetMapping({"/admin/api/tasks/{task}/statement-images/{name}","/api/student/tasks/{task}/statement-images/{name}"})
 public ResponseEntity<byte[]> statementImage(@PathVariable String task,@PathVariable String name,jakarta.servlet.http.HttpServletRequest req)throws IOException{
  if(StudentGate.requestPath(req).startsWith("/api/student/")&&!tasks.get(task).resources().statementImages())return ResponseEntity.notFound().build();
  var f=tasks.statementImages(task).get(name);return f==null?ResponseEntity.notFound().build():ResponseEntity.ok().contentType(MediaType.parseMediaType(f.image().mediaType())).body(f.bytes());
 }
 @PostMapping("/admin/api/tasks/{task}/statement-images")public ImageCatalog.Image uploadStatementImage(@PathVariable String task,@RequestParam("file")MultipartFile file)throws IOException{
  if(file.getSize()>ImageCatalog.MAX_FILE)throw new IllegalArgumentException("Máximo 2 MiB por archivo.");
  synchronized(a){tasks.editable();return tasks.statementImages(task).upload(file.getOriginalFilename(),file.getBytes());}
 }
 @DeleteMapping("/admin/api/tasks/{task}/statement-images/{name}")public Map<String,Boolean> deleteStatementImage(@PathVariable String task,@PathVariable String name)throws IOException{synchronized(a){tasks.editable();return Map.of("deleted",tasks.statementImages(task).delete(name));}}
 @PutMapping("/admin/api/tasks/{task}/statement-images")public Map<String,Boolean> orderStatementImages(@PathVariable String task,@RequestBody List<String> names)throws IOException{tasks.statementOrder(task,names);return Map.of("saved",true);}
 @GetMapping("/admin/api/tasks/{task}/java-files")public List<TextFiles.Item> input(@PathVariable String task)throws IOException{return tasks.input(task).list();}
 @GetMapping("/admin/api/tasks/{task}/java-files/content")public TextFiles.Content inputContent(@PathVariable String task,@RequestParam String path)throws IOException{return tasks.input(task).content(path);}
 @PostMapping("/admin/api/tasks/{task}/java-files")public Map<String,String> input(@PathVariable String task,@RequestParam("file")MultipartFile f)throws IOException{if(f.getSize()>256*1024)throw new IllegalArgumentException("Máximo 256 KiB por archivo.");return Map.of("name",tasks.mutate(task,tasks.get(task).type(),()->tasks.input(task).upload(f.getOriginalFilename(),f.getBytes())));}
 @DeleteMapping("/admin/api/tasks/{task}/java-files/{name}")public Map<String,Boolean> inputDelete(@PathVariable String task,@PathVariable String name)throws IOException{return Map.of("deleted",tasks.mutate(task,tasks.get(task).type(),()->tasks.input(task).delete(name)));}
 @GetMapping("/api/student/tasks/{task}/java-files")public Map<String,Object> files(@PathVariable String task,HttpSession s)throws IOException{var w=java.get(permit(s),task);return Map.of("entrada",TextFiles.list(w.input),"salida",TextFiles.list(w.output.get()));}
 @GetMapping("/api/student/tasks/{task}/java-files/content")public TextFiles.Content content(@PathVariable String task,HttpSession s,@RequestParam String area,@RequestParam String path)throws IOException{if(!Set.of("entrada","salida").contains(area))throw new IllegalArgumentException("Carpeta no permitida.");var w=java.get(permit(s),task);return TextFiles.content(path,area.equals("entrada")?w.input:w.output.get());}
}
