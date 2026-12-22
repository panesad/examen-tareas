package es.aula.examen;
import org.springframework.web.bind.annotation.*;import org.springframework.beans.factory.annotation.Value;import java.util.*;
@RestController public class ClassroomInfo {
 @Value("${classrooms.id:principal}")private String id;
 @GetMapping("/api/classroom")public Map<String,Object> info(){var c=ClassroomRuntime.catalog;var room=c==null?null:c.room(id);return Map.of("id",id,"name",room==null?"Aula Código":room.name(),"types",room==null?ClassroomCatalog.TYPES:room.types(),"globalLimits",ClassroomRuntime.configured());}
}
