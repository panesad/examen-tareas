package es.aula.examen;
import org.springframework.stereotype.Service;import org.springframework.beans.factory.annotation.Value;
import com.fasterxml.jackson.databind.ObjectMapper;import java.util.*;import java.nio.file.*;import java.nio.charset.StandardCharsets;import java.security.*;import java.time.Instant;import java.io.*;import java.util.zip.*;
@Service public class SubmissionStore {
 public record Delivery(String id,String name,String groupId,String group,String submittedAt,String text,boolean initial,boolean locked){}
 public record Summary(String id,String name,String groupId,String group,String submittedAt,boolean initial,boolean locked){}
 public record Stored(Delivery delivery,String owner,TaskDrafts.Draft snapshot,boolean unlocked){public Stored(Delivery delivery,String owner){this(delivery,owner,null,false);}}
 @org.springframework.beans.factory.annotation.Autowired(required=false) private LinuxLabs linux;
 @org.springframework.beans.factory.annotation.Autowired(required=false) private LocalTerminal local;

 private final java.util.function.BooleanSupplier practice,lockOnExit;private final Admissions admissions;private final TaskCatalog tasks;private final TaskDrafts drafts;private final Path root;private final ObjectMapper mapper;
 private final Map<String,String> owners=new HashMap<>();private final Set<String> failedLocks=new HashSet<>();
 @org.springframework.beans.factory.annotation.Autowired
 public SubmissionStore(Admissions a,TaskCatalog t,TaskDrafts d,ObjectMapper m,@Value("${tasks.deliveries-directory:config/deliveries}")String dir,SebSettings seb)throws IOException{this(a,t,d,m,dir,seb::practice,seb::lockOnExit);}
 public SubmissionStore(Admissions a,TaskCatalog t,TaskDrafts d,ObjectMapper m,String dir)throws IOException{this(a,t,d,m,dir,()->false,()->true);}
 private SubmissionStore(Admissions a,TaskCatalog t,TaskDrafts d,ObjectMapper m,String dir,java.util.function.BooleanSupplier practice,java.util.function.BooleanSupplier lockOnExit)throws IOException{
  this.practice=practice;this.lockOnExit=lockOnExit;
  admissions=a;tasks=t;drafts=d;mapper=m;root=Path.of(dir).toAbsolutePath();Files.createDirectories(root);
  // Sessions are volatile: after a restart every surviving record is closed.
  synchronized(a){for(String id:ids()){Stored old=read(id);persist(old.delivery().locked()?new Stored(old.delivery(),"",old.snapshot(),old.unlocked()):finished(old),true);}a.onExpiry(student->{if(practice.getAsBoolean())return;try{submit(student.id(),drafts.get(student.id()).revision(),true);}catch(IOException e){throw new UncheckedIOException(e);}});a.onEntry(this::begin);a.onRemoval(this::lockPermit);}
 }
 private static Delivery locked(Delivery d){return new Delivery(d.id(),d.name(),d.groupId(),d.group(),d.submittedAt(),d.text(),d.initial(),true);}
 private List<String> ids()throws IOException{try(var files=Files.list(root)){return files.map(p->p.getFileName().toString()).filter(n->n.matches("[a-f0-9]{64}\\.(txt|json)")).map(n->n.substring(0,64)).distinct().toList();}}
 private static void valid(String id){if(id==null||!id.matches("[a-f0-9]{64}"))throw new IllegalArgumentException("Entrega no válida.");}
 private Stored read(String id)throws IOException{
  valid(id);Path json=root.resolve(id+".json"),txt=root.resolve(id+".txt");
  if(Files.exists(json)){var node=mapper.readTree(json.toFile());if(node.isObject()&&!node.hasNonNull("unlocked"))((com.fasterxml.jackson.databind.node.ObjectNode)node).put("unlocked",false);Stored stored=mapper.treeToValue(node,Stored.class);if(stored==null||stored.delivery()==null||!id.equals(stored.delivery().id()))throw new IOException("Metadatos de entrega no válidos.");return stored;}
  if(!Files.exists(txt))throw new IllegalArgumentException("Entrega no encontrada.");
  String text=Files.readString(txt,StandardCharsets.UTF_8),first=text.lines().findFirst().orElse("");
  String name=first.startsWith("// Sesión: ")?first.substring(11):"";
  return new Stored(new Delivery(id,name,"legacy","Sin grupo (versión anterior)",Files.getLastModifiedTime(txt).toInstant().toString(),text,false,true),"");
 }
 private void atomic(Path path,String text)throws IOException{
  Path tmp=Files.createTempFile(root,".delivery-",".tmp");try{Files.writeString(tmp,text,StandardCharsets.UTF_8);Files.move(tmp,path,StandardCopyOption.REPLACE_EXISTING,StandardCopyOption.ATOMIC_MOVE);}finally{Files.deleteIfExists(tmp);}
 }
 private void persist(Stored stored,boolean text)throws IOException{
  var d=stored.delivery();if(text||!Files.exists(root.resolve(d.id()+".txt")))atomic(root.resolve(d.id()+".txt"),d.text());
  // JSON is the atomic committed record; it includes the complete text for recovery.
  atomic(root.resolve(d.id()+".json"),mapper.writeValueAsString(stored));
 }
 private void requireExam(){if(practice.getAsBoolean())throw new IllegalArgumentException("Las entregas y su recuperación no están disponibles en modo Práctica.");}
 private void begin(Admissions.Active student){
  if(tasks.forGroup(student.groupId()).isEmpty())throw new IllegalArgumentException("Tu grupo no tiene tareas asignadas.");
  if(practice.getAsBoolean())return;
  String id=id(student.name());
  try{
   boolean exists=Files.exists(root.resolve(id+".json"))||Files.exists(root.resolve(id+".txt"));Stored previous=exists?read(id):null;
   if(failedLocks.contains(id)||(exists&&!previous.unlocked()))throw new IllegalArgumentException("Ese nombre ya tiene una entrega bloqueada. El profesor debe desbloquearla para permitir un nuevo acceso.");
   var draft=drafts.get(student.id());if(previous!=null){var restored=new LinkedHashMap<>(draft.work());var snapshot=snapshot(previous,student.id());for(var entry:snapshot.work().entrySet())if(restored.containsKey(entry.getKey()))restored.put(entry.getKey(),TaskDrafts.recovered(tasks.get(entry.getKey()),entry.getValue()));draft=drafts.put(student.id(),new TaskDrafts.Draft(draft.revision(),draft.selected(),restored));}
   String text=preview(student.id(),draft.revision());
   Delivery initial=previous==null?new Delivery(id,student.name(),student.groupId(),student.group(),Instant.now().toString(),text,true,false):new Delivery(id,student.name(),student.groupId(),student.group(),previous.delivery().submittedAt(),previous.delivery().text(),previous.delivery().initial(),false);
   persist(new Stored(initial,student.id(),TaskDrafts.submission(draft),false),true);owners.put(student.id(),id);
  }catch(IOException e){throw new UncheckedIOException(e);}
 }
 private Stored finished(Stored old){boolean lock=lockOnExit.getAsBoolean();var d=old.delivery();return new Stored(new Delivery(d.id(),d.name(),d.groupId(),d.group(),d.submittedAt(),d.text(),d.initial(),lock),"",old.snapshot(),!lock);}
 public void lock(String id)throws IOException{synchronized(admissions){read(id);for(var student:admissions.sessions())if(id.equals(owners.get(student.id())))admissions.revoke(student.id());failedLocks.add(id);var old=read(id);persist(new Stored(locked(old.delivery()),"",old.snapshot(),false),false);failedLocks.remove(id);}}
 private void lockPermit(String permit){String id=owners.remove(permit);if(id==null)return;failedLocks.add(id);try{Stored old=read(id);persist(finished(old),false);failedLocks.remove(id);}catch(IOException e){org.slf4j.LoggerFactory.getLogger(SubmissionStore.class).error("No se pudo persistir el bloqueo de una entrega; se mantiene bloqueada en memoria.",e);}}
 public String preview(String permit,long revision){synchronized(admissions){requireExam();var student=admissions.touch(permit);if(student==null)throw new JavaWorkspaces.Gone();var draft=drafts.get(permit);if(draft.revision()!=revision)throw new TaskDrafts.Conflict();return DeliveryText.format(student,tasks.forPermit(permit),draft);}}
 private TaskDrafts.Draft snapshot(Stored stored,String permit){if(stored.snapshot()!=null)return stored.snapshot();return DeliveryText.legacy(stored.delivery().text(),tasks.forPermit(permit));}
 public TaskDrafts.Draft restore(String permit,String task,long revision)throws IOException{synchronized(admissions){requireExam();var student=admissions.touch(permit);if(student==null)throw new JavaWorkspaces.Gone();tasks.authorized(permit,task);var old=drafts.get(permit);if(old.revision()!=revision)throw new TaskDrafts.Conflict();var saved=snapshot(read(id(student.name())),permit).work().get(task);if(saved==null)throw new IllegalArgumentException("Esta entrega no contiene una copia recuperable de la tarea.");saved=TaskDrafts.recovered(tasks.authorized(permit,task),saved);var current=old.work().get(task);saved=new TaskDrafts.Work(saved.files(),saved.activeJava(),saved.code(),saved.stdin(),saved.html(),saved.css(),saved.js(),current.scratch(),saved.answers(),saved.network(),saved.spring());var work=new LinkedHashMap<>(old.work());work.put(task,saved);return drafts.put(permit,new TaskDrafts.Draft(old.revision(),old.selected(),work));}}
 public void unlock(String id)throws IOException{synchronized(admissions){admissions.sessions();var old=read(id);if(owners.containsValue(id))throw new IllegalArgumentException("Cierra la sesión activa antes de desbloquearla.");persist(new Stored(old.delivery(),"",old.snapshot(),true),false);failedLocks.remove(id);}}
 public boolean resumable(String id)throws IOException{synchronized(admissions){return read(id).unlocked();}}
 public String hash(String id)throws IOException{try{return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(get(id).text().getBytes(StandardCharsets.UTF_8)))+"  entrega-"+id+".txt\n";}catch(NoSuchAlgorithmException e){throw new IllegalStateException(e);}}
 public byte[] correction(String id)throws IOException{synchronized(admissions){get(id);Path p=root.resolve(id+".html");if(!Files.exists(p))throw new IllegalArgumentException("No hay corrección.");return Files.readAllBytes(p);}}
 public void correction(String id,byte[] bytes)throws IOException{synchronized(admissions){get(id);if(bytes==null){Files.deleteIfExists(root.resolve(id+".html"));return;}if(bytes.length>2*1024*1024)throw new IllegalArgumentException("Corrección: máximo 2 MiB.");String text;try{text=StandardCharsets.UTF_8.newDecoder().decode(java.nio.ByteBuffer.wrap(bytes)).toString();}catch(java.nio.charset.CharacterCodingException e){throw new IllegalArgumentException("La corrección debe ser HTML UTF-8.");}atomic(root.resolve(id+".html"),text);}}
 public boolean hasCorrection(String id){synchronized(admissions){valid(id);return Files.exists(root.resolve(id+".html"));}}
 private static String id(String name){try{return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(Admissions.normalize(name).getBytes(StandardCharsets.UTF_8)));}catch(NoSuchAlgorithmException e){throw new IllegalStateException(e);}}
 public Delivery submit(String permit,long revision)throws IOException{return submit(permit,revision,false);}
 private Delivery submit(String permit,long revision,boolean expirySubmission)throws IOException{List<TaskCatalog.Task> selected;synchronized(admissions){preview(permit,revision);selected=tasks.forPermit(permit);}var terminal=local==null?new LocalTerminal.Evidence("",Map.of()):local.evidence(permit,selected,expirySubmission);if(terminal==null)return null;var bundle=linux==null?new LinuxLabs.Bundle(null,""):linux.snapshot(permit,selected,expirySubmission);byte[] attachments=LocalDelivery.merge(bundle.bytes(),terminal.archives());synchronized(admissions){preview(permit,revision);String text=DeliveryText.corrected(admissions.active(permit),tasks.forPermit(permit),drafts.get(permit))+bundle.warning()+terminal.text();if(attachments!=null){try{var note=new StringBuilder();DeliveryText.comment(note,tasks.forPermit(permit).get(0).type(),"ZIP Linux · SHA-256: "+HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(attachments)));text+="\n"+note;}catch(NoSuchAlgorithmException e){throw new IllegalStateException(e);}}var student=admissions.active(permit);String id=id(student.name());Stored old=read(id);if(old.delivery().locked()||failedLocks.contains(id)||!permit.equals(old.owner()))throw new JavaWorkspaces.Gone();Delivery result=new Delivery(id,student.name(),student.groupId(),student.group(),Instant.now().toString(),text,false,false);persistSubmission(new Stored(result,permit,TaskDrafts.submission(drafts.get(permit)),false),attachments);return result;}}
 public List<Delivery> list()throws IOException{synchronized(admissions){admissions.sessions();List<Delivery> out=new ArrayList<>();for(String id:ids())out.add(get(id));return out.stream().sorted(Comparator.comparing(Delivery::submittedAt).reversed()).toList();}}
 public List<Summary> summaries(String group)throws IOException{return list().stream().filter(d->group==null||group.isEmpty()||group.equals(d.groupId())).map(d->new Summary(d.id(),d.name(),d.groupId(),d.group(),d.submittedAt(),d.initial(),d.locked())).toList();}
 public Delivery get(String id)throws IOException{synchronized(admissions){var d=read(id).delivery();return failedLocks.contains(id)?locked(d):d;}}
 public void delete(String id)throws IOException{synchronized(admissions){var d=get(id);for(var student:admissions.sessions())if(id.equals(owners.get(student.id())))admissions.revoke(student.id());Files.deleteIfExists(root.resolve(id+".linux.zip"));Files.deleteIfExists(root.resolve(id+".html"));Files.deleteIfExists(root.resolve(id+".txt"));Files.deleteIfExists(root.resolve(id+".json"));failedLocks.remove(id);}}
 public void deleteFiltered(String group)throws IOException{synchronized(admissions){for(var summary:summaries(group))delete(summary.id());}}
 public void deleteAll()throws IOException{synchronized(admissions){for(String id:ids())delete(id);}}
 private static String slug(String s){String out=java.text.Normalizer.normalize(s,java.text.Normalizer.Form.NFD).replaceAll("\\p{M}","").replaceAll("[^A-Za-z0-9_-]+","-");return out.isBlank()?"entrega":out.substring(0,Math.min(60,out.length()));}
 public List<Summary> selection(List<String> ids)throws IOException{synchronized(admissions){admissions.sessions();if(ids==null||ids.isEmpty()||ids.size()>10000)throw new IllegalArgumentException("Selecciona al menos una entrega (máximo 10000).");var rows=new ArrayList<Summary>();for(String id:new LinkedHashSet<>(ids)){var d=get(id);rows.add(new Summary(d.id(),d.name(),d.groupId(),d.group(),d.submittedAt(),d.initial(),d.locked()));}return rows;}}
 public void deleteSelected(List<String> ids)throws IOException{synchronized(admissions){for(var row:selection(ids))delete(row.id());}}
 public void zipSelected(List<String> ids,OutputStream out)throws IOException{synchronized(admissions){zipEntries(selection(ids),out);}}
 public void zip(String group,OutputStream out)throws IOException{synchronized(admissions){zipEntries(summaries(group),out);}}
 private void zipEntries(List<Summary> entries,OutputStream out)throws IOException{synchronized(admissions){try(var zip=new ZipOutputStream(out,StandardCharsets.UTF_8)){for(var s:entries){var d=get(s.id());zip.putNextEntry(new ZipEntry(slug(d.group())+"-"+slug(d.name())+"-"+d.id().substring(0,12)+".txt"));zip.write(d.text().getBytes(StandardCharsets.UTF_8));zip.closeEntry();if(hasNetwork(d.id())){zip.putNextEntry(new ZipEntry(slug(d.group())+"-"+slug(d.name())+"-"+d.id().substring(0,12)+"-redes.zip"));zip.write(network(d.id()));zip.closeEntry();}if(hasSpring(d.id())){zip.putNextEntry(new ZipEntry(slug(d.group())+"-"+slug(d.name())+"-"+d.id().substring(0,12)+"-spring.zip"));zip.write(spring(d.id()));zip.closeEntry();}if(hasLinux(d.id())){zip.putNextEntry(new ZipEntry(slug(d.group())+"-"+slug(d.name())+"-"+d.id().substring(0,12)+"-linux.zip"));zip.write(linux(d.id()));zip.closeEntry();}}}}}
 private void atomicBytes(Path path,byte[] bytes)throws IOException{Path temp=Files.createTempFile(root,".linux-delivery-",".tmp");try{Files.write(temp,bytes);Files.move(temp,path,StandardCopyOption.REPLACE_EXISTING,StandardCopyOption.ATOMIC_MOVE);}finally{Files.deleteIfExists(temp);}}
 public boolean hasLinux(String id){valid(id);return Files.isRegularFile(root.resolve(id+".linux.zip"));}
 public byte[] linux(String id)throws IOException{synchronized(admissions){get(id);if(!hasLinux(id))throw new IllegalArgumentException("Esta entrega no tiene ZIP Linux.");return Files.readAllBytes(root.resolve(id+".linux.zip"));}}

 public boolean hasNetwork(String id)throws IOException{synchronized(admissions){return NetworkLab.has(read(id).snapshot());}}
 public byte[] network(String id)throws IOException{synchronized(admissions){var saved=read(id);if(!NetworkLab.has(saved.snapshot()))throw new IllegalArgumentException("Esta entrega no contiene laboratorios de redes.");return NetworkLab.zip(saved.snapshot());}}

 public boolean hasSpring(String id)throws IOException{synchronized(admissions){return SpringProject.has(read(id).snapshot());}}
 public byte[] spring(String id)throws IOException{synchronized(admissions){var saved=read(id);if(!SpringProject.has(saved.snapshot()))throw new IllegalArgumentException("Esta entrega no contiene archivos Spring.");return SpringProject.zip(saved.snapshot());}}

 private void persistSubmission(Stored stored,byte[] linuxBytes)throws IOException{
  if(linuxBytes==null){persist(stored,true);return;}
  Path destination=root.resolve(stored.delivery().id()+".linux.zip"),backup=null;
  if(Files.exists(destination)){backup=root.resolve(".linux-rollback-"+UUID.randomUUID()+".zip");Files.move(destination,backup,StandardCopyOption.ATOMIC_MOVE);}
  boolean committed=false;
  try{atomicBytes(destination,linuxBytes);persist(stored,true);committed=true;}
  catch(IOException|RuntimeException e){try{Files.deleteIfExists(destination);if(backup!=null){Files.move(backup,destination,StandardCopyOption.REPLACE_EXISTING,StandardCopyOption.ATOMIC_MOVE);backup=null;}}catch(IOException recovery){e.addSuppressed(recovery);}throw e;}
  finally{if(committed&&backup!=null)try{Files.deleteIfExists(backup);}catch(IOException e){org.slf4j.LoggerFactory.getLogger(getClass()).warn("La entrega se guardó pero no se pudo retirar su copia temporal anterior.",e);}}
 }

}
