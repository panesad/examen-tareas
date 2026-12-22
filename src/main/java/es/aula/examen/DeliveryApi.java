package es.aula.examen;
import org.springframework.web.bind.annotation.*;import org.springframework.http.*;import org.springframework.web.multipart.MultipartFile;import jakarta.servlet.http.HttpSession;import java.io.*;import java.nio.charset.StandardCharsets;import java.util.*;
@RestController public class DeliveryApi {
 private final SubmissionStore store;public DeliveryApi(SubmissionStore store){this.store=store;}
 public record Selection(List<String> ids){}
 public record Restore(long revision){}
 @PostMapping("/api/student/tasks/{task}/restore")public TaskDrafts.Draft restore(HttpSession session,@PathVariable String task,@RequestBody Restore r)throws IOException{return store.restore((String)session.getAttribute(StudentGate.KEY),task,r.revision());}
 @PostMapping("/admin/api/deliveries/{id}/unlock")public Map<String,Boolean> unlock(@PathVariable String id)throws IOException{store.unlock(id);return Map.of("unlocked",true);}
 @PostMapping("/admin/api/deliveries/{id}/lock")public Map<String,Boolean> lock(@PathVariable String id)throws IOException{store.lock(id);return Map.of("locked",true);}
 @GetMapping("/admin/api/deliveries/{id}/metadata")public Map<String,Boolean> metadata(@PathVariable String id)throws IOException{store.get(id);return Map.of("unlocked",store.resumable(id),"correction",store.hasCorrection(id));}
 @GetMapping("/admin/api/deliveries/{id}/hash")public ResponseEntity<byte[]> hash(@PathVariable String id)throws IOException{return ResponseEntity.ok().contentType(new MediaType("text","plain",StandardCharsets.UTF_8)).header("Content-Disposition","attachment; filename=\"entrega-"+id+".sha256.txt\"").body(store.hash(id).getBytes(StandardCharsets.UTF_8));}
 @PostMapping("/admin/api/deliveries/{id}/correction")public Map<String,Boolean> upload(@PathVariable String id,@RequestParam("file")MultipartFile file)throws IOException{if(file.getSize()>2*1024*1024||file.getOriginalFilename()==null||!file.getOriginalFilename().toLowerCase(Locale.ROOT).matches(".*\\.html?"))throw new IllegalArgumentException("Sube HTML UTF-8 de hasta 2 MiB.");store.correction(id,file.getBytes());return Map.of("saved",true);}
 @DeleteMapping("/admin/api/deliveries/{id}/correction")public Map<String,Boolean> delete(@PathVariable String id)throws IOException{store.correction(id,null);return Map.of("deleted",true);}
 @GetMapping("/admin/api/deliveries/{id}/correction")public ResponseEntity<byte[]> correction(@PathVariable String id,@RequestParam(defaultValue="false")boolean download)throws IOException{return ResponseEntity.ok().contentType(new MediaType("text","html",StandardCharsets.UTF_8)).header("Content-Security-Policy","sandbox; default-src 'none'; style-src 'unsafe-inline'; img-src data:; base-uri 'none'; form-action 'none'").header("X-Content-Type-Options","nosniff").header("Content-Disposition",(download?"attachment":"inline")+"; filename=\"correccion-"+id+".html\"").body(store.correction(id));}
}
