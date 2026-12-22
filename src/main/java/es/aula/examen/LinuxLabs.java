package es.aula.examen;

import java.io.*;import java.nio.file.*;import java.nio.charset.StandardCharsets;import java.security.*;import java.util.*;import java.util.concurrent.*;
import org.springframework.stereotype.Service;import org.springframework.beans.factory.annotation.Value;import jakarta.annotation.PreDestroy;

@Service public class LinuxLabs {
 public static class Failure extends RuntimeException{Failure(String message){super(message);}Failure(String message,Throwable cause){super(message,cause);}}
 public record Screen(String terminal,long from,long next,long inputSequence,String data,boolean running,String message){}
 public record Bundle(byte[] bytes,String warning){}
 private java.util.function.BooleanSupplier practice=()->false;
 @org.springframework.beans.factory.annotation.Autowired(required=false) void mode(SebSettings seb){practice=seb::practice;}
 private final Admissions admissions;private final TaskCatalog tasks;private final LinuxEngine engine;private final Path deliveries;private final String namespace,image;private final int maxLabs,memory;private final Map<String,Lab> labs=new ConcurrentHashMap<>();private boolean swept;
 private final ExecutorService cleanup=Executors.newFixedThreadPool(2,r->{Thread t=new Thread(r,"linux-cleanup");t.setDaemon(true);return t;});
 private static class Lab {
  final String permit,task,name,delivery;volatile boolean closed;boolean initialized;Process terminal;String token="";long sequence;final Ring output=new Ring();BlockingQueue<byte[]> input=new ArrayBlockingQueue<>(16);
  Lab(String permit,String task,String name,String delivery){this.permit=permit;this.task=task;this.name=name;this.delivery=delivery;}
 }
 static class Ring {
  final byte[] data=new byte[262144];long count;
  synchronized void write(byte[] b,int n){for(int i=0;i<n;i++)data[(int)(count++%data.length)]=b[i];}
  synchronized void clear(){count=0;}
  synchronized Screen screen(Lab l,long after){long from=Math.max(Math.max(0,count-data.length),Math.min(after,count));int size=(int)Math.min(32768,count-from);byte[] result=new byte[size];for(int i=0;i<size;i++)result[i]=data[(int)((from+i)%data.length)];return new Screen(l.token,from,from+size,l.sequence,Base64.getEncoder().encodeToString(result),l.terminal!=null&&l.terminal.isAlive(),l.closed?"Laboratorio cerrado.":l.terminal!=null&&l.terminal.isAlive()?"":"Terminal finalizado. Puedes volver a abrirlo sin perder tus archivos.");}
 }
 public LinuxLabs(Admissions a,TaskCatalog t,LinuxEngine engine,@Value("${tasks.directory:config/tasks}")String taskDir,@Value("${tasks.deliveries-directory:config/deliveries}")String deliveryDir,@Value("${linux.image:localhost/examen-linux:1}")String image,@Value("${linux.max-labs:60}")int maximum,@Value("${linux.memory-mib:128}")int memory){
  admissions=a;tasks=t;this.engine=engine;deliveries=Path.of(deliveryDir).toAbsolutePath();this.image=image;maxLabs=Math.max(1,Math.min(300,maximum));this.memory=Math.max(96,Math.min(1024,memory));namespace=hash(Path.of(taskDir).toAbsolutePath().normalize().toString()).substring(0,16);a.onRemoval(this::remove);
 }
 public int classroomResources(){return labs.size();}
 static String hash(String value){try{return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8)));}catch(NoSuchAlgorithmException e){throw new IllegalStateException(e);}}
 static String deliveryId(String name){return hash(Admissions.normalize(name));}
 private String studentDelivery(String permit){var student=admissions.active(permit);if(student==null)throw new JavaWorkspaces.Gone();return deliveryId(student.name());}
 private void authorized(String permit,String task){tasks.authorized(permit,task);tasks.require(task,"linux");}
 private synchronized Lab lab(String permit,String task,String delivery){
  Lab found=labs.get(permit+"/"+task);if(found!=null&&!found.closed)return found;
  if(labs.size()>=maxLabs)throw new Failure("Se ha alcanzado el límite de laboratorios abiertos. Avisa al profesor.");
  var lab=new Lab(permit,task,"exam-linux-"+namespace+"-"+UUID.randomUUID().toString().replace("-",""),delivery);if(!ClassroomRuntime.linux(lab.name))throw new Failure("Se ha alcanzado el límite global de laboratorios Linux.");labs.put(permit+"/"+task,lab);return lab;
 }
 private LinuxEngine.Result command(List<String> args,byte[] input,int seconds,int limit){try{return engine.exec(args,input,seconds,limit);}catch(IOException e){throw new Failure("No se pudo comunicar con el laboratorio Linux. El profesor debe revisar Podman y la imagen Linux.",e);}}
 private void must(List<String> args,byte[] input,int seconds){var r=command(args,input,seconds,65536);if(r.code()!=0)throw new Failure("No se pudo preparar el laboratorio Linux. El profesor debe revisar el entorno. "+safe(r.error()));}
 private static String safe(String message){return message.replaceAll("[\\p{Cntrl}&&[^\\n\\t]]","").strip().substring(0,Math.min(600,message.replaceAll("[\\p{Cntrl}&&[^\\n\\t]]","").strip().length()));}
 private synchronized void sweep(){if(swept)return;ClassroomRuntime.prepareLabs(engine,namespace);var info=command(List.of("info","--format","{{.Host.Security.Rootless}}"),null,10,1024);if(info.code()!=0||!new String(info.output(),StandardCharsets.UTF_8).trim().equals("true"))throw new Failure("Los laboratorios requieren Podman rootless.");var r=command(List.of("ps","-a","--filter","label=es.aula.linux="+namespace,"--format","{{.Names}}"),null,10,16384);if(r.code()!=0)throw new Failure("No se pudieron comprobar los laboratorios anteriores.");for(String id:new String(r.output(),StandardCharsets.UTF_8).split("\\R"))if(id.matches("exam-linux-"+namespace+"-[a-f0-9]{32}")){must(List.of("rm","-f","--ignore",id),null,10);ClassroomRuntime.releaseLinux(id);}swept=true;}
 private List<LinuxArchives.Item> saved(String delivery,String task)throws IOException{if(practice.getAsBoolean())return null;Path p=deliveries.resolve(delivery+".linux.zip");return Files.exists(p)?LinuxArchives.task(Files.readAllBytes(p),task):null;}
 private void initialize(Lab l,boolean original,byte[] initial)throws IOException{
  if(l.closed)throw new JavaWorkspaces.Gone();
  List<LinuxArchives.Item> seed=original?null:saved(l.delivery,l.task);if(seed==null)seed=LinuxArchives.initial(initial);
  must(List.of("run","-d","--pull=never","--name",l.name,"--label","es.aula.linux="+namespace,"--network=none","--log-driver=none","--read-only","--cap-drop=ALL","--security-opt=no-new-privileges","--memory="+memory+"m","--memory-swap="+memory+"m","--cpus=0.5","--pids-limit=48","--ulimit","nofile=256:256","--ulimit","fsize=16777216:16777216","--user","1001:1001","--workdir","/","--tmpfs","/home:rw,nosuid,nodev,size=32m,mode=1777","--tmpfs","/tmp:rw,nosuid,nodev,noexec,size=8m,mode=1777",image),null,20);
  try{
   must(List.of("exec",l.name,"/bin/sh","-c","mkdir -p /home/alumno && chmod 700 /home/alumno && mkdir -p /home/alumno/trabajo"),null,5);
   must(List.of("exec","-i",l.name,"tar","--extract","--file=-","--directory=/home/alumno/trabajo","--no-same-owner","--same-permissions"),LinuxArchives.tar(seed),10);l.initialized=true;
  }catch(RuntimeException|IOException e){command(List.of("rm","-f","--ignore",l.name),null,10,8192);throw e;}
 }
 private void open(Lab l)throws IOException{
  if(l.terminal!=null&&l.terminal.isAlive())return;
  l.output.clear();l.input=new ArrayBlockingQueue<>(16);l.sequence=0;l.token=UUID.randomUUID().toString();try{l.terminal=engine.start(List.of("exec","-i","--env","TERM=xterm-256color",l.name,"python3","-I","-B","/opt/terminal.py"));}catch(IOException e){throw new Failure("No se pudo abrir el terminal Linux. El profesor debe revisar Podman y reiniciar la aplicación si se ha actualizado Java.",e);}Process process=l.terminal;BlockingQueue<byte[]> queue=l.input;
  LinuxEngine.IO.submit(()->{try(var in=process.getInputStream()){byte[] b=new byte[8192];int n;while((n=in.read(b))!=-1)l.output.write(b,n);}catch(IOException ignored){}return null;});
  LinuxEngine.IO.submit(()->{try(var in=process.getErrorStream()){byte[] b=new byte[2048];int n;while((n=in.read(b))!=-1)l.output.write(b,n);}catch(IOException ignored){}return null;});
  LinuxEngine.IO.submit(()->{try(var out=process.getOutputStream()){while(process.isAlive()&&!l.closed){byte[] b=queue.poll(1,TimeUnit.SECONDS);if(b!=null){out.write(b);out.flush();}}}catch(IOException ignored){}catch(InterruptedException e){Thread.currentThread().interrupt();}return null;});
 }
 public Screen start(String permit,String task)throws IOException{
  authorized(permit,task);byte[] initial=tasks.linuxInitial(task);String delivery=studentDelivery(permit);sweep();Lab l=lab(permit,task,delivery);
  try{Screen result;synchronized(l){if(l.closed)throw new JavaWorkspaces.Gone();if(!l.initialized)initialize(l,false,initial);if(l.closed)throw new JavaWorkspaces.Gone();open(l);result=l.output.screen(l,0);}if(!admissions.isActive(permit)){remove(permit);throw new JavaWorkspaces.Gone();}return result;}
  catch(IOException|RuntimeException e){if(!l.initialized||l.closed){labs.remove(permit+"/"+task,l);l.closed=true;cleanup.execute(()->commandQuiet(List.of("rm","-f","--ignore",l.name)));}throw e;}
 }
 public Screen screen(String permit,String task,String token,long after){authorized(permit,task);Lab l=labs.get(permit+"/"+task);if(l==null)throw new Failure("Abre el terminal para comenzar.");synchronized(l){if(l.closed)throw new JavaWorkspaces.Gone();return l.output.screen(l,l.token.equals(token)?after:0);}}
 public long input(String permit,String task,String token,long sequence,String data,Integer rows,Integer cols){
  authorized(permit,task);Lab l=labs.get(permit+"/"+task);if(l==null)throw new Failure("Abre el terminal para comenzar.");synchronized(l){
   if(l.closed)throw new JavaWorkspaces.Gone();if(!l.token.equals(token)||l.terminal==null||!l.terminal.isAlive())throw new Failure("El terminal ha cambiado o se ha cerrado. Vuelve a abrirlo.");
   if(sequence==l.sequence)return sequence;if(sequence!=l.sequence+1)throw new Failure("Entrada desordenada. Vuelve a conectar el terminal.");
   String line;
   if(data!=null){byte[] bytes;try{bytes=Base64.getDecoder().decode(data);}catch(IllegalArgumentException e){throw new IllegalArgumentException("Entrada no válida.");}if(bytes.length>8192)throw new IllegalArgumentException("Máximo 8 KiB por entrada.");line="{\"data\":\""+Base64.getEncoder().encodeToString(bytes)+"\"}\n";}
   else{if(rows==null||cols==null||rows<5||rows>100||cols<20||cols>300)throw new IllegalArgumentException("Tamaño de terminal no válido.");line="{\"rows\":"+rows+",\"cols\":"+cols+"}\n";}
   if(!l.input.offer(line.getBytes(StandardCharsets.UTF_8)))throw new Failure("El terminal está ocupado. Espera unos segundos y vuelve a conectar.");return l.sequence=sequence;
  }
 }
 public void reset(String permit,String task,boolean restore)throws IOException{
  authorized(permit,task);if(restore&&practice.getAsBoolean())throw new IllegalArgumentException("La recuperación de entregas no está disponible en modo Práctica.");byte[] initial=tasks.linuxInitial(task);String delivery=studentDelivery(permit);sweep();if(restore&&saved(delivery,task)==null)throw new IllegalArgumentException("La última entrega no contiene archivos de esta tarea Linux.");Lab old=labs.get(permit+"/"+task);if(old!=null){synchronized(old){old.closed=true;if(old.terminal!=null)old.terminal.destroyForcibly();try{must(List.of("rm","-f",old.name),null,10);}catch(RuntimeException e){old.closed=false;throw e;}labs.remove(permit+"/"+task,old);ClassroomRuntime.releaseLinux(old.name);}}
  Lab next=lab(permit,task,delivery);synchronized(next){try{if(restore&&saved(next.delivery,task)==null)throw new IllegalArgumentException("La última entrega no contiene archivos de esta tarea Linux.");initialize(next,!restore,initial);if(next.closed)throw new JavaWorkspaces.Gone();open(next);}catch(IOException|RuntimeException e){next.closed=true;labs.remove(permit+"/"+task,next);cleanup.execute(()->commandQuiet(List.of("rm","-f","--ignore",next.name)));throw e;}}if(!admissions.isActive(permit)){remove(permit);throw new JavaWorkspaces.Gone();}
 }
 public Bundle snapshot(String permit,List<TaskCatalog.Task> selected,boolean bestEffort)throws IOException{
  var rows=new LinkedHashMap<String,List<LinuxArchives.Item>>();StringBuilder warning=new StringBuilder();var student=admissions.active(permit);if(student==null)throw new JavaWorkspaces.Gone();String delivery=deliveryId(student.name());
  for(var t:selected)if(t.type().equals("linux")){
   Lab l=labs.get(permit+"/"+t.id());
   try{List<LinuxArchives.Item> items;
    if(l==null){items=saved(delivery,t.id());if(items==null)items=LinuxArchives.initial(tasks.linuxInitial(t.id()));}
    else synchronized(l){if(l.closed||!l.initialized)throw new Failure("El laboratorio no está disponible.");var r=command(List.of("exec",l.name,"python3","-I","-B","/opt/archive.py"),null,15,14*1024*1024);if(r.code()!=0)throw new Failure("No se pudieron recoger los archivos de «"+t.name()+"»: "+safe(r.error()));items=LinuxArchives.fromTar(r.output());}
    rows.put(t.id(),items);
   }catch(IOException|RuntimeException e){if(!bestEffort)throw e;warning.append("\nLinux · ").append(t.name()).append(": no se pudieron recoger los archivos al caducar. Se conserva la copia de su último envío, si existe.\n");try{var previous=saved(delivery,t.id());if(previous!=null)rows.put(t.id(),previous);}catch(IOException|RuntimeException recovery){warning.append("La copia anterior tampoco pudo recuperarse.\n");}org.slf4j.LoggerFactory.getLogger(getClass()).error("No se pudo recoger un laboratorio al caducar la sesión",e);}
  }
  try{return new Bundle(rows.isEmpty()?null:LinuxArchives.zip(rows,selected.stream().collect(java.util.stream.Collectors.toMap(TaskCatalog.Task::id,TaskCatalog.Task::name))),warning.toString());}catch(IllegalArgumentException e){if(!bestEffort)throw e;Path p=deliveries.resolve(delivery+".linux.zip");return new Bundle(Files.exists(p)?Files.readAllBytes(p):null,warning+"\nLinux: se superó el límite total. Se conserva el ZIP del último envío.\n");}
 }
 private void commandQuiet(List<String> args){try{var result=engine.exec(args,null,15,8192);if(result.code()==0&&args.size()>=3&&args.get(0).equals("rm"))ClassroomRuntime.releaseLinux(args.get(args.size()-1));}catch(Exception e){org.slf4j.LoggerFactory.getLogger(getClass()).warn("No se pudo limpiar un laboratorio; se revisará en el próximo arranque.",e);}}
 private void remove(String permit){for(var entry:List.copyOf(labs.entrySet()))if(entry.getValue().permit.equals(permit)){Lab l=entry.getValue();l.closed=true;if(l.terminal!=null)l.terminal.destroyForcibly();labs.remove(entry.getKey(),l);cleanup.execute(()->commandQuiet(List.of("rm","-f","--ignore",l.name)));}}
 @PreDestroy public void close(){for(var l:List.copyOf(labs.values()))remove(l.permit);cleanup.shutdown();try{cleanup.awaitTermination(40,TimeUnit.SECONDS);}catch(InterruptedException e){Thread.currentThread().interrupt();}}
}
