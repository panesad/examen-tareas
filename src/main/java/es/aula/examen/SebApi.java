package es.aula.examen;
import jakarta.servlet.http.HttpServletRequest;import org.springframework.web.bind.annotation.*;import java.io.IOException;import java.util.Map;
@RestController public class SebApi {
 private final SebSettings settings;public SebApi(SebSettings s){settings=s;}
 @GetMapping("/admin/api/seb")public SebSettings.Config configuration(){return settings.configuration();}
 @PutMapping("/admin/api/seb")public Map<String,Boolean> update(@RequestBody SebSettings.Config c)throws IOException{settings.saveVerification(c);return Map.of("saved",true);}
 public record ExitPolicy(boolean lockOnExit){}
 @PutMapping("/admin/api/exam-exit-policy")public ExitPolicy exitPolicy(@RequestBody ExitPolicy value)throws IOException{settings.changeExitPolicy(value.lockOnExit());return new ExitPolicy(settings.lockOnExit());}
 public record Mode(String mode){}
 @PutMapping("/admin/api/exam-mode")public Mode changeMode(@RequestBody Mode mode)throws IOException{settings.changeMode(mode.mode());return new Mode(settings.examMode());}
 @GetMapping("/api/student/exam-mode")public Mode studentMode(){return new Mode(settings.examMode());}
 public record ExceptionRequest(String name,String reason){}
 @PostMapping("/admin/api/seb/exceptions")public SebSettings.Invitation invite(@RequestBody ExceptionRequest r){return settings.invite(r.name(),r.reason());}
 @GetMapping("/admin/api/seb/exceptions")public java.util.List<SebSettings.ExceptionEntry> history(){return settings.history();}
 @GetMapping("/api/seb-status")public SebSettings.Status status(HttpServletRequest req){return settings.status(req);}
}
