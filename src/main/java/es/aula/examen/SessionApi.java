package es.aula.examen;
import jakarta.servlet.http.*;
import org.springframework.web.bind.annotation.*;
import org.springframework.http.*;
import org.springframework.security.web.csrf.CsrfToken;
import java.util.*;
import java.io.IOException;
@RestController
public class SessionApi {
 private final SebSettings seb;private final Admissions admissions;private final SubmissionStore deliveries;public SessionApi(Admissions admissions,SubmissionStore deliveries,SebSettings seb){this.seb=seb;this.admissions=admissions;this.deliveries=deliveries;}
 @GetMapping("/api/csrf") public Map<String,String> csrf(CsrfToken token){return Map.of("headerName",token.getHeaderName(),"parameterName",token.getParameterName(),"token",token.getToken());}
 public record Name(String name,String exceptionCode){}
 @PostMapping("/api/entry") public ResponseEntity<?> entry(@RequestBody Name name,HttpServletRequest req){
  HttpSession old=req.getSession(false);
  if(old!=null){String id=(String)old.getAttribute(StudentGate.KEY);if(id!=null&&seb.allows(req)&&admissions.touch(id)!=null)return ResponseEntity.ok(Map.of("redirect","/"));}
  try{var active=seb.admit(req,name.name(),name.exceptionCode());HttpSession session=req.getSession(true);req.changeSessionId();session.setAttribute(StudentGate.KEY,active.id());return ResponseEntity.ok(Map.of("redirect","/"));}
  catch(SebSettings.Required e){return ResponseEntity.status(403).body(Map.of("code","SEB_REQUIRED","error","La comprobación SEB no coincide. Revisa el diagnóstico o solicita un código al profesor.","redirect","/entry.html?seb=required"));}
  catch(java.io.UncheckedIOException e){return ResponseEntity.status(500).body(Map.of("error","No se pudo crear la entrega inicial. Comprueba permisos y espacio en el servidor."));}
  catch(JavaWorkspaces.Gone e){return ResponseEntity.status(401).body(Map.of("error","La sesión se cerró durante la entrada. Vuelve a intentarlo."));}
  catch(IllegalArgumentException e){return ResponseEntity.badRequest().body(Map.of("error",e.getMessage()));}
 }
 @PostMapping("/api/student/heartbeat") public Map<String,Object> heartbeat(HttpSession session){var active=admissions.touch((String)session.getAttribute(StudentGate.KEY));if(active==null)throw new org.springframework.web.server.ResponseStatusException(HttpStatus.UNAUTHORIZED);return Map.of("name",active.name(),"group",active.group(),"remainingMillis",admissions.remainingMillis(active.id()));}
 @PostMapping("/api/student/leave") public Map<String,String> leave(HttpSession session){admissions.revoke((String)session.getAttribute(StudentGate.KEY));session.removeAttribute(StudentGate.KEY);return Map.of("redirect","/entry.html");}
 @GetMapping("/admin/api/state") public Map<String,Object> state(){return Map.of("config",admissions.configuration(),"sessions",admissions.sessions(),"sebExceptions",seb.exceptionalPermits(),"examMode",seb.examMode(),"lockOnExit",seb.lockOnExit());}
 public record Opening(boolean open){}
 @PutMapping("/admin/api/admissions-open") public Map<String,Boolean> opening(@RequestBody Opening value)throws IOException{synchronized(admissions){var c=admissions.configuration();seb.checkOpening(value.open());admissions.update(new Admissions.Config(c.maxSessions(),value.open(),c.groups(),c.timeoutSeconds(),c.sessionMinutes()));return Map.of("open",value.open());}}
 @PutMapping("/admin/api/session-settings") public ResponseEntity<?> sessionSettings(@RequestBody Admissions.Config value){synchronized(admissions){return config(new Admissions.Config(value.maxSessions(),admissions.configuration().open(),value.groups(),value.timeoutSeconds(),value.sessionMinutes()));}}
 @PutMapping("/admin/api/config") public ResponseEntity<?> config(@RequestBody Admissions.Config config){try{synchronized(admissions){seb.checkOpening(config.open());admissions.update(config);}return ResponseEntity.ok(Map.of("saved",true));}catch(IllegalArgumentException e){return ResponseEntity.badRequest().body(Map.of("error",e.getMessage()));}catch(IOException e){return ResponseEntity.status(500).body(Map.of("error","No se pudo guardar el archivo. La configuración anterior sigue vigente."));}}
 @PostMapping("/admin/api/revoke/{id}")public Map<String,Boolean> revoke(@PathVariable String id){admissions.revoke(id);return Map.of("revoked",true);}
 @PostMapping("/admin/api/revoke-all")public Map<String,Boolean> revokeAll(){admissions.revokeAll();return Map.of("revoked",true);}
}
