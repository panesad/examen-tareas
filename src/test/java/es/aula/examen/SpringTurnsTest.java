package es.aula.examen;
import org.junit.jupiter.api.*;import static org.junit.jupiter.api.Assertions.*;import java.util.*;import java.util.concurrent.TimeUnit;import java.util.concurrent.atomic.*;
class SpringTurnsTest {
 AtomicLong clock=new AtomicLong();SpringExecutionSettings settings=new SpringExecutionSettings(new SpringExecutionSettings.Policy(2,2,3,0));SpringTurns queue=new SpringTurns(settings::get,clock::get);
 void minutes(long n){clock.addAndGet(TimeUnit.MINUTES.toNanos(n));}
 void ready(String id){queue.ready(id);queue.startFinished(id);}
 @Test void fiveStudentsTenSlotsAndUnlimitedNeverRotateWithoutWaiters()throws Exception{
  settings.save(new SpringExecutionSettings.Policy(10,2,3,0));for(int n=0;n<5;n++)queue.request("s"+n,"p"+n);
  assertEquals(2,queue.plan().size());assertTrue(queue.plan().isEmpty());ready("s0");ready("s1");assertEquals(2,queue.plan().size());ready("s2");ready("s3");assertEquals(1,queue.plan().size());ready("s4");minutes(10000);
  for(int n=0;n<500;n++)assertTrue(queue.plan().isEmpty());for(int n=0;n<5;n++)assertEquals(SpringTurns.Phase.RUNNING,queue.view("s"+n).phase());
 }
 @Test void oldestEligibleRotatesOnlyAfterMinimumAndConfirmedRemoval(){
  queue.request("a","Ana");assertEquals(List.of(new SpringTurns.Action("a",true)),queue.plan());ready("a");minutes(1);queue.request("b","Luis");queue.plan();ready("b");queue.request("c","Eva");assertEquals(1,queue.view("c").position());assertTrue(queue.plan().isEmpty());minutes(2);
  assertEquals(List.of(new SpringTurns.Action("a",false)),queue.plan());assertEquals(SpringTurns.Phase.CLOSING,queue.view("a").phase());assertTrue(queue.plan().isEmpty());assertEquals(SpringTurns.Phase.QUEUED,queue.view("c").phase());queue.closed("a");assertEquals(List.of(new SpringTurns.Action("c",true)),queue.plan());assertEquals("rotation",queue.view("a").reason());
 }
 @Test void maximumClosesWithoutQueueAndZeroDisablesIt()throws Exception{
  settings.save(new SpringExecutionSettings.Policy(2,2,3,5));queue.request("a","Ana");queue.plan();minutes(20);assertTrue(queue.plan().isEmpty()); // Startup time does not count.
  ready("a");assertEquals(180,queue.view("a").minimumSeconds());minutes(4);assertTrue(queue.plan().isEmpty());assertEquals(60,queue.view("a").maximumSeconds());minutes(1);assertEquals(List.of(new SpringTurns.Action("a",false)),queue.plan());assertEquals("maximum",queue.view("a").reason());
 }
 @Test void restartRetainsGuaranteeAndDoesNotDeadlockBehindAWaitingFreshRequest()throws Exception{
  settings.save(new SpringExecutionSettings.Policy(1,1,3,0));queue.request("a","Ana");queue.plan();ready("a");minutes(1);queue.request("b","Luis");queue.request("a","Ana");assertEquals(List.of(new SpringTurns.Action("a",true)),queue.plan());ready("a");assertEquals(120,queue.view("a").minimumSeconds());minutes(2);assertEquals(List.of(new SpringTurns.Action("a",false)),queue.plan());queue.closed("a");assertEquals(List.of(new SpringTurns.Action("b",true)),queue.plan());
 }
 @Test void onePendingPerStudentCancellationFifoAndFailuresReleaseSlots()throws Exception{
  settings.save(new SpringExecutionSettings.Policy(1,1,3,0));queue.request("a","Ana");queue.plan();queue.request("b","Luis");assertFalse(queue.request("b","Luis"));assertThrows(SpringLabs.Failure.class,()->queue.request("other","Luis"));queue.request("c","Eva");assertEquals(2,queue.view("c").position());queue.stop("b","cancel");assertEquals(SpringTurns.Phase.STOPPED,queue.view("b").phase());assertEquals(1,queue.view("c").position());queue.fail("a");queue.startFinished("a");assertEquals(List.of(new SpringTurns.Action("a",false)),queue.plan());queue.cleanupFailed("a");assertTrue(queue.plan().isEmpty());clock.addAndGet(TimeUnit.SECONDS.toNanos(10));assertEquals(List.of(new SpringTurns.Action("a",false)),queue.plan());queue.closed("a");assertEquals(SpringTurns.Phase.FAILED,queue.view("a").phase());assertEquals(List.of(new SpringTurns.Action("c",true)),queue.plan());
 }
 @Test void reducingStartupLimitDoesNotKillCurrentStartsAndNewTurnsWait()throws Exception{
  queue.request("a","Ana");queue.request("b","Luis");assertEquals(2,queue.plan().size());settings.save(new SpringExecutionSettings.Policy(3,1,3,0));queue.request("c","Eva");assertTrue(queue.plan().isEmpty());ready("a");assertTrue(queue.plan().isEmpty());ready("b");assertEquals(List.of(new SpringTurns.Action("c",true)),queue.plan());
 }

 @Test void cancelledStartKeepsItsReservationUntilItsWorkerAcknowledgesCancellation()throws Exception{
  settings.save(new SpringExecutionSettings.Policy(1,1,3,0));queue.request("a","Ana");queue.plan();queue.stop("a","manual");queue.request("b","Luis");assertTrue(queue.startActive("a"));assertEquals(List.of(new SpringTurns.Action("a",false)),queue.plan());queue.closed("a");assertEquals(SpringTurns.Phase.CLOSING,queue.view("a").phase());assertThrows(SpringLabs.Failure.class,()->queue.request("a","Ana"));queue.deferClose("a");queue.startFinished("a");assertEquals(List.of(new SpringTurns.Action("a",false)),queue.plan());queue.closed("a");assertEquals(List.of(new SpringTurns.Action("b",true)),queue.plan());
 }
}
