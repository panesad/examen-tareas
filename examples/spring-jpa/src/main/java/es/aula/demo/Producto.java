package es.aula.demo;
import jakarta.persistence.*;
import java.math.BigDecimal;
@Entity
@Table(name="productos")
public class Producto {
    @Id @GeneratedValue(strategy=GenerationType.IDENTITY)
    private Long id;
    @Column(nullable=false, length=80)
    private String nombre;
    @Column(nullable=false, precision=10, scale=2)
    private BigDecimal precio;
    protected Producto() {}
    public Producto(String nombre, BigDecimal precio) { this.nombre=nombre; this.precio=precio; }
    public Long getId() { return id; }
    public String getNombre() { return nombre; }
    public void setNombre(String nombre) { this.nombre=nombre; }
    public BigDecimal getPrecio() { return precio; }
    public void setPrecio(BigDecimal precio) { this.precio=precio; }
}
