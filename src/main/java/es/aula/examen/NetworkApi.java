package es.aula.examen;
import org.springframework.web.bind.annotation.*;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.*;
import org.springframework.web.multipart.MultipartFile;
import java.util.*;
import java.io.*;
import java.nio.file.*;
import java.nio.charset.StandardCharsets;

@RestController public class NetworkApi {
 private final TaskCatalog tasks;private final SubmissionStore deliveries;private final Path engine;
 public NetworkApi(TaskCatalog tasks,SubmissionStore deliveries,@Value("${network.engine-file:config/network-engine/index.html}")String engine){this.tasks=tasks;this.deliveries=deliveries;this.engine=Path.of(engine).toAbsolutePath();}
 @GetMapping("/admin/api/tasks/{task}/network-initial")public List<Map<String,Object>> initial(@PathVariable String task)throws IOException{tasks.require(task,"network");if(!tasks.hasNetworkInitial(task))return List.of();String document=tasks.networkInitial(task);return List.of(Map.of("name","initial.json","size",document.length(),"document",document));}
 @PostMapping("/admin/api/tasks/{task}/network-initial")public Map<String,Boolean> upload(@PathVariable String task,@RequestParam("file")MultipartFile file)throws IOException{if(file.getSize()>2*1024*1024)throw new IllegalArgumentException("Archivo de redes: máximo 2 MiB UTF-8 y 512 Ki caracteres.");String text;try{text=StandardCharsets.UTF_8.newDecoder().decode(java.nio.ByteBuffer.wrap(file.getBytes())).toString();}catch(java.nio.charset.CharacterCodingException e){throw new IllegalArgumentException("El archivo de redes debe ser texto UTF-8.");}tasks.networkInitial(task,text);return Map.of("saved",true);}
 @DeleteMapping("/admin/api/tasks/{task}/network-initial/initial.json")public Map<String,Boolean> remove(@PathVariable String task)throws IOException{tasks.networkInitial(task,null);return Map.of("deleted",true);}
 @GetMapping("/admin/api/tasks/{task}/network-initial/download")public ResponseEntity<String> download(@PathVariable String task)throws IOException{return ResponseEntity.ok().contentType(MediaType.APPLICATION_JSON).header("Content-Disposition","attachment; filename=\"initial.netsim.json\"").body(tasks.networkInitial(task));}
 @GetMapping("/api/student/tasks/{task}/network/simulator")public ResponseEntity<?> simulator(@PathVariable String task)throws IOException{tasks.require(task,"network");if(!Files.isRegularFile(engine))return ResponseEntity.status(503).contentType(MediaType.TEXT_HTML).body("<!doctype html><meta charset=\"utf-8\"><p>El profesor debe preparar el simulador con scripts/setup-network.sh.</p>");if(Files.size(engine)>16*1024*1024)throw new IOException("Motor de redes no válido.");return ResponseEntity.ok().contentType(MediaType.TEXT_HTML).body(new org.springframework.core.io.FileSystemResource(engine));}
 @GetMapping("/admin/api/deliveries/{id}/network")public ResponseEntity<byte[]> network(@PathVariable String id)throws IOException{return ResponseEntity.ok().contentType(MediaType.parseMediaType("application/zip")).header("Content-Disposition","attachment; filename=\"entrega-"+id+"-redes.zip\"").body(deliveries.network(id));}
}
