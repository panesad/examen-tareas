package es.aula.examen;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.io.TempDir;
import java.nio.file.Path;
import java.util.Map;
import java.util.concurrent.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.mock;

class ExecutionJobsTest {
 @TempDir Path dir;
 private ExecutionJobs jobs;
 private ExecutionSettings settings;
 @BeforeEach void setup()throws Exception{
  settings=new ExecutionSettings(new ObjectMapper(),dir.resolve("execution.json").toString());
  settings.save(new ExecutionSettings.Policy("both",1,5,120,2));
  jobs=new ExecutionJobs(mock(Admissions.class),settings);
 }
 @AfterEach void close(){jobs.close();}
 private static Runner.JavaRun result(){return new Runner.JavaRun(new Runner.Result("",0,false,false),Map.of(),"");}
 private static void until(java.util.function.BooleanSupplier condition)throws Exception{
  long deadline=System.nanoTime()+TimeUnit.SECONDS.toNanos(3);
  while(!condition.getAsBoolean()&&System.nanoTime()<deadline)Thread.sleep(5);
  assertTrue(condition.getAsBoolean(),"No llegó al estado esperado");
 }
 @Test void readingReleasesTurnAndResumingJoinsSameQueue()throws Exception{
  var received=new CompletableFuture<String>();
  var interactive=jobs.start("ana","t","interactive",job->{
   byte[] marker={30,65,31};
   var protocol=new Runner.InputProtocol(marker,job);
   protocol.accept(new byte[]{'A',':',30},3);
   protocol.accept(new byte[]{65,31},2);
   String line;
   while((line=job.takeLine())==null){job.check();Thread.sleep(5);}
   received.complete(line);return result();
  },out->{});
  until(()->interactive.view().state().equals("waiting"));
  assertEquals("A:",interactive.view().output());
  var finishBatch=new CountDownLatch(1);
  var batch=jobs.start("bea","t","batch",job->{
   try{while(!finishBatch.await(5,TimeUnit.MILLISECONDS))job.check();return result();}
   finally{finishBatch.countDown();}
  },out->{});
  until(()->batch.view().state().equals("running"));
  assertThrows(IllegalArgumentException.class,()->jobs.owned("bea",interactive.id));
  assertThrows(IllegalArgumentException.class,()->interactive.submit(0,"incorrecto"));
  interactive.submit(interactive.view().prompt(),"18");
  assertEquals("queued",interactive.view().state());
  assertFalse(received.isDone());
  finishBatch.countDown();
  assertEquals("18",received.get(3,TimeUnit.SECONDS));
  until(()->interactive.view().state().equals("done"));
  assertEquals("A:> 18\n",interactive.view().output());
 }
 @Test void stopCancelsQueuedRunningAndWaitingWorkWithoutCommitting()throws Exception{
  var committed=new java.util.concurrent.atomic.AtomicInteger();
  var running=jobs.start("a","t","batch",job->{while(true){job.check();Thread.sleep(5);}},out->committed.incrementAndGet());
  var queued=jobs.start("b","t","batch",job->{throw new AssertionError("Un trabajo cancelado no debe arrancar");},out->committed.incrementAndGet());
  queued.stop();
  until(()->queued.view().state().equals("done"));
  running.stop();
  until(()->running.view().state().equals("done"));
  var waiting=jobs.start("c","t","interactive",job->{job.requestLine();while(true){job.check();Thread.sleep(5);}},out->committed.incrementAndGet());
  until(()->waiting.view().state().equals("waiting"));
  waiting.stop();
  until(()->waiting.view().state().equals("done"));
  assertEquals(0,committed.get());
  assertEquals("Ejecución detenida.",queued.view().message());
  assertEquals("Ejecución detenida.",running.view().message());
  assertEquals("Ejecución detenida.",waiting.view().message());
 }
 @Test void policyIsPersistedAndOnlyNewExecutionsSeeNewModeAndTimeout()throws Exception{
  var j=jobs.start("a","t","interactive",job->{job.requestLine();while(job.takeLine()==null){job.check();Thread.sleep(5);}return result();},out->{});
  until(()->j.view().state().equals("waiting"));
  var next=new ExecutionSettings.Policy("batch",2,30,90,1);
  settings.save(next);jobs.policyChanged();
  assertEquals(next,new ExecutionSettings(new ObjectMapper(),dir.resolve("execution.json").toString()).get());
  assertThrows(IllegalArgumentException.class,()->jobs.start("b","t","interactive",job->result(),out->{}));
  assertEquals(5,j.policy.runSeconds());
  j.submit(j.view().prompt(),"");until(()->j.view().state().equals("done"));
 }
 @Test void runnerStreamsPartialPromptsAndCleansUpOnCancel()throws Exception{
  var executable=dir.resolve("podman");
  var removed=dir.resolve("removed");
  java.nio.file.Files.writeString(executable,"""
   #!/bin/sh
   case "$1" in
     run) printf 'container\n' ;;
     exec)
       [ "$2" = "-i" ] && [ "$5" = interactive ] || exit 5
       printf 'Edad:'
       printf '\\036EXAM:%%s\\037' "$6"
       IFS= read -r age || exit 8
       printf 'Recibido %%s. Otro: ' "$age"
       printf '\\036EXAM:%%s\\037' "$6"
       IFS= read -r ignored
       ;;
     rm) : > "%s" ;;
     *) exit 6 ;;
   esac
   """.formatted(removed).stripLeading());
  assertTrue(executable.toFile().setExecutable(true));
  var runner=new Runner(executable.toString(),"java-image","python-image");
  var w=new JavaWorkspaces.Workspace(Map.of());
  var j=jobs.start("a","t","interactive",job->runner.runJob("python",null,"print(1)","",w,job),out->fail("No debe conservar archivos al detener"));
  until(()->j.view().state().equals("waiting"));
  assertEquals("Edad:",j.view().output());
  j.submit(j.view().prompt(),"-2");
  until(()->j.view().state().equals("waiting")&&j.view().prompt()==2);
  assertTrue(j.view().output().contains("Recibido -2. Otro: "));
  j.stop();until(()->j.view().state().equals("done"));
  assertTrue(java.nio.file.Files.exists(removed));
  assertEquals("Ejecución detenida.",j.view().message());
 }
 @Test void timeWithTurnAccumulatesAndTimeWaitingDoesNot()throws Exception{
  settings.save(new ExecutionSettings.Policy("both",1,1,120,2));
  var read=new CountDownLatch(1);
  var j=jobs.start("a","t","interactive",job->{
   Thread.sleep(300);job.requestLine();
   while(job.takeLine()==null){job.check();Thread.sleep(5);}
   job.check();read.countDown();
   while(true){job.check();Thread.sleep(5);}
  },out->{});
  until(()->j.view().state().equals("waiting"));
  Thread.sleep(1050);
  assertEquals("waiting",j.view().state());
  j.submit(j.view().prompt(),"1");
  assertTrue(read.await(500,TimeUnit.MILLISECONDS));
  until(()->j.view().state().equals("done"));
  assertTrue(j.view().message().contains("Tiempo máximo de ejecución"));
 }
}
