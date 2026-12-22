package es.aula.examen;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.stereotype.Service;
import org.springframework.beans.factory.annotation.Value;
import java.nio.file.*;
import java.nio.file.attribute.PosixFilePermissions;
import java.io.IOException;
import java.text.Normalizer;
import java.time.*;
import java.util.*;

@Service
public class Admissions {
 public record Group(String id,String name,List<String> names) {}
 public record Config(int maxSessions, boolean open, List<Group> groups, int timeoutSeconds,int sessionMinutes) {public Config(int maxSessions,boolean open,List<Group> groups,int timeoutSeconds){this(maxSessions,open,groups,timeoutSeconds,0);}}
 public record Active(String id,String name,String groupId,String group,Instant entered,Instant lastSeen) {}
 private final List<java.util.function.Consumer<Active>> entries=new ArrayList<>();
 public synchronized void onEntry(java.util.function.Consumer<Active> listener){entries.add(listener);}

 private final Path path; private final ObjectMapper mapper;private final Clock clock;
 private final java.util.List<java.util.function.Consumer<String>> removals=new java.util.ArrayList<>();
 private boolean purging;private final List<java.util.function.Consumer<Active>> expirations=new ArrayList<>();
 public synchronized void onExpiry(java.util.function.Consumer<Active> listener){expirations.add(listener);}
 private Config config;private final Map<String,Active> active=new LinkedHashMap<>();
 @org.springframework.beans.factory.annotation.Autowired
 public Admissions(@Value("${admissions.file:config/admissions.json}") String file,ObjectMapper mapper)throws IOException{this(Path.of(file),mapper,Clock.systemUTC());}
 Admissions(Path file,ObjectMapper mapper,Clock clock)throws IOException {
  this.path=file.toAbsolutePath();this.mapper=mapper;this.clock=clock;
  if(Files.exists(path)){
   var node=mapper.readTree(path.toFile());
   if(node.has("groups")){if(!node.hasNonNull("sessionMinutes"))((com.fasterxml.jackson.databind.node.ObjectNode)node).put("sessionMinutes",0);config=checked(mapper.treeToValue(node,Config.class));}
   else {List<String> names=new ArrayList<>();if(node.has("names"))node.get("names").forEach(n->names.add(n.asText()));config=checked(new Config(node.path("maxSessions").asInt(30),false,names.isEmpty()?List.of():List.of(new Group("general","General",names)),node.path("timeoutSeconds").asInt(120)));write(config);}
  }
  else {config=new Config(30,false,List.of(),300);write(config);}
 }
 public static String normalize(String text) {
  if(text==null)return "";
  return Normalizer.normalize(text,Normalizer.Form.NFKC).replaceAll("(?U)\\s+"," ").strip().toLowerCase(Locale.ROOT);
 }
 private static List<String> clean(List<String> list){
  if(list==null||list.size()>1000)throw new IllegalArgumentException("Cada lista admite hasta 1000 entradas.");
  Set<String> out=new LinkedHashSet<>();for(String s:list){String n=normalize(s);if(n.isEmpty()||n.length()>100||n.chars().anyMatch(Character::isISOControl))throw new IllegalArgumentException("No se admiten reglas vacías ni nombres de más de 100 caracteres.");out.add(n);}return List.copyOf(out);
 }
 private static Config checked(Config c){
  if(c==null||c.maxSessions()<0||c.maxSessions()>99)throw new IllegalArgumentException("Máximo de sesiones: entero entre 0 y 99.");
  if(c.timeoutSeconds()<60||c.timeoutSeconds()>86400)throw new IllegalArgumentException("Caducidad: entre 60 y 86400 segundos.");
  if(c.sessionMinutes()<0||c.sessionMinutes()>10080)throw new IllegalArgumentException("Duración: entre 0 y 10080 minutos.");
  if(c.groups()==null||c.groups().size()>20)throw new IllegalArgumentException("Máximo 20 grupos.");
  Set<String> ids=new HashSet<>(),labels=new HashSet<>();Map<String,String> owners=new HashMap<>();List<Group> groups=new ArrayList<>();
  for(Group g:c.groups()){
   if(g==null||g.id()==null||!g.id().matches("[A-Za-z0-9_-]{1,64}")||!ids.add(g.id())||g.name()==null||normalize(g.name()).isEmpty()||g.name().length()>100||g.name().chars().anyMatch(Character::isISOControl)||!labels.add(normalize(g.name())))throw new IllegalArgumentException("Los grupos necesitan identificadores y nombres únicos (máximo 100 caracteres).");
   var names=clean(g.names());String label=Normalizer.normalize(g.name(),Normalizer.Form.NFKC).replaceAll("(?U)\\s+"," ").strip();
   for(String n:names){String previous=owners.putIfAbsent(n,label);if(previous!=null)throw new IllegalArgumentException("El nombre «"+n+"» pertenece a los grupos «"+previous+"» y «"+label+"».");}
   groups.add(new Group(g.id(),label,names));
  }
  return new Config(c.maxSessions(),c.open(),List.copyOf(groups),c.timeoutSeconds(),c.sessionMinutes());
 }
 private void write(Config next)throws IOException {
  Files.createDirectories(path.getParent());Path temp=Files.createTempFile(path.getParent(),"admissions-",".tmp");
  try {try{Files.setPosixFilePermissions(temp,PosixFilePermissions.fromString("rw-------"));}catch(UnsupportedOperationException ignored){}
   mapper.writerWithDefaultPrettyPrinter().writeValue(temp.toFile(),next);
   Files.move(temp,path,StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING);
  }finally{Files.deleteIfExists(temp);}
 }
 public synchronized Config configuration(){return config;}
 public synchronized void validate(Config next){checked(next);}
 public synchronized void update(Config next)throws IOException{next=checked(next);purge();if(!next.groups().equals(config.groups())&&(config.open()||!active.isEmpty()))throw new IllegalArgumentException("Cierra admisiones y todas las sesiones antes de modificar los grupos. Guarda primero los grupos con las admisiones cerradas.");write(next);config=next;purge();}
 private void purge(){if(purging)return;purging=true;try{Instant now=clock.instant(),threshold=now.minusSeconds(config.timeoutSeconds());var expired=active.values().stream().filter(s->!s.lastSeen().isAfter(threshold)||(config.sessionMinutes()>0&&!s.entered().plusSeconds(config.sessionMinutes()*60L).isAfter(now))).toList();for(var student:expired){for(var listener:expirations)listener.accept(student);remove(student.id());}}finally{purging=false;}}

 public synchronized Active admit(String name){
  purge();String n=normalize(name);
  if(n.isEmpty()||n.length()>100||n.chars().anyMatch(Character::isISOControl))throw new IllegalArgumentException("Introduce un nombre válido (máximo 100 caracteres).");
  if(!config.open())throw new IllegalArgumentException("Las admisiones están cerradas.");
  Group group=config.groups().stream().filter(g->g.names().contains(n)).findFirst().orElse(null);
  if(group==null)throw new IllegalArgumentException("Ese nombre no está autorizado.");
  if(active.values().stream().anyMatch(s->normalize(s.name()).equals(n)))throw new IllegalArgumentException("Ese nombre ya tiene una sesión activa.");
  if(active.size()>=config.maxSessions())throw new IllegalArgumentException("No hay plazas disponibles.");
  Instant now=clock.instant();Active s=new Active(UUID.randomUUID().toString(),Normalizer.normalize(name,Normalizer.Form.NFKC).replaceAll("(?U)\\s+"," ").strip(),group.id(),group.name(),now,now);if(!ClassroomRuntime.admit(s.id()))throw new IllegalArgumentException("Se ha alcanzado el límite global de sesiones. Avisa al profesor.");active.put(s.id(),s);
  try{for(var listener:entries)listener.accept(s);}catch(RuntimeException e){remove(s.id());throw e;}return s;
 }
 public synchronized Active touch(String id){purge();Active old=active.get(id);if(old==null)return null;Active next=new Active(old.id(),old.name(),old.groupId(),old.group(),old.entered(),clock.instant());active.put(id,next);return next;}
 public synchronized Active active(String id){purge();return active.get(id);}
 public synchronized long remainingMillis(String id){var student=active(id);if(student==null)throw new JavaWorkspaces.Gone();return config.sessionMinutes()==0?-1:Math.max(0,java.time.Duration.between(clock.instant(),student.entered().plusSeconds(config.sessionMinutes()*60L)).toMillis());}
 public synchronized List<Active> sessions(){purge();return List.copyOf(active.values());}
 public synchronized void onRemoval(java.util.function.Consumer<String> listener){removals.add(listener);}
 public synchronized boolean isActive(String id){purge();return active.containsKey(id);}
 @org.springframework.scheduling.annotation.Scheduled(fixedDelay=10000) public synchronized void cleanup(){purge();}
 private void remove(String id){if(active.remove(id)!=null){ClassroomRuntime.releaseSession(id);for(var listener:removals)listener.accept(id);}}
 public synchronized void revoke(String id){remove(id);}
 public synchronized void revokeAll(){for(String id:java.util.List.copyOf(active.keySet()))remove(id);}
}
