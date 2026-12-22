package es.aula.examen;
import org.springframework.stereotype.Service;
import org.springframework.beans.factory.annotation.Value;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicBoolean;

@Service
public class Runner {
 private final Semaphore admission=ClassroomRuntime.enabled?ClassroomRuntime.legacyAdmission:new Semaphore(30,true), slots=ClassroomRuntime.enabled?ClassroomRuntime.legacySlots:new Semaphore(4,true);
 private final String podman, javaImage, pythonImage;
 public Runner(@Value("${runner.podman}") String podman,@Value("${runner.java-image}") String javaImage,@Value("${runner.python-image}") String pythonImage) { this.podman=podman;this.javaImage=javaImage;this.pythonImage=pythonImage; }
 public record Result(String output, int exitCode, boolean timedOut, boolean truncated) {}
 public static class Busy extends RuntimeException {}
 public Result execute(String language,String code,String input) throws Exception {
  if(!Set.of("java","python").contains(language)) throw new IllegalArgumentException();
  return execute(language,code,input,language.equals("java")?List.of(new JavaProject.Source("Main.java",code)):null);
 }
 public Result executeJava(List<JavaProject.Source> files,String input) throws Exception {
  JavaProject.validate(files); return execute("java",null,input,files);
 }
 private Result execute(String language,String code,String input,List<JavaProject.Source> files) throws Exception {
  if(language.equals("java"))JavaProject.validate(files);
  if(!admission.tryAcquire()) throw new Busy();
  boolean acquired=false; Path dir=null; String name="exam-"+UUID.randomUUID(); Process proc=null;
  try {
   acquired=slots.tryAcquire(90,TimeUnit.SECONDS); if(!acquired) throw new Busy();
   dir=Files.createTempDirectory("exam-");
   if(language.equals("java")) {
    Path sourceDir=Files.createDirectory(dir.resolve("examen"));
    for(JavaProject.Source f:files)Files.writeString(sourceDir.resolve(f.name()),f.code());
   } else Files.writeString(dir.resolve("main.py"),code);
   Files.writeString(dir.resolve("stdin.txt"),input);
   var args=new ArrayList<>(List.of(podman,"run","--rm","--pull=never","--name",name,"--network=none","--read-only","--cap-drop=ALL","--security-opt=no-new-privileges","--userns=keep-id","--memory=512m","--memory-swap=512m","--cpus=1","--pids-limit=96","--ulimit=nofile=128:128","--log-driver=none","--tmpfs=/work:rw,nosuid,nodev,size=64m,mode=1777","--tmpfs=/tmp:rw,nosuid,nodev,size=32m,mode=1777","--volume",dir.toAbsolutePath()+":/submission:ro",language.equals("java")?javaImage:pythonImage));
   proc=new ProcessBuilder(args).redirectErrorStream(true).start();
   proc.getOutputStream().close();
   final Process running=proc; var output=new ByteArrayOutputStream(); var truncated=new AtomicBoolean();
   Thread reader=new Thread(()->{try(var stream=running.getInputStream()){byte[] b=new byte[4096];int n;while((n=stream.read(b))!=-1){int room=65536-output.size();if(room>0)output.write(b,0,Math.min(room,n));if(n>room)truncated.set(true);}}catch(IOException ignored){}},"output-reader");
   reader.setDaemon(true);reader.start();
   boolean done=proc.waitFor(15,TimeUnit.SECONDS);
   if(!done) { remove(name);proc.destroyForcibly();proc.waitFor(5,TimeUnit.SECONDS); }
   reader.join(2000);
   return new Result(output.toString(StandardCharsets.UTF_8),done?proc.exitValue():124,!done,truncated.get());
  } finally {
   if(proc!=null) {remove(name);if(proc.isAlive())proc.destroyForcibly();}
   if(dir!=null)try(var paths=Files.walk(dir)){for(Path f:paths.sorted(Comparator.reverseOrder()).toList())Files.deleteIfExists(f);}catch(IOException ignored){}
   if(acquired)slots.release(); admission.release();
  }
 }
 public record JavaRun(Result result,Map<String,byte[]> files,String fileWarning) {}
 public JavaRun executeJavaFiles(List<JavaProject.Source> files,String input,JavaWorkspaces.Workspace workspace)throws Exception {
  return executeFiles("java",files,null,input,workspace);
 }
 public JavaRun executePythonFiles(String code,String input,JavaWorkspaces.Workspace workspace)throws Exception{return executeFiles("python",null,code,input,workspace);}
 public JavaRun runJob(String language,List<JavaProject.Source> files,String code,String input,JavaWorkspaces.Workspace workspace,ExecutionJobs.Job job)throws Exception{
  return executeFiles(language,files,code,input,workspace,job);
 }
 private JavaRun executeFiles(String language,List<JavaProject.Source> files,String code,String input,JavaWorkspaces.Workspace workspace)throws Exception{
  return executeFiles(language,files,code,input,workspace,null);
 }
 public JavaRun runJob(String language,List<JavaProject.Source> files,String code,String input,JavaWorkspaces.Workspace workspace,ExecutionJobs.Job job,TaskSql.Program database)throws Exception{return executeFiles(language,files,code,input,workspace,job,database);}
 private JavaRun executeFiles(String language,List<JavaProject.Source> files,String code,String input,JavaWorkspaces.Workspace workspace,ExecutionJobs.Job job)throws Exception{
  return executeFiles(language,files,code,input,workspace,job,null);
 }
 private JavaRun executeFiles(String language,List<JavaProject.Source> files,String code,String input,JavaWorkspaces.Workspace workspace,ExecutionJobs.Job job,TaskSql.Program database)throws Exception{
  if(language.equals("java"))JavaProject.validate(files);else{files=PythonProject.resolve(files,code);PythonProject.validate(files,true);}
  if(job==null&&!admission.tryAcquire())throw new Busy();
  boolean acquired=false;Path dir=null;SqlTunnel tunnel=null;String name="exam-"+UUID.randomUUID();
  try {
   if(job==null){acquired=slots.tryAcquire(90,TimeUnit.SECONDS);if(!acquired)throw new Busy();}else job.check();
   dir=Files.createTempDirectory("exam-");Path sources=Files.createDirectory(dir.resolve("examen"));
   if(language.equals("java")){for(var file:files)Files.writeString(sources.resolve(file.name()),file.code());
   Files.writeString(sources.resolve("Entorno.java"),"package examen; public final class Entorno { private Entorno(){} public static final java.nio.file.Path ENTRADA=java.nio.file.Path.of(\"/entrada\"); public static final java.nio.file.Path SALIDA=java.nio.file.Path.of(\"/salida\"); }");
   }else for(var file:files)Files.writeString(dir.resolve(file.name()),file.code());
   Files.writeString(dir.resolve("stdin.txt"),input);
   Path initial=Files.createDirectory(dir.resolve("entrada")),previous=Files.createDirectory(dir.resolve("salida"));
   writeSnapshot(initial,workspace.input);writeSnapshot(previous,workspace.output.get());
   var args=new ArrayList<>(List.of(podman,"run","-d","--rm","--pull=never","--name",name,"--network=none","--read-only","--cap-drop=ALL","--security-opt=no-new-privileges","--userns=keep-id","--memory=512m","--memory-swap=512m","--cpus=1","--pids-limit=96","--ulimit=nofile=128:128","--log-driver=none","--tmpfs=/work:rw,nosuid,nodev,size=64m,mode=1777","--tmpfs=/tmp:rw,nosuid,nodev,size=32m,mode=1777","--tmpfs=/salida:rw,nosuid,nodev,noexec,size=1m,mode=1777","--volume",dir.toAbsolutePath()+":/submission:ro","--volume",initial.toAbsolutePath()+":/entrada:ro","--entrypoint=/bin/sh",language.equals("java")?javaImage:pythonImage,"-c",job==null?"sleep 120":"sleep 960"));
   if(database!=null){
    tunnel=new SqlTunnel(dir.resolve("dbbridge"));var values=new LinkedHashMap<>(database.environment());values.put("AULA_DB_SOCKET","/submission/dbbridge/mysql.sock");
    StringBuilder env=new StringBuilder();for(var e:values.entrySet()){if(e.getValue().contains("\n")||e.getValue().contains("\r"))throw new IOException("Entorno no válido.");env.append(e.getKey()).append('=').append(e.getValue()).append('\n');}
    Path envFile=dir.resolve(".db-environment");Files.writeString(envFile,env.toString());Files.setPosixFilePermissions(envFile,java.nio.file.attribute.PosixFilePermissions.fromString("rw-------"));
    int imageIndex=args.indexOf("--entrypoint=/bin/sh")+1;args.addAll(imageIndex,List.of("--env-file",envFile.toString()));
   }
   Capture started=capture(args,15,65536,true,job);if(started.timedOut||started.exitCode!=0)throw new IOException("No se pudo iniciar el contenedor.");
   String launcher=language.equals("java")?"/opt/run-java.sh":"/opt/run-python.sh";
   Capture run=job==null?capture(List.of(podman,"exec",name,launcher),15,65536,true):executeJob(name,launcher,job);
   if(job!=null)job.finishedProgram();
   // A timeout ends the keeper too: no student processes remain while exporting files.
   if(run.timedOut)return new JavaRun(new Result(run.text(),124,true,run.truncated),workspace.output.get(),"Los archivos de esta ejecución no se conservan al superar el tiempo máximo.");
   Capture archive=capture(List.of(podman,"exec",name,"tar","-C","/salida","-cf","-","."),5,2*1024*1024,false,job);
   Map<String,byte[]> output=workspace.output.get();String warning="";
   if(archive.timedOut||archive.exitCode!=0||archive.truncated)warning="No se pudieron conservar los archivos de esta ejecución. Se mantiene la salida anterior.";
   else try{output=TextFiles.unpack(archive.bytes);}catch(IllegalArgumentException|IOException e){warning="Archivos no conservados: usa archivos normales, rutas válidas, hasta 50 archivos y 1 MiB total. Se mantiene la salida anterior.";}
   return new JavaRun(new Result(run.text(),run.exitCode,false,run.truncated),output,warning);
  }finally{remove(name);if(tunnel!=null)tunnel.close();if(dir!=null)try(var paths=Files.walk(dir)){for(Path path:paths.sorted(Comparator.reverseOrder()).toList())Files.deleteIfExists(path);}catch(IOException ignored){}if(acquired)slots.release();if(job==null)admission.release();}
 }
 private Capture executeJob(String name,String launcher,ExecutionJobs.Job job)throws Exception{
  String token=UUID.randomUUID().toString();
  byte[] marker=("\u001eEXAM:"+token+"\u001f").getBytes(StandardCharsets.US_ASCII);
  var args=new ArrayList<>(List.of(podman,"exec"));
  if(job.interactive)args.add("-i");
  args.addAll(List.of(name,launcher));
  if(job.interactive)args.addAll(List.of("interactive",token));
  job.check();
  Process process=new ProcessBuilder(args).redirectErrorStream(true).start();
  var lines=new ArrayBlockingQueue<String>(1);
  Thread writer=new Thread(()->{try(var out=process.getOutputStream()){
   if(job.interactive)while(true){out.write((lines.take()+"\n").getBytes(StandardCharsets.UTF_8));out.flush();}
  }catch(IOException ignored){}catch(InterruptedException e){Thread.currentThread().interrupt();}},"exam-stdin");
  Thread reader=new Thread(()->{try(var in=process.getInputStream()){
   var protocol=new InputProtocol(marker,job);
   byte[] b=new byte[4096];int n;
   while((n=in.read(b))!=-1){if(job.interactive)protocol.accept(b,n);else job.append(b,0,n);}
   if(job.interactive)protocol.finish();
  }catch(IOException ignored){}},"exam-console");
  writer.setDaemon(true);reader.setDaemon(true);writer.start();reader.start();
  try{
   while(!process.waitFor(25,TimeUnit.MILLISECONDS)){
    job.check();
    String line=job.takeLine();
    if(line!=null&&!lines.offer(line))throw new IOException("La entrada anterior sigue pendiente.");
   }
   job.check();reader.join(1000);
   return new Capture(new byte[0],process.exitValue(),false,false);
  }finally{if(process.isAlive())process.destroyForcibly();writer.interrupt();}
 }
 // The marker is framed independently of newlines so prompts such as input("Edad: ") stream immediately.
 static final class InputProtocol {
  private final byte[] marker;private final ExecutionJobs.Job job;private int matched;
  InputProtocol(byte[] marker,ExecutionJobs.Job job){this.marker=marker;this.job=job;}
  void accept(byte[] bytes,int n){
   int from=0;
   for(int i=0;i<n;i++){
    if(matched>0&&bytes[i]!=marker[matched]){job.append(marker,0,matched);matched=0;from=i;}
    if(bytes[i]==marker[matched]){
     if(matched==0&&i>from)job.append(bytes,from,i-from);
     matched++;from=i+1;
     if(matched==marker.length){matched=0;job.requestLine();}
    }
   }
   if(from<n)job.append(bytes,from,n-from);
  }
  void finish(){if(matched>0)job.append(marker,0,matched);}
 }
 private static void writeSnapshot(Path root,Map<String,byte[]> files)throws IOException{for(var entry:files.entrySet()){Path file=root.resolve(TextFiles.path(entry.getKey()));Files.createDirectories(file.getParent());Files.write(file,entry.getValue());}}
 private record Capture(byte[] bytes,int exitCode,boolean timedOut,boolean truncated){String text(){return new String(bytes,StandardCharsets.UTF_8);}}
 private Capture capture(List<String> args,int seconds,int limit,boolean merge)throws Exception{
  return capture(args,seconds,limit,merge,null);
 }
 private Capture capture(List<String> args,int seconds,int limit,boolean merge,ExecutionJobs.Job job)throws Exception{
  if(job!=null)job.check();
  ProcessBuilder builder=new ProcessBuilder(args);if(merge)builder.redirectErrorStream(true);else builder.redirectError(ProcessBuilder.Redirect.DISCARD);
  Process process=builder.start();process.getOutputStream().close();var output=new ByteArrayOutputStream();var truncated=new AtomicBoolean();
  Thread reader=new Thread(()->{try(var stream=process.getInputStream()){byte[] buffer=new byte[4096];int n;while((n=stream.read(buffer))!=-1){synchronized(output){int room=limit-output.size();if(room>0)output.write(buffer,0,Math.min(room,n));if(n>room)truncated.set(true);}}}catch(IOException ignored){}},"java-files-output");reader.setDaemon(true);reader.start();
  boolean done=false;
  try{if(job==null)done=process.waitFor(seconds,TimeUnit.SECONDS);
  else{long deadline=System.nanoTime()+TimeUnit.SECONDS.toNanos(seconds);while(!(done=process.waitFor(25,TimeUnit.MILLISECONDS))&&System.nanoTime()<deadline)job.check();job.check();}if(!done){process.destroyForcibly();process.waitFor(2,TimeUnit.SECONDS);}reader.join(2000);synchronized(output){return new Capture(output.toByteArray(),done?process.exitValue():124,!done,truncated.get());}}
  finally{if(process.isAlive())process.destroyForcibly();try{process.getInputStream().close();}catch(IOException ignored){}}
 }
 private void remove(String name) {try {var p=new ProcessBuilder(podman,"rm","-f",name).redirectOutput(ProcessBuilder.Redirect.DISCARD).redirectError(ProcessBuilder.Redirect.DISCARD).start();if(!p.waitFor(5,TimeUnit.SECONDS))p.destroyForcibly();}catch(Exception ignored){} }
}
