package es.aula.examen;

import org.springframework.stereotype.Service;
import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.concurrent.*;
import java.util.function.Consumer;

@Service
public class ExecutionJobs {
 public record View(String id,String taskId,String mode,String state,String output,long prompt,Integer exitCode,boolean truncated,String message,String fileWarning){}
 public interface Work { Runner.JavaRun run(Job job)throws Exception; }
 public static class Halt extends RuntimeException { Halt(String message){super(message);} }
 private final ExecutionSettings settings;
 private final Map<String,Job> owners=new HashMap<>();
 private final Deque<Job> queue=new ArrayDeque<>();
 private final ExecutorService workers=Executors.newCachedThreadPool();
 private int open,interactive,running;
 private boolean closed;
 public ExecutionJobs(Admissions admissions,ExecutionSettings settings){this.settings=settings;admissions.onRemoval(this::removeOwner);}
 public synchronized Job start(String owner,String taskId,String mode,Work work,Consumer<Map<String,byte[]>> commit){
  var policy=settings.get();
  if(mode==null||!policy.allows(mode))throw new IllegalArgumentException("Ese modo de ejecución no está permitido.");
  var old=owners.get(owner);
  if(closed||open>=30||(old!=null&&!old.done)||("interactive".equals(mode)&&interactive>=policy.interactiveLimit()))throw new Runner.Busy();
  var job=new Job(taskId,mode,policy);
  if(!ClassroomRuntime.openJob(job,job.interactive))throw new Runner.Busy();
  owners.put(owner,job);open++;if(job.interactive)interactive++;
  enqueue(job);
  workers.execute(()->run(job,work,commit));
  return job;
 }
 private void run(Job j,Work work,Consumer<Map<String,byte[]>> commit){
  try{
   synchronized(this){while(!j.slot){dispatch();j.check();wait(100);}j.check();}
   var result=work.run(j);
   j.check();
   if(!result.result().timedOut())commit.accept(result.files());
   synchronized(this){j.exitCode=result.result().exitCode();j.truncated|=result.result().truncated();j.message=j.stopped!=null?j.stopped:result.result().timedOut()?"Tiempo máximo de ejecución superado.":"Proceso terminado. Código de salida: "+j.exitCode+".";j.warning=result.fileWarning();}
  }catch(Halt e){synchronized(this){j.message=e.getMessage();}}
  catch(InterruptedException e){Thread.currentThread().interrupt();synchronized(this){j.message="Ejecución detenida.";}}
  catch(TaskSql.Unavailable e){synchronized(this){j.message=e.getMessage();}}
  catch(TaskSql.Busy e){synchronized(this){j.message="La base de datos está ocupada. Reintenta en unos segundos.";}}
  catch(Exception e){synchronized(this){j.message="No se pudo ejecutar el programa. Comprueba el entorno de ejecución.";}}
  finally{synchronized(this){queue.remove(j);release(j);j.done=true;ClassroomRuntime.closeJob(j);open--;if(j.interactive)interactive--;dispatch();notifyAll();}}
 }
 private void enqueue(Job j){j.queuedAt=System.nanoTime();queue.addLast(j);dispatch();}
 private void dispatch(){
  while(!queue.isEmpty()&&running<settings.get().turns()){
   var j=queue.removeFirst();if(j.stopped!=null)continue;
   if(System.nanoTime()-j.queuedAt>=TimeUnit.SECONDS.toNanos(90)){j.stopped="Tiempo máximo en cola superado.";continue;}
   if(!ClassroomRuntime.turn(j)){queue.addFirst(j);break;}
   j.slot=true;j.slotAt=System.nanoTime();running++;
  }
  notifyAll();
 }
 public synchronized int classroomResources(){return open;}
 public synchronized void policyChanged(){dispatch();}
 private void release(Job j){if(j.slot){j.used+=System.nanoTime()-j.slotAt;j.slot=false;running--;ClassroomRuntime.releaseTurn(j);}}
 public synchronized Job owned(String owner,String id){var job=owners.get(owner);if(job==null||!job.id.equals(id))throw new IllegalArgumentException("Ejecución no encontrada.");return job;}
 public synchronized Object current(String owner){var j=owners.get(owner);return j==null||j.done?Map.of():j.view();}
 private synchronized void removeOwner(String owner){var j=owners.remove(owner);if(j!=null)j.stop();}
 @jakarta.annotation.PreDestroy public void close(){
  synchronized(this){closed=true;for(var j:owners.values())j.stop();workers.shutdown();}
  try{if(!workers.awaitTermination(8,TimeUnit.SECONDS))workers.shutdownNow();}
  catch(InterruptedException e){workers.shutdownNow();Thread.currentThread().interrupt();}
 }
 public final class Job {
  final String id=UUID.randomUUID().toString();
  final String taskId,mode;
  final boolean interactive;
  final ExecutionSettings.Policy policy;
  final long created=System.nanoTime();
  private final ByteArrayOutputStream output=new ByteArrayOutputStream();
  private boolean slot,waiting,done,truncated,collecting;
  private long slotAt,queuedAt,waitAt,used,prompt;
  private int inputBytes;
  private String line,stopped,message="",warning="";
  private Integer exitCode;
  Job(String taskId,String mode,ExecutionSettings.Policy policy){this.taskId=taskId;this.mode=mode;interactive=mode.equals("interactive");this.policy=policy;}
  public View view(){synchronized(ExecutionJobs.this){
   return new View(id,taskId,mode,done?"done":stopped!=null?"stopping":waiting?"waiting":slot?"running":"queued",output.toString(StandardCharsets.UTF_8),prompt,exitCode,truncated,message,warning);
  }}
  public void append(byte[] b,int off,int len){synchronized(ExecutionJobs.this){int room=65536-output.size();output.write(b,off,Math.min(room,len));truncated|=len>room;}}
  public void stop(){synchronized(ExecutionJobs.this){if(done)return;stopped="Ejecución detenida.";queue.remove(this);ClassroomRuntime.releaseTurn(this);dispatch();}}
  public void check(){synchronized(ExecutionJobs.this){
   if(stopped!=null)throw new Halt(stopped);
   long now=System.nanoTime();
   if(now-created>=TimeUnit.MINUTES.toNanos(15))throw new Halt("Tiempo total de la ejecución superado.");
   if(waiting&&now-waitAt>=TimeUnit.SECONDS.toNanos(policy.inputSeconds()))throw new Halt("Tiempo de espera de entrada superado.");
   if(!slot&&!waiting&&now-queuedAt>=TimeUnit.SECONDS.toNanos(90))throw new Halt("Tiempo máximo en cola superado.");
   if(slot&&!collecting&&used+now-slotAt>=TimeUnit.SECONDS.toNanos(policy.runSeconds()))throw new Halt("Tiempo máximo de ejecución superado.");
  }}
  public void requestLine(){synchronized(ExecutionJobs.this){
   if(!interactive||!slot||done||stopped!=null||line!=null||collecting)return;
   long now=System.nanoTime();
   if(used+now-slotAt>=TimeUnit.SECONDS.toNanos(policy.runSeconds())){stopped="Tiempo máximo de ejecución superado.";return;}
   waiting=true;waitAt=now;prompt++;release(this);dispatch();
  }}
  public void submit(long expected,String value){synchronized(ExecutionJobs.this){
   if(!waiting||prompt!=expected||stopped!=null||done||System.nanoTime()-waitAt>=TimeUnit.SECONDS.toNanos(policy.inputSeconds()))throw new IllegalArgumentException("Ya no se espera esa línea.");
   if(value==null||value.length()>16384||value.indexOf('\n')>=0||value.indexOf('\r')>=0)throw new IllegalArgumentException("Envía una única línea.");
   byte[] bytes=(value+"\n").getBytes(StandardCharsets.UTF_8);
   if(inputBytes+bytes.length>65536)throw new IllegalArgumentException("La entrada total supera 64 KiB.");
   inputBytes+=bytes.length;line=value;waiting=false;enqueue(this);
  }}
  public String takeLine(){synchronized(ExecutionJobs.this){
   if(!slot||line==null)return null;
   String value=line;line=null;
   byte[] echo=("> "+value+"\n").getBytes(StandardCharsets.UTF_8);append(echo,0,echo.length);
   return value;
  }}
  public void finishedProgram(){synchronized(ExecutionJobs.this){
   if(stopped!=null)throw new Halt(stopped);
   collecting=true;
  }}
  public View await()throws InterruptedException{synchronized(ExecutionJobs.this){while(!done)ExecutionJobs.this.wait();return view();}}
 }
}
