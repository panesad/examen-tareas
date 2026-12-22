package es.aula.examen;
import org.springframework.web.bind.annotation.*;import java.util.*;
@RestController @RequestMapping("/admin/api/mail")public class MailApi {
 private final DeliveryMail mail;public MailApi(DeliveryMail mail){this.mail=mail;}
 public record Request(List<String> ids,String kind,Map<String,String> fingerprints){}
 @GetMapping public Map<String,Boolean> state(){return Map.of("configured",mail.configured());}
 @PostMapping("/preview")public List<DeliveryMail.Item> preview(@RequestBody Request r)throws Exception{return mail.preview(r.ids(),r.kind());}
 @PostMapping("/send")public Map<String,String> send(@RequestBody Request r)throws Exception{return Map.of("job",mail.send(r.ids(),r.kind(),r.fingerprints()));}
 @GetMapping("/jobs/{id}")public DeliveryMail.Job job(@PathVariable String id){return mail.job(id);}
}
