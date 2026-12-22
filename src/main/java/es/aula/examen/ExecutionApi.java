package es.aula.examen;

import jakarta.servlet.http.HttpSession;
import org.springframework.web.bind.annotation.*;
import java.io.IOException;
import java.util.Map;

@RestController
public class ExecutionApi {
 private final Admissions admissions;
 private final TaskCatalog tasks;
 private final TaskJava files;
 private final Runner runner;
 private final ExecutionSettings settings;
 private final ExecutionJobs jobs;
 @org.springframework.beans.factory.annotation.Autowired private TaskSql database;
 public ExecutionApi(Admissions a,TaskCatalog t,TaskJava f,Runner r,ExecutionSettings s,ExecutionJobs j){admissions=a;tasks=t;files=f;runner=r;settings=s;jobs=j;}
 public record Request(String taskId,String code,String stdin,java.util.List<JavaProject.Source> files,String mode){}
 public record Line(long prompt,String value){}
 private String owner(HttpSession session){String id=(String)session.getAttribute(StudentGate.KEY);if(id==null||!admissions.isActive(id))throw new JavaWorkspaces.Gone();return id;}
 @GetMapping({"/admin/api/execution","/api/student/execution"})public ExecutionSettings.Policy policy(){return settings.get();}
 @PutMapping("/admin/api/execution")public ExecutionSettings.Policy save(@RequestBody ExecutionSettings.Policy p)throws IOException{var saved=settings.save(p);jobs.policyChanged();return saved;}
 private ExecutionJobs.Job launch(HttpSession session,Request r)throws IOException{
  synchronized(admissions){
   String owner=owner(session);var task=tasks.authorized(owner,r.taskId());
   if(r.stdin()==null||r.stdin().length()>16384)throw new IllegalArgumentException("Entrada demasiado grande.");
   if(task.type().equals("java"))JavaProject.validate(r.files());
   else if(task.type().equals("python")){var sources=PythonProject.resolve(r.files(),r.code());PythonProject.validate(sources,true);r=new Request(r.taskId(),sources.get(0).code(),r.stdin(),sources,r.mode());}else throw new IllegalArgumentException("Código o tipo de tarea no válido.");
   TaskDrafts.protectedSources(task,r.files());final Request request=r;
   var workspace=files.get(owner,task.id());
   return jobs.start(owner,task.id(),request.mode(),job->{if(!task.resources().database())return runner.runJob(task.type(),request.files(),request.code(),request.stdin(),workspace,job);try(var access=database.program(owner,task.id())){var out=runner.runJob(task.type(),request.files(),request.code(),request.stdin(),workspace,job,access);String warning=access.warning();return new Runner.JavaRun(out.result(),out.files(),out.fileWarning()+(warning.isBlank()?"":" "+warning));}},out->files.commit(owner,task.id(),workspace,out));
  }
 }
 @PostMapping("/api/student/executions")public ExecutionJobs.View start(HttpSession s,@RequestBody Request r)throws IOException{return launch(s,r).view();}
 @GetMapping("/api/student/executions/current")public Object current(HttpSession s){return jobs.current(owner(s));}
 @GetMapping("/api/student/executions/{id}")public ExecutionJobs.View status(HttpSession s,@PathVariable String id){return jobs.owned(owner(s),id).view();}
 @PostMapping("/api/student/executions/{id}/input")public ExecutionJobs.View input(HttpSession s,@PathVariable String id,@RequestBody Line line){var job=jobs.owned(owner(s),id);job.submit(line.prompt(),line.value());return job.view();}
 @DeleteMapping("/api/student/executions/{id}")public ExecutionJobs.View stop(HttpSession s,@PathVariable String id){var job=jobs.owned(owner(s),id);job.stop();return job.view();}
 @PostMapping("/api/execute")public Map<String,Object> legacy(HttpSession s,@RequestBody Request r,@RequestHeader(value="X-Exam-Client",required=false)String client)throws Exception{
  if(!"1".equals(client))throw new IllegalArgumentException("Solicitud no permitida.");
  var job=launch(s,new Request(r.taskId(),r.code(),r.stdin(),r.files(),"batch"));
  var result=job.await();
  return Map.of("output",result.output(),"exitCode",result.exitCode()==null?124:result.exitCode(),"timedOut",result.message().startsWith("Tiempo"),"truncated",result.truncated(),"fileWarning",result.fileWarning());
 }
}
