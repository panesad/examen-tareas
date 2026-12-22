package es.aula.examen;
import org.springframework.web.bind.annotation.*;import org.springframework.beans.factory.annotation.Value;import java.util.*;
@RestController public class AdminFeatures {private final boolean enabled;public AdminFeatures(@Value("${admin.local-tools:false}")boolean enabled){this.enabled=enabled;}@GetMapping("/admin/api/features")public Map<String,Boolean> features(){return Map.of("localTools",enabled);}}
