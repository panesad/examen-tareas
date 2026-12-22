package es.aula.examen;
import org.springframework.web.bind.annotation.*;import org.springframework.beans.factory.annotation.Value;
import jakarta.servlet.http.HttpSession;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.*;import java.nio.file.*;import java.util.*;import java.util.concurrent.*;
@RestController public class AnalysisApi {
 public record Request(String taskId,String code,List<JavaProject.Source> files){}
 public record Diagnostic(String file,int line,int column,int from,int to,String message){}
 public record Report(List<Diagnostic> diagnostics){}
 private final AnalysisSettings settings;private final Admissions admissions;private final TaskCatalog tasks;private final ObjectMapper mapper;private final String podman,javaImage,pythonImage;
 private final Semaphore admission=ClassroomRuntime.enabled?ClassroomRuntime.analysisAdmission:new Semaphore(10,true),slots=ClassroomRuntime.enabled?ClassroomRuntime.analysisSlots:new Semaphore(2,true);private final Set<String> active=ConcurrentHashMap.newKeySet();
 private final Map<String,Cache> cache=new ConcurrentHashMap<>();private record Cache(String key,Report report){}
 public AnalysisApi(AnalysisSettings settings,Admissions admissions,TaskCatalog tasks,ObjectMapper mapper,@Value("${runner.podman}")String podman,@Value("${runner.java-image}")String javaImage,@Value("${runner.python-image}")String pythonImage){this.settings=settings;this.admissions=admissions;this.tasks=tasks;this.mapper=mapper;this.podman=podman;this.javaImage=javaImage;this.pythonImage=pythonImage;admissions.onRemoval(cache::remove);}
 @GetMapping({"/admin/api/analysis","/api/student/analysis"})public AnalysisSettings.Policy policy(){return settings.get();}
 @PutMapping("/admin/api/analysis")public AnalysisSettings.Policy settings(@RequestBody AnalysisSettings.Policy value)throws IOException{return settings.save(value);}
 @PostMapping("/api/student/analyze")public Report analyze(HttpSession session,@RequestBody Request request)throws Exception{
  String owner=(String)session.getAttribute(StudentGate.KEY),type;
  synchronized(admissions){if(owner==null||!admissions.isActive(owner))throw new JavaWorkspaces.Gone();type=tasks.authorized(owner,request.taskId()).type();}
  if(!settings.allows(type))throw new IllegalArgumentException("El análisis no está activado para esta tarea.");
  if(type.equals("java")){
   var files=request.files();if(files==null||files.isEmpty()||files.size()>10)throw new IllegalArgumentException("Archivos no válidos.");
   // Validate safe paths and lengths, but accept empty and syntactically invalid drafts.
   SessionDrafts.validate(new SessionDrafts.State("",true,"java",files,0,"","","","","","",""));
  }else{var sources=PythonProject.resolve(request.files(),request.code());PythonProject.validate(sources,false);request=new Request(request.taskId(),sources.get(0).code(),sources);}
  synchronized(admissions){TaskDrafts.protectedSources(tasks.authorized(owner,request.taskId()),request.files());}
  String key=type+"/"+mapper.writeValueAsString(request.files());Cache old=cache.get(owner);if(old!=null&&old.key().equals(key))return old.report();
  if(!active.add(owner))throw new Runner.Busy();if(!admission.tryAcquire()){active.remove(owner);throw new Runner.Busy();}boolean acquired=false;
  try{
   acquired=slots.tryAcquire(15,TimeUnit.SECONDS);if(!acquired)throw new Runner.Busy();
   Report report=run(type,request);
   synchronized(admissions){if(!admissions.isActive(owner))throw new JavaWorkspaces.Gone();if(!settings.allows(type))throw new IllegalArgumentException("El profesor ha desactivado el análisis.");cache.put(owner,new Cache(key,report));}
   return report;
  }finally{if(acquired)slots.release();admission.release();active.remove(owner);}
 }
 private Report run(String type,Request request)throws Exception{
  Path dir=Files.createTempDirectory("exam-analysis-");String name="exam-analysis-"+UUID.randomUUID();Process process=null;
  try{
   if(type.equals("java")){
    Path sources=Files.createDirectory(dir.resolve("examen"));for(var f:request.files())Files.writeString(sources.resolve(f.name()),f.code());
    Files.writeString(sources.resolve("Entorno.java"),"package examen; public final class Entorno {public static final java.nio.file.Path ENTRADA=java.nio.file.Path.of(\"/entrada\"),SALIDA=java.nio.file.Path.of(\"/salida\");}");
   }else for(var file:request.files())Files.writeString(dir.resolve(file.name()),file.code());
   String resource=type.equals("java")?"AnalyzeJava.java":"analyze.py",helper=type.equals("java")?resource:".analysis-helper.py";
   try(var in=AnalysisApi.class.getResourceAsStream("/analysis/"+resource)){if(in==null)throw new IOException("Analizador no disponible.");Files.copy(in,dir.resolve(helper));}
   var args=new ArrayList<>(List.of(podman,"run","--rm","--pull=never","--name",name,"--network=none","--read-only","--cap-drop=ALL","--security-opt=no-new-privileges","--userns=keep-id","--memory=512m","--memory-swap=512m","--cpus=1","--pids-limit=96","--ulimit=nofile=128:128","--log-driver=none","--tmpfs=/work:rw,nosuid,nodev,size=64m,mode=1777","--tmpfs=/tmp:rw,nosuid,nodev,size=32m,mode=1777","--volume",dir+":/submission:ro","--entrypoint="+(type.equals("java")?"java":"python3"),type.equals("java")?javaImage:pythonImage));
   if(type.equals("python"))args.addAll(List.of("-I","-B"));args.add("/submission/"+helper);
   process=new ProcessBuilder(args).redirectError(ProcessBuilder.Redirect.DISCARD).start();process.getOutputStream().close();
   var bytes=new ByteArrayOutputStream();Process running=process;
   Thread reader=new Thread(()->{try(var in=running.getInputStream()){byte[] b=new byte[4096];int n;while((n=in.read(b))!=-1){synchronized(bytes){if(bytes.size()+n<=131072)bytes.write(b,0,n);}}}catch(IOException ignored){}},"analysis-output");reader.setDaemon(true);reader.start();
   if(!process.waitFor(25,TimeUnit.SECONDS))throw new IllegalArgumentException("El análisis superó el tiempo máximo. Reduce el código y vuelve a intentarlo.");reader.join(2000);
   if(process.exitValue()!=0)throw new IllegalArgumentException("No se pudo analizar. El profesor debe comprobar el entorno de ejecución.");
   try{return mapper.readValue(bytes.toByteArray(),Report.class);}catch(IOException e){throw new IllegalArgumentException("El analizador no devolvió un resultado válido. Comprueba el entorno de ejecución.");}
  }catch(IOException failure){throw new IllegalArgumentException("No se pudo iniciar el análisis. El profesor debe comprobar Podman y las imágenes de ejecución.",failure);}
  finally{
   if(process!=null&&process.isAlive())process.destroyForcibly();
   try{var p=new ProcessBuilder(podman,"rm","-f",name).redirectOutput(ProcessBuilder.Redirect.DISCARD).redirectError(ProcessBuilder.Redirect.DISCARD).start();if(!p.waitFor(5,TimeUnit.SECONDS))p.destroyForcibly();}catch(Exception ignored){}
   try(var paths=Files.walk(dir)){for(var p:paths.sorted(Comparator.reverseOrder()).toList())Files.deleteIfExists(p);}
  }
 }
}
