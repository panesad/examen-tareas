package es.aula.examen;
import java.util.*;import java.util.concurrent.Semaphore;
/** One JVM-wide budget. No classroom data or credentials are stored here. */
public final class ClassroomRuntime {
 private ClassroomRuntime(){}
 public record Limits(int turns,int interactive,int sessions,int linux,int springInstances,int springStarts){}
 static volatile boolean enabled;static volatile ClassroomCatalog catalog;private static volatile Limits limits;private static final Object LAB_CLEANUP=new Object();private static volatile boolean labsClean;
 static final Semaphore sqlSlots=new Semaphore(4,true),analysisSlots=new Semaphore(2,true),analysisAdmission=new Semaphore(10,true),legacySlots=new Semaphore(4,true),legacyAdmission=new Semaphore(30,true);
 private static final Set<Object> jobs=Collections.newSetFromMap(new IdentityHashMap<>()),interactive=Collections.newSetFromMap(new IdentityHashMap<>()),turns=Collections.newSetFromMap(new IdentityHashMap<>());
 private static final Deque<Object> queue=new ArrayDeque<>();private static final Set<String> sessions=new HashSet<>(),linux=new HashSet<>();
 public static boolean configured(){return enabled&&limits!=null;}
 public static Limits limits(){return limits==null?new Limits(4,8,99,60,10,2):limits;}
 static void validate(Limits p){if(p==null||p.turns()<1||p.turns()>16||p.interactive()<1||p.interactive()>30||p.sessions()<1||p.sessions()>198||p.linux()<1||p.linux()>100||p.springInstances()<1||p.springInstances()>30||p.springStarts()<1||p.springStarts()>8||p.springStarts()>p.springInstances())throw new IllegalArgumentException("Límites globales no válidos.");}
 static synchronized void configure(Limits p){validate(p);limits=p;}
 static synchronized boolean openJob(Object job,boolean input){if(!enabled)return true;if(jobs.size()>=60||input&&interactive.size()>=limits().interactive())return false;jobs.add(job);if(input)interactive.add(job);return true;}
 static synchronized void closeJob(Object job){jobs.remove(job);interactive.remove(job);releaseTurn(job);}
 static synchronized boolean turn(Object job){if(!enabled)return true;if(turns.contains(job))return true;if(!queue.contains(job))queue.addLast(job);if(queue.peekFirst()!=job||turns.size()>=limits().turns())return false;queue.removeFirst();turns.add(job);return true;}
 static synchronized void releaseTurn(Object job){queue.remove(job);turns.remove(job);}
 static synchronized boolean admit(String id){if(!enabled)return true;if(sessions.size()>=limits().sessions())return false;return sessions.add(id);}
 static synchronized void releaseSession(String id){sessions.remove(id);}
 static synchronized boolean linux(String id){if(!enabled)return true;if(linux.contains(id))return true;if(linux.size()>=limits().linux())return false;return linux.add(id);}
 static synchronized void releaseLinux(String id){linux.remove(id);}
 static synchronized Map<String,Integer> usage(){return Map.of("running",turns.size(),"queued",queue.size(),"interactive",interactive.size(),"sessions",sessions.size(),"linux",linux.size());}
 static void initialLabCleanup(LinuxEngine engine){if(!enabled||catalog==null)return;synchronized(LAB_CLEANUP){if(!labsClean){for(String scope:catalog.labNamespaces())cleanupLabs(engine,scope);labsClean=true;}}}
 static void prepareLabs(LinuxEngine engine,String namespace){if(!enabled||catalog==null)return;initialLabCleanup(engine);catalog.markLabs(namespace);}
 static void cleanupLabs(LinuxEngine engine,String namespace){for(String kind:List.of("linux","spring"))try{var list=engine.exec(List.of("ps","-a","--filter","label=es.aula."+kind+"="+namespace,"--format","{{.Names}}"),null,10,65536);if(list.code()!=0)throw new IllegalArgumentException();for(String name:new String(list.output(),java.nio.charset.StandardCharsets.UTF_8).split("\\R")){if(name.isBlank())continue;if(!name.matches("exam-"+kind+"-"+namespace+"-[a-f0-9]{32}"))throw new IllegalArgumentException();var removed=engine.exec(List.of("rm","-f","--ignore",name),null,15,8192);if(removed.code()!=0)throw new IllegalArgumentException();releaseLinux(name);}}catch(Exception e){throw new LinuxLabs.Failure("No se pudieron limpiar los laboratorios anteriores. El administrador debe comprobar Podman.");}}
 static boolean allows(String classroom,String type){var c=catalog;return c==null||c.allows(classroom,type);}
}
