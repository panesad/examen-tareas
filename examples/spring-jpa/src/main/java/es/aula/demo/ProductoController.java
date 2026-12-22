package es.aula.demo;
import java.math.BigDecimal;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.*;
@Controller
public class ProductoController {
    private final ProductoRepository productos;
    public ProductoController(ProductoRepository productos) { this.productos=productos; }
    @GetMapping("/")
    public String inicio(Model model) {
        model.addAttribute("productos",productos.findAll());
        return "inicio";
    }
    @PostMapping("/guardar")
    public String guardar(@RequestParam String nombre, @RequestParam BigDecimal precio) {
        productos.save(new Producto(nombre,precio));
        return "redirect:/";
    }
    @PostMapping("/eliminar")
    public String eliminar(@RequestParam Long id) {
        productos.deleteById(id);
        return "redirect:/";
    }
}
