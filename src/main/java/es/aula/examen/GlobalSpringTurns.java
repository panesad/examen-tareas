package es.aula.examen;
import java.util.*;import java.util.function.*;import java.util.concurrent.TimeUnit;
/** Shared scheduler; local timers execute only the actions belonging to their classroom. */
final class GlobalSpringTurns extends SpringTurns {
 private static final Engine ENGINE=new Engine(System::nanoTime);private final Engine engine;private final String namespace;private final Supplier<SpringExecutionSettings.Policy> local;
 GlobalSpringTurns(String namespace,Supplier<SpringExecutionSettings.Policy> local){this(ENGINE,namespace,local);}
 GlobalSpringTurns(Engine engine,String namespace,Supplier<SpringExecutionSettings.Policy> local){super(local);this.engine=engine;this.namespace=namespace;this.local=local;}
 private String key(String id){return namespace+":"+id;}
 @Override boolean request(String id,String owner){return engine.request(key(id),namespace+":"+owner,local);}
 @Override void stop(String id,String reason){engine.stop(key(id),reason);}
 @Override void fail(String id){engine.fail(key(id));}
 @Override void ready(String id){engine.ready(key(id));}
 @Override void startFinished(String id){engine.startFinished(key(id));}
 @Override void closed(String id){engine.closed(key(id));}
 @Override boolean startActive(String id){return engine.startActive(key(id));}
 @Override void deferClose(String id){engine.deferClose(key(id));}
 @Override void cleanupFailed(String id){engine.cleanupFailed(key(id));}
 @Override void forget(String id){engine.forget(key(id));}
 @Override View view(String id){return engine.view(key(id));}
 @Override List<Action> plan(){return engine.forClass(namespace);}
 static Map<String,Integer> usage(){return ENGINE.usage();}
 static final class Engine {
  Engine(LongSupplier clock){this.clock=clock;}
  private final Map<String,Deque<Action>> pending=new HashMap<>();
  synchronized List<Action> forClass(String namespace){for(var action:plan()){int cut=action.id().indexOf(':');String ns=action.id().substring(0,cut);pending.computeIfAbsent(ns,k->new ArrayDeque<>()).add(new Action(action.id().substring(cut+1),action.launch()));}var actions=pending.remove(namespace);return actions==null?List.of():List.copyOf(actions);}
  synchronized Map<String,Integer> usage(){return Map.of("springRunning",(int)tickets.values().stream().filter(t->t.reserved).count(),"springStarting",(int)tickets.values().stream().filter(t->t.starting).count(),"springQueued",(int)tickets.values().stream().filter(t->t.phase==Phase.QUEUED).count());}
 private static class Ticket {final String id,owner;final Supplier<SpringExecutionSettings.Policy> ownPolicy;Phase phase=Phase.STOPPED;boolean reserved,starting,closingWork;long firstReady=-1,order,retryAt;String reason="";Ticket(String id,String owner,Supplier<SpringExecutionSettings.Policy> policy){this.id=id;this.owner=owner;ownPolicy=policy;}}
 private final Map<String,Ticket> tickets=new LinkedHashMap<>();private final LongSupplier clock;private long nextOrder;
 synchronized boolean request(String id,String owner,Supplier<SpringExecutionSettings.Policy> ownPolicy){
  Ticket old=tickets.get(id);if(old!=null&&(old.phase==Phase.QUEUED||old.phase==Phase.STARTING))return false;
  if(old!=null&&old.phase==Phase.CLOSING)throw new SpringLabs.Failure("La instancia se está cerrando. Espera unos segundos antes de solicitar otro turno.");
  if(tickets.values().stream().anyMatch(t->t.owner.equals(owner)&&!t.id.equals(id)&&(t.phase==Phase.QUEUED||t.phase==Phase.STARTING)))throw new SpringLabs.Failure("Ya tienes una solicitud Spring pendiente. Espera a que termine o cancélala antes de pedir otra.");
  Ticket t=old==null?new Ticket(id,owner,ownPolicy):old;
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
 synchronized View view(String id){Ticket t=tickets.get(id);if(t==null)return new View(Phase.STOPPED,0,-1,-1,"");var p=t.ownPolicy.get();int position=t.phase==Phase.QUEUED?(int)tickets.values().stream().filter(x->x.phase==Phase.QUEUED&&x.order<=t.order).count():0;long elapsed=t.firstReady==-1?0:Math.max(0,clock.getAsLong()-t.firstReady);return new View(t.phase,position,t.firstReady==-1?-1:seconds(TimeUnit.MINUTES.toNanos(t.ownPolicy.get().minMinutes())-elapsed),t.firstReady==-1||p.maxMinutes()==0?-1:seconds(TimeUnit.MINUTES.toNanos(p.maxMinutes())-elapsed),t.reason);}
 synchronized List<Action> plan(){
  var caps=ClassroomRuntime.limits();var p=new SpringExecutionSettings.Policy(caps.springInstances(),caps.springStarts(),1,0);long now=clock.getAsLong();List<Action> result=new ArrayList<>();
  for(var t:tickets.values())if(t.ownPolicy.get().maxMinutes()>0&&t.reserved&&t.firstReady!=-1&&t.phase!=Phase.CLOSING&&now-t.firstReady>=TimeUnit.MINUTES.toNanos(t.ownPolicy.get().maxMinutes()))close(t,"maximum");
  long starting=tickets.values().stream().filter(t->t.starting).count();long reserved=tickets.values().stream().filter(t->t.reserved).count();
  while(starting<p.startTurns()){
   var next=tickets.values().stream().filter(t->t.phase==Phase.QUEUED).min(Comparator.comparingLong(t->t.order)).orElse(null);if(next==null)break;
   if(!next.reserved&&reserved>=p.maxInstances()){
    long effective=tickets.values().stream().filter(t->t.reserved&&t.phase!=Phase.CLOSING).count();
    if(effective>=p.maxInstances()){
     var victim=tickets.values().stream().filter(t->t.reserved&&(t.phase==Phase.RUNNING||t.phase==Phase.QUEUED)&&t.firstReady!=-1&&now-t.firstReady>=TimeUnit.MINUTES.toNanos(t.ownPolicy.get().minMinutes())).min(Comparator.comparingLong(t->t.firstReady)).orElse(null);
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
}
