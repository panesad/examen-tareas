package es.aula.demo;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
@Controller
public class SaludoController {
    @GetMapping("/")
    public String inicio(Model model) {
        model.addAttribute("saludo", "Hola desde Spring");
        return "inicio";
    }
    @PostMapping("/saludar")
    public String saludar(@RequestParam(defaultValue="alumno") String nombre, Model model) {
        model.addAttribute("saludo", "Hola, " + nombre);
        return "inicio";
    }
}
