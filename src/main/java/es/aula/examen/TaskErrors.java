package es.aula.examen;
import org.springframework.web.bind.annotation.*;import org.springframework.http.*;import java.util.*;
@RestControllerAdvice public class TaskErrors {
 @ExceptionHandler(TaskCatalog.Forbidden.class)public ResponseEntity<?> forbidden(){return ResponseEntity.status(403).body(Map.of("error","Esta tarea no está asignada a tu grupo."));}
 @ExceptionHandler(IllegalArgumentException.class)public ResponseEntity<?> invalid(IllegalArgumentException e){return ResponseEntity.badRequest().body(Map.of("error",e.getMessage()==null?"Datos no válidos.":e.getMessage()));}
 @ExceptionHandler(JavaWorkspaces.Gone.class)public ResponseEntity<?> gone(){return ResponseEntity.status(401).body(Map.of("error","Sesión cerrada.","redirect","/entry.html"));}
 @ExceptionHandler(TaskDrafts.Conflict.class)public ResponseEntity<?> conflict(){return ResponseEntity.status(409).body(Map.of("error","El trabajo cambió en otra ventana. Guarda y vuelve a revisar antes de enviar."));}
 @ExceptionHandler({Runner.Busy.class,TaskSql.Busy.class})public ResponseEntity<?> busy(){return ResponseEntity.status(429).body(Map.of("error","Hay una operación en curso. Reintenta en unos segundos."));}
 @ExceptionHandler(TaskSql.Unavailable.class)public ResponseEntity<?> sql(TaskSql.Unavailable e){return ResponseEntity.status(503).body(Map.of("error",e.getMessage()));}
 @ExceptionHandler(LinuxLabs.Failure.class)public ResponseEntity<?> linux(LinuxLabs.Failure e){org.slf4j.LoggerFactory.getLogger(getClass()).warn("Incidencia en un laboratorio Linux",e);return ResponseEntity.status(503).body(Map.of("error",e.getMessage()));}
 @ExceptionHandler(LocalTerminal.Failure.class)public ResponseEntity<?> local(LocalTerminal.Failure e){return ResponseEntity.status(e.getStatusCode()).body(Map.of("error",e.getReason()));}
 @ExceptionHandler(java.io.IOException.class)public ResponseEntity<?> io(){return ResponseEntity.status(500).body(Map.of("error","No se pudo guardar o leer el archivo. Comprueba los permisos y el espacio del servidor."));}
}
