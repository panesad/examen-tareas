package es.aula.examen;

import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import java.io.IOException;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.security.*;
import java.util.*;

/** BEK values stay on the server; students only receive a verification status. */
@Service
public class SebSettings {
 public static final String HEADER="X-SafeExamBrowser-RequestHash";
 public static final String CK_HEADER="X-SafeExamBrowser-ConfigKeyHash", EXCEPTION="sebExceptionPermit";
 public static final String EXAM_SEB="seb", EXAM_NORMAL="exam", PRACTICE="practice";
 public record Config(boolean required,String publicUrl,List<String> browserExamKeys,String method,List<String> configKeys,String examMode,Boolean lockOnExit){
  public Config(boolean required,String publicUrl,List<String> browserExamKeys,String method,List<String> configKeys,String examMode){this(required,publicUrl,browserExamKeys,method,configKeys,examMode,true);}
  public Config(boolean required,String publicUrl,List<String> browserExamKeys,String method,List<String> configKeys){this(required,publicUrl,browserExamKeys,method,configKeys,null);}
  public Config(boolean required,String publicUrl,List<String> browserExamKeys){this(required,publicUrl,browserExamKeys,"BEK",List.of());}
 }
 public record ExceptionEntry(String name,java.time.Instant at,String reason){}
 public record Invitation(String code,java.time.Instant expires){}
 private record Grant(String code,String reason,java.time.Instant expires){}
 private final Map<String,Grant> grants=new HashMap<>();
 private final Deque<ExceptionEntry> history=new ArrayDeque<>();
 private final Set<String> exceptionalPermits=new HashSet<>();
 public record Status(boolean required,boolean headerPresent,boolean verified,String requestUrl,String message,String method,boolean exceptionAvailable){}
 private final Admissions admissions;private final ObjectMapper mapper;private final Path file;
 private volatile Config config;
 public SebSettings(Admissions a,ObjectMapper m,@Value("${seb.settings-file:config/seb.json}")String path)throws IOException{
  admissions=a;admissions.onRemoval(exceptionalPermits::remove);mapper=m;file=Path.of(path).toAbsolutePath();
  config=Files.exists(file)?checked(m.readValue(file.toFile(),Config.class)):new Config(false,"",List.of(),"CK",List.of(),EXAM_NORMAL);
 }
 public Config configuration(){return config;}
 public boolean practice(){return PRACTICE.equals(config.examMode());}
 public boolean lockOnExit(){return !EXAM_NORMAL.equals(examMode())||!Boolean.FALSE.equals(config.lockOnExit());}
 public void changeExitPolicy(boolean lock)throws IOException{synchronized(admissions){editable();if(!EXAM_NORMAL.equals(examMode()))throw new IllegalArgumentException("Esta opción solo está disponible en Examen sin SEB.");var c=config;write(checked(new Config(c.required(),c.publicUrl(),c.browserExamKeys(),c.method(),c.configKeys(),c.examMode(),lock)));}}
 public String examMode(){var c=config;return c.examMode()==null?(c.required()?EXAM_SEB:EXAM_NORMAL):c.examMode();}
 private void editable(){if(admissions.configuration().open()||!admissions.sessions().isEmpty())throw new IllegalArgumentException("Cierra admisiones y todas las sesiones antes de cambiar el modo o la configuración SEB.");}
 public void changeMode(String mode)throws IOException{synchronized(admissions){
  editable();if(mode==null||!Set.of(EXAM_SEB,EXAM_NORMAL,PRACTICE).contains(mode))throw new IllegalArgumentException("Modo de examen no válido.");
  var c=config;write(checked(new Config(EXAM_SEB.equals(mode),c.publicUrl(),c.browserExamKeys(),c.method(),c.configKeys(),mode,c.lockOnExit())));
 }}
 public void saveVerification(Config next)throws IOException{synchronized(admissions){
  editable();if(!config.required())throw new IllegalArgumentException("Selecciona Examen SEB para guardar su configuración.");
  if(next==null)throw new IllegalArgumentException("Configuración SEB no válida.");
  var c=checked(new Config(true,next.publicUrl(),next.browserExamKeys(),next.method(),next.configKeys(),EXAM_SEB,config.lockOnExit()));
  checkReady(c);write(c);
 }}
 public void update(Config next)throws IOException{synchronized(admissions){editable();next=checked(next);checkReady(next);write(next);}}
 public void checkOpening(boolean open){if(open)checkReady(config);}
 private static void checkReady(Config c){
  if(c.required()&&(c.publicUrl().isEmpty()||(c.method().equals("CK")?c.configKeys():c.browserExamKeys()).isEmpty()))
   throw new IllegalArgumentException("Guarda la URL y al menos una clave del método seleccionado antes de abrir las admisiones en Examen SEB.");
 }
 private void write(Config next)throws IOException{
  Files.createDirectories(file.getParent());Path tmp=Files.createTempFile(file.getParent(),".seb-",".tmp");
  try{mapper.writerWithDefaultPrettyPrinter().writeValue(tmp.toFile(),next);Files.move(tmp,file,StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING);config=next;grants.clear();}finally{Files.deleteIfExists(tmp);}
 }
 private static Config checked(Config c){
  if(c==null||c.publicUrl()==null)throw new IllegalArgumentException("Configuración SEB no válida.");
  String method=c.method()==null?"BEK":c.method();
  if(!Set.of("CK","BEK").contains(method))throw new IllegalArgumentException("Selecciona CK o BEK.");
  String mode=c.examMode()==null?(c.required()?EXAM_SEB:EXAM_NORMAL):c.examMode();
  if(!Set.of(EXAM_SEB,EXAM_NORMAL,PRACTICE).contains(mode))throw new IllegalArgumentException("Modo de examen no válido.");
  String url=c.publicUrl().strip();if(!url.isEmpty())url=origin(url);
  return new Config(EXAM_SEB.equals(mode),url,keys(c.browserExamKeys()),method,keys(c.configKeys()),mode,c.lockOnExit()==null?true:c.lockOnExit());
 }
 private static List<String> keys(List<String> values){
  if(values==null)return List.of();
  if(values.size()>20)throw new IllegalArgumentException("Máximo 20 claves de cada tipo.");
  Set<String> keys=new LinkedHashSet<>();for(String key:values){
   if(key==null||!key.strip().matches("[a-fA-F0-9]{64}"))throw new IllegalArgumentException("Cada clave debe tener 64 caracteres hexadecimales.");
   keys.add(key.strip().toLowerCase(Locale.ROOT));
  }return List.copyOf(keys);
 }
 private static String origin(String text){
  try{URI u=URI.create(text);String scheme=u.getScheme();
   if(scheme==null||!Set.of("http","https").contains(scheme.toLowerCase(Locale.ROOT))||u.getHost()==null||u.getRawUserInfo()!=null||u.getRawQuery()!=null||u.getRawFragment()!=null||!(u.getRawPath()==null||u.getRawPath().isEmpty()||u.getRawPath().equals("/"))||u.getPort()>65535||u.getPort()==0)throw new IllegalArgumentException();
   scheme=scheme.toLowerCase(Locale.ROOT);int port=u.getPort();boolean standard=port==-1||(scheme.equals("https")&&port==443)||(scheme.equals("http")&&port==80);
   return scheme+"://"+u.getHost().toLowerCase(Locale.ROOT)+(standard?"":":"+port);
  }catch(IllegalArgumentException e){throw new IllegalArgumentException("Usa la URL pública sin rutas, consultas ni fragmentos, por ejemplo http://localhost:8083 o https://examen.appanes.es.");}
 }
 private static String url(HttpServletRequest request,Config c){
  // A fixed configured origin avoids trusting Host/X-Forwarded-* supplied by a client.
  String prefix=c.publicUrl();String target;
  if(prefix.isEmpty())target=request.getRequestURL().toString();else target=prefix+request.getRequestURI();
  return target+(request.getQueryString()==null?"":"?"+request.getQueryString());
 }
 static String hash(String absoluteUrl,String key){
  try{return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest((absoluteUrl+key).getBytes(StandardCharsets.UTF_8)));}
  catch(NoSuchAlgorithmException e){throw new IllegalStateException(e);}
 }
 private static String header(HttpServletRequest request,String name){
  var values=Collections.list(request.getHeaders(name));
  return values.size()==1&&values.get(0).matches("[a-fA-F0-9]{64}")?values.get(0):null;
 }
 private static boolean sebSignal(HttpServletRequest request){return header(request,CK_HEADER)!=null||header(request,HEADER)!=null;}
 public Status status(HttpServletRequest request){
  Config c=config;String target=url(request,c);boolean ck=c.method().equals("CK");
  String name=ck?CK_HEADER:HEADER, value=header(request,name);
  boolean valid=false;
  if(value!=null){byte[] received=HexFormat.of().parseHex(value);
   for(String key:ck?c.configKeys():c.browserExamKeys())valid|=MessageDigest.isEqual(received,HexFormat.of().parseHex(hash(target,key)));
  }
  boolean present=request.getHeader(name)!=null;
  String message=valid?"Comprobación "+c.method()+" correcta.":!present?"No se ha recibido la cabecera "+c.method()+".":"La comprobación "+c.method()+" no coincide. Revisa la clave y la URL pública.";
  if(!c.required())message="SEB no obligatorio. "+message;
  return new Status(c.required(),present,valid,target,message,c.method(),c.required()&&!valid&&sebSignal(request));
 }
 public boolean allows(HttpServletRequest request){
  var st=status(request);if(!st.required()||st.verified())return true;
  var session=request.getSession(false);
  if(session==null||!sebSignal(request))return false;
  Object permit=session.getAttribute(StudentGate.KEY);
  return permit!=null&&permit.equals(session.getAttribute(EXCEPTION));
 }
 // An opaque sandbox may not send the exam session cookie. The capability resolves its
 // owner server-side; exceptional admission still requires a SEB signal on every request.
 public boolean allowsPreview(HttpServletRequest request,String owner){var st=status(request);return !st.required()||st.verified()||sebSignal(request)&&exceptionalPermits().contains(owner);}
 public static class Required extends RuntimeException {}
 public Invitation invite(String name,String reason){synchronized(admissions){
  String normalized=Admissions.normalize(name),why=reason==null?"":reason.strip();
  checkReady(config);
  if(!config.required()||!admissions.configuration().open())throw new IllegalArgumentException("La admisión extraordinaria requiere SEB obligatorio y admisiones abiertas.");
  if(!admissions.configuration().groups().stream().anyMatch(g->g.names().contains(normalized)))throw new IllegalArgumentException("El alumno no está en los grupos autorizados.");
  if(why.isEmpty()||why.length()>250||why.chars().anyMatch(Character::isISOControl))throw new IllegalArgumentException("Indica un motivo de hasta 250 caracteres.");
  var now=java.time.Instant.now();grants.values().removeIf(g->!g.expires().isAfter(now));
  byte[] bytes=new byte[9];new SecureRandom().nextBytes(bytes);String code=HexFormat.of().formatHex(bytes);
  var expires=now.plusSeconds(300);grants.put(normalized,new Grant(code,why,expires));return new Invitation(code,expires);
 }}
 public Set<String> exceptionalPermits(){synchronized(admissions){return Set.copyOf(exceptionalPermits);}}
 public List<ExceptionEntry> history(){synchronized(admissions){return List.copyOf(history);}}
 public Admissions.Active admit(HttpServletRequest request,String name,String code){synchronized(admissions){
  checkReady(config);
  boolean extra=config.required()&&!status(request).verified();
  String normalized=Admissions.normalize(name);Grant grant=extra?grants.get(normalized):null;
  if(extra&&(!sebSignal(request)||grant==null||!grant.expires().isAfter(java.time.Instant.now())||code==null||!grant.code().equals(code.strip().toLowerCase(Locale.ROOT))))throw new Required();
  var active=admissions.admit(name);
  if(extra){grants.remove(normalized);request.getSession(true).setAttribute(EXCEPTION,active.id());
   exceptionalPermits.add(active.id());var entry=new ExceptionEntry(active.name(),java.time.Instant.now(),grant.reason());history.addFirst(entry);org.slf4j.LoggerFactory.getLogger(SebSettings.class).info("Admisión extraordinaria SEB: {} · {} · {}",entry.name(),entry.at(),entry.reason());if(history.size()>200)history.removeLast();
  }
  return active;
 }}
}
