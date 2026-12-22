package es.aula.examen;
import org.springframework.web.bind.annotation.*;import org.springframework.web.multipart.MultipartFile;import org.springframework.http.*;import jakarta.servlet.http.*;import java.util.*;import java.io.*;
@RestController public class SpringApi {
 private final SpringLabs labs;private final TaskCatalog tasks;private final SubmissionStore store;private final SebSettings seb;
 public SpringApi(SpringLabs l,TaskCatalog t,SubmissionStore s,SebSettings seb){labs=l;tasks=t;store=s;this.seb=seb;}
 @GetMapping("/admin/api/spring-execution")public SpringExecutionSettings.Policy policy(){return labs.policy();}
 @PutMapping("/admin/api/spring-execution")public SpringExecutionSettings.Policy policy(@RequestBody SpringExecutionSettings.Policy policy)throws IOException{return labs.policy(policy);}
 public record Revision(long revision){}public record Editable(List<String> paths){}
 private String permit(HttpSession s){String p=(String)s.getAttribute(StudentGate.KEY);if(p==null)throw new JavaWorkspaces.Gone();return p;}
 @GetMapping("/admin/api/tasks/{task}/spring-project")public SpringProject.Project project(@PathVariable String task)throws IOException{return tasks.springProject(task);}
 @PostMapping("/admin/api/tasks/{task}/spring-project")public SpringProject.Project upload(@PathVariable String task,@RequestParam("file")MultipartFile file)throws IOException{if(file.getSize()>SpringProject.MAX_BYTES)throw new IllegalArgumentException("Máximo 2 MiB por ZIP Spring.");var p=SpringProject.upload(file.getBytes());tasks.springProject(task,p);return p;}
 @PostMapping("/admin/api/tasks/{task}/spring-project/preview")public SpringProject.Project inspect(@PathVariable String task,@RequestParam("file")MultipartFile file)throws IOException{tasks.editable();tasks.require(task,"spring");if(file.getSize()>SpringProject.MAX_BYTES)throw new IllegalArgumentException("Máximo 2 MiB.");return SpringProject.upload(file.getBytes());}
 @PutMapping("/admin/api/tasks/{task}/spring-project/full")public SpringProject.Project full(@PathVariable String task,@RequestBody SpringProject.Project p)throws IOException{tasks.springProject(task,p);return tasks.springProject(task);}
 @PutMapping("/admin/api/tasks/{task}/spring-project")public SpringProject.Project editable(@PathVariable String task,@RequestBody Editable options)throws IOException{
  if(options.paths()==null)throw new IllegalArgumentException("Selecciona los archivos editables.");var p=tasks.springProject(task);if(!p.files().stream().map(SpringProject.Entry::path).toList().containsAll(options.paths()))throw new IllegalArgumentException("Hay rutas desconocidas.");var next=new SpringProject.Project(p.files().stream().map(e->new SpringProject.Entry(e.path(),e.data(),e.text(),options.paths().contains(e.path()))).toList(),p.mainClass());tasks.springProject(task,next);return tasks.springProject(task);
 }
 @DeleteMapping("/admin/api/tasks/{task}/spring-project")public Map<String,Boolean> delete(@PathVariable String task)throws IOException{tasks.springProject(task,SpringProject.empty());return Map.of("deleted",true);}
 @GetMapping("/api/student/tasks/{task}/spring-project")public List<Map<String,Object>> files(@PathVariable String task,HttpSession s)throws IOException{tasks.authorized(permit(s),task);return tasks.springProject(task).files().stream().map(e->{Map<String,Object> m=new LinkedHashMap<>();m.put("path",e.path());m.put("editable",e.editable());m.put("text",e.text());if(e.text()&&!e.editable())m.put("content",SpringProject.text(e));return m;}).toList();}
 @GetMapping("/api/student/tasks/{task}/spring/status")public SpringLabs.State status(@PathVariable String task,HttpSession s){return labs.status(permit(s),task);}
 @PostMapping("/api/student/tasks/{task}/spring/start")public SpringLabs.State start(@PathVariable String task,HttpSession s,@RequestBody Revision r)throws IOException{return labs.start(permit(s),task,r.revision());}
 @PostMapping("/api/student/tasks/{task}/spring/save")public SpringLabs.State save(@PathVariable String task,HttpSession s,@RequestBody Revision r)throws IOException{return labs.save(permit(s),task,r.revision());}
 @PostMapping("/api/student/tasks/{task}/spring/stop")public SpringLabs.State stop(@PathVariable String task,HttpSession s){return labs.stop(permit(s),task);}
 @GetMapping("/admin/api/deliveries/{id}/spring")public ResponseEntity<byte[]> zip(@PathVariable String id)throws IOException{return ResponseEntity.ok().contentType(MediaType.parseMediaType("application/zip")).header("Content-Disposition","attachment; filename=\"entrega-"+id+"-spring.zip\"").body(store.spring(id));}
 @RequestMapping("/lab-preview/{token}/**")public void preview(@PathVariable String token,HttpServletRequest req,HttpServletResponse res)throws IOException{
  String owner=labs.previewPermit(token);if(!seb.allowsPreview(req,owner)){res.setStatus(403);res.setContentType("text/plain;charset=UTF-8");res.getWriter().write("Esta vista previa requiere Safe Exam Browser autorizado.");return;}
  byte[] body=req.getInputStream().readNBytes(262145);var reply=labs.preview(token,StudentGate.requestPath(req),req.getMethod(),req.getQueryString(),req.getContentType(),body);if(reply.status()<100||reply.status()>599)throw new SpringLabs.Failure("Respuesta Spring no válida.");res.setStatus(reply.status());
  for(var e:reply.headers().entrySet())if(e.getKey().equalsIgnoreCase("content-type"))res.setHeader("Content-Type",e.getValue().get(0));
  for(var e:reply.headers().entrySet())if(e.getKey().equalsIgnoreCase("location")){String location=e.getValue().get(0),prefix="/lab-preview/"+token+"/";if(!location.startsWith(prefix)||location.contains("\r")||location.contains("\n")){res.setStatus(502);res.setContentType("text/plain;charset=UTF-8");res.getWriter().write("La redirección debe permanecer dentro de la vista previa. Utiliza rutas de Thymeleaf @{...} o el contexto de la petición.");return;}res.setHeader("Location",location);}
  // No application cookies, authentication or security headers are exposed to the exam origin.
  if(!req.getMethod().equals("HEAD"))res.getOutputStream().write(Base64.getDecoder().decode(reply.body()));
 }
 @ExceptionHandler(SpringLabs.Failure.class)public ResponseEntity<?> failure(SpringLabs.Failure e){org.slf4j.LoggerFactory.getLogger(getClass()).warn("Incidencia Spring",e);return ResponseEntity.status(503).body(Map.of("error",e.getMessage()));}
}
