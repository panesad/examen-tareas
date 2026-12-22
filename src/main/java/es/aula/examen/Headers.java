package es.aula.examen;
import jakarta.servlet.*;
import jakarta.servlet.http.*;
import java.io.IOException;
import org.springframework.stereotype.Component;
@Component
public class Headers implements Filter {
 private final LocalPreview preview;
 public Headers(LocalPreview preview){this.preview=preview;}
 public void doFilter(ServletRequest request,ServletResponse response,FilterChain chain) throws IOException,ServletException {
  String path=StudentGate.requestPath((HttpServletRequest)request);
  HttpServletResponse r=(HttpServletResponse)response;
  r.setHeader("Cache-Control","no-store");r.setHeader("X-Content-Type-Options","nosniff");r.setHeader("Referrer-Policy","no-referrer");
  if(path.matches("/admin/api/deliveries/[a-f0-9]{64}/correction"))r.setHeader("Content-Security-Policy","sandbox; default-src 'none'; style-src 'unsafe-inline'; img-src data:; base-uri 'none'; form-action 'none'");
  else if(path.matches("/api/student/tasks/[a-f0-9]{32}/network/simulator"))r.setHeader("Content-Security-Policy","default-src 'none'; script-src 'unsafe-inline'; style-src 'unsafe-inline'; img-src data: blob:; font-src data:; connect-src 'none'; worker-src blob:; frame-src 'self' blob: data:; object-src 'none'; base-uri 'none'; form-action 'none'; frame-ancestors 'self'");
  else if(path.equals("/linux-terminal.html"))r.setHeader("Content-Security-Policy","default-src 'self'; script-src 'self'; style-src 'self' 'unsafe-inline'; connect-src 'self'; img-src 'none'; frame-src 'none'; object-src 'none'; base-uri 'none'; form-action 'none'; frame-ancestors 'self'");
  else if(path.equals("/preview.html")) r.setHeader("Content-Security-Policy","default-src 'none'; script-src 'self' 'unsafe-inline'; style-src 'unsafe-inline'; img-src data:; font-src data:; connect-src 'none'; frame-src 'none'; object-src 'none'; base-uri 'none'; form-action 'none'; frame-ancestors 'self'");
  else if(path.startsWith("/lab-preview/"))r.setHeader("Content-Security-Policy","sandbox allow-scripts allow-forms; default-src 'none'; script-src 'unsafe-inline' 'self'; style-src 'unsafe-inline' 'self'; img-src 'self' data:; font-src 'self'; connect-src 'none'; frame-src 'none'; object-src 'none'; base-uri 'none'; form-action 'self'; frame-ancestors 'self'");
  else r.setHeader("Content-Security-Policy","default-src 'self'; script-src 'self'; style-src 'self'; connect-src 'self'; img-src 'self'; frame-src 'self'"+(path.equals("/")||path.equals("/index.html")?" blob:"+preview.frameSource():"")+"; object-src 'none'; base-uri 'none'; frame-ancestors 'none' ");
  chain.doFilter(request,response);
 }
}
