package es.aula.examen;
import org.springframework.web.bind.annotation.*;import org.springframework.web.multipart.MultipartFile;import org.springframework.http.*;import jakarta.servlet.http.HttpSession;import java.util.*;import java.io.*;
@RestController public class LinuxApi {
 private final LinuxLabs labs;private final TaskCatalog tasks;private final SubmissionStore store;
 public LinuxApi(LinuxLabs l,TaskCatalog t,SubmissionStore s){labs=l;tasks=t;store=s;}
 private String permit(HttpSession s){String id=(String)s.getAttribute(StudentGate.KEY);if(id==null)throw new JavaWorkspaces.Gone();return id;}
 public record Input(String terminal,long sequence,String data,Integer rows,Integer cols){}
 @PostMapping("/api/student/tasks/{task}/linux/start")public LinuxLabs.Screen start(@PathVariable String task,HttpSession s)throws IOException{return labs.start(permit(s),task);}
 @GetMapping("/api/student/tasks/{task}/linux/terminal")public LinuxLabs.Screen screen(@PathVariable String task,HttpSession s,@RequestParam(defaultValue="")String terminal,@RequestParam(defaultValue="0")long after){return labs.screen(permit(s),task,terminal,after);}
 @PostMapping("/api/student/tasks/{task}/linux/input")public Map<String,Long> input(@PathVariable String task,HttpSession s,@RequestBody Input input){return Map.of("sequence",labs.input(permit(s),task,input.terminal(),input.sequence(),input.data(),input.rows(),input.cols()));}
 @PostMapping("/api/student/tasks/{task}/linux/reset")public Map<String,Boolean> reset(@PathVariable String task,HttpSession s,@RequestParam(defaultValue="false")boolean restore)throws IOException{labs.reset(permit(s),task,restore);return Map.of("reset",true);}
 @GetMapping("/admin/api/tasks/{task}/linux-initial")public List<Map<String,Object>> initial(@PathVariable String task)throws IOException{byte[] bytes=tasks.linuxInitial(task);return bytes==null?List.of():List.of(Map.of("name","initial.zip","size",bytes.length,"entries",LinuxArchives.initial(bytes).stream().map(LinuxArchives.Item::path).toList()));}
 @GetMapping("/admin/api/tasks/{task}/linux-initial/download")public ResponseEntity<byte[]> download(@PathVariable String task)throws IOException{byte[] bytes=tasks.linuxInitial(task);return bytes==null?ResponseEntity.notFound().build():ResponseEntity.ok().contentType(MediaType.parseMediaType("application/zip")).header("Content-Disposition","attachment; filename=\"initial.zip\"").body(bytes);}
 @PostMapping("/admin/api/tasks/{task}/linux-initial")public Map<String,Boolean> initial(@PathVariable String task,@RequestParam("file")MultipartFile file)throws IOException{if(file.getSize()>LinuxArchives.MAX_BYTES)throw new IllegalArgumentException("ZIP inicial: máximo 10 MiB.");tasks.linuxInitial(task,file.getBytes());return Map.of("saved",true);}
 @DeleteMapping("/admin/api/tasks/{task}/linux-initial/initial.zip")public Map<String,Boolean> remove(@PathVariable String task)throws IOException{tasks.linuxInitial(task,null);return Map.of("deleted",true);}
 @GetMapping("/admin/api/deliveries/{id}/linux")public ResponseEntity<byte[]> bundle(@PathVariable String id)throws IOException{return ResponseEntity.ok().contentType(MediaType.parseMediaType("application/zip")).header("Content-Disposition","attachment; filename=\"entrega-"+id+"-linux.zip\"").body(store.linux(id));}
 @ExceptionHandler(LinuxLabs.Failure.class)public ResponseEntity<?> failure(LinuxLabs.Failure e){org.slf4j.LoggerFactory.getLogger(getClass()).warn("Incidencia en un laboratorio Linux",e);return ResponseEntity.status(503).body(Map.of("error",e.getMessage()));}
}
