package es.aula.examen;
import java.util.*;import java.util.function.*;import java.util.concurrent.TimeUnit;

/** In-memory scheduling only. No threads, Podman calls, session locks or filesystem I/O. */
class SpringTurns {
 enum Phase {STOPPED,QUEUED,STARTING,RUNNING,CLOSING,FAILED}
 record View(Phase phase,int position,long minimumSeconds,long maximumSeconds,String reason){}
 record Action(String id,boolean launch){}
 private static class Ticket {final String id,owner;Phase phase=Phase.STOPPED;boolean reserved,starting,closingWork;long firstReady=-1,order,retryAt;String reason="";Ticket(String id,String owner){this.id=id;this.owner=owner;}}
 private final Map<String,Ticket> tickets=new LinkedHashMap<>();private final Supplier<SpringExecutionSettings.Policy> policy;private final LongSupplier clock;private long nextOrder;
 SpringTurns(Supplier<SpringExecutionSettings.Policy> policy){this(policy,System::nanoTime);}
 SpringTurns(Supplier<SpringExecutionSettings.Policy> policy,LongSupplier clock){this.policy=policy;this.clock=clock;}
 synchronized boolean request(String id,String owner){
  Ticket old=tickets.get(id);if(old!=null&&(old.phase==Phase.QUEUED||old.phase==Phase.STARTING))return false;
  if(old!=null&&old.phase==Phase.CLOSING)throw new SpringLabs.Failure("La instancia se está cerrando. Espera unos segundos antes de solicitar otro turno.");
  if(tickets.values().stream().anyMatch(t->t.owner.equals(owner)&&!t.id.equals(id)&&(t.phase==Phase.QUEUED||t.phase==Phase.STARTING)))throw new SpringLabs.Failure("Ya tienes una solicitud Spring pendiente. Espera a que termine o cancélala antes de pedir otra.");
  Ticket t=old==null?new Ticket(id,owner):old;
  if(!t.reserved)t.firstReady=-1; // Explicit new admission; restarting a live slot retains the guarantee.
  t.phase=Phase.QUEUED;t.order=++nextOrder;t.reason="";tickets.put(id,t);return true;
 }
 private void close(Ticket t,String reason){if(t.phase==Phase.CLOSING)return;t.phase=Phase.CLOSING;t.reason=reason;t.closingWork=false;t.retryAt=clock.getAsLong();}
 synchronized void stop(String id,String reason){Ticket t=tickets.get(id);if(t==null)return;if(t.phase==Phase.CLOSING)return;if(!t.reserved&&!t.starting){t.phase=Phase.STOPPED;t.reason=reason;}else close(t,reason);}
 synchronized void fail(String id){Ticket t=tickets.get(id);if(t!=null)close(t,"failed");}
 synchronized void ready(String id){Ticket t=tickets.get(id);if(t!=null&&t.phase==Phase.STARTING){t.phase=Phase.RUNNING;if(t.firstReady==-1)t.firstReady=clock.getAsLong();}}
 synchronized void startFinished(String id){Ticket t=tickets.get(id);if(t!=null)t.starting=false;}
 synchronized void closed(String id){Ticket t=tickets.get(id);if(t==null||t.phase!=Phase.CLOSING||t.starting)return;t.reserved=false;t.closingWork=false;t.starting=false;t.phase=t.reason.equals("failed")?Phase.FAILED:Phase.STOPPED;}
 synchronized boolean startActive(String id){Ticket t=tickets.get(id);return t!=null&&t.starting;}
 synchronized void deferClose(String id){Ticket t=tickets.get(id);if(t!=null&&t.phase==Phase.CLOSING){t.closingWork=false;t.retryAt=clock.getAsLong();}}
 synchronized void cleanupFailed(String id){Ticket t=tickets.get(id);if(t!=null&&t.phase==Phase.CLOSING){t.closingWork=false;t.retryAt=clock.getAsLong()+TimeUnit.SECONDS.toNanos(10);}}
 synchronized void forget(String id){Ticket t=tickets.get(id);if(t!=null&&!t.reserved&&!t.starting)tickets.remove(id);}
 private static long seconds(long duration){return Math.max(0,(duration+999999999L)/1000000000L);}
 synchronized View view(String id){Ticket t=tickets.get(id);if(t==null)return new View(Phase.STOPPED,0,-1,-1,"");var p=policy.get();int position=t.phase==Phase.QUEUED?(int)tickets.values().stream().filter(x->x.phase==Phase.QUEUED&&x.order<=t.order).count():0;long elapsed=t.firstReady==-1?0:Math.max(0,clock.getAsLong()-t.firstReady);return new View(t.phase,position,t.firstReady==-1?-1:seconds(TimeUnit.MINUTES.toNanos(p.minMinutes())-elapsed),t.firstReady==-1||p.maxMinutes()==0?-1:seconds(TimeUnit.MINUTES.toNanos(p.maxMinutes())-elapsed),t.reason);}
 synchronized List<Action> plan(){
  var p=policy.get();long now=clock.getAsLong();List<Action> result=new ArrayList<>();
  if(p.maxMinutes()>0)for(var t:tickets.values())if(t.reserved&&t.firstReady!=-1&&t.phase!=Phase.CLOSING&&now-t.firstReady>=TimeUnit.MINUTES.toNanos(p.maxMinutes()))close(t,"maximum");
  long starting=tickets.values().stream().filter(t->t.starting).count();long reserved=tickets.values().stream().filter(t->t.reserved).count();
  while(starting<p.startTurns()){
   var next=tickets.values().stream().filter(t->t.phase==Phase.QUEUED).min(Comparator.comparingLong(t->t.order)).orElse(null);if(next==null)break;
   if(!next.reserved&&reserved>=p.maxInstances()){
    long effective=tickets.values().stream().filter(t->t.reserved&&t.phase!=Phase.CLOSING).count();
    if(effective>=p.maxInstances()){
     var victim=tickets.values().stream().filter(t->t.reserved&&(t.phase==Phase.RUNNING||t.phase==Phase.QUEUED)&&t.firstReady!=-1&&now-t.firstReady>=TimeUnit.MINUTES.toNanos(p.minMinutes())).min(Comparator.comparingLong(t->t.firstReady)).orElse(null);
     if(victim!=null)close(victim,"rotation");
    }
    // A restart already owns its instance; it may use an otherwise idle start turn
    // while an earlier fresh request is waiting for an instance to become free.
    next=tickets.values().stream().filter(t->t.phase==Phase.QUEUED&&t.reserved).min(Comparator.comparingLong(t->t.order)).orElse(null);
    if(next==null)break; // Closing containers retain reservations until rm succeeds.
   }
   next.phase=Phase.STARTING;next.starting=true;if(!next.reserved){next.reserved=true;reserved++;}starting++;result.add(new Action(next.id,true));
  }
  for(var t:tickets.values())if(t.phase==Phase.CLOSING&&!t.closingWork&&now>=t.retryAt){t.closingWork=true;result.add(new Action(t.id,false));}
  return List.copyOf(result);
 }
}
