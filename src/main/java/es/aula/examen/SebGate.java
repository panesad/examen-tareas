package es.aula.examen;
import jakarta.servlet.*;import jakarta.servlet.http.*;import org.springframework.web.filter.OncePerRequestFilter;import java.io.IOException;
/** Independent of login: entry and every student operation need a valid BEK request hash. */
public class SebGate extends OncePerRequestFilter {
 private final SebSettings settings;public SebGate(SebSettings s){settings=s;}
 @Override protected void doFilterInternal(HttpServletRequest req,HttpServletResponse res,FilterChain chain)throws ServletException,IOException{
  String path=StudentGate.requestPath(req);
  if(StudentGate.protectedPath(path)&&!settings.allows(req)){
   res.setHeader("Cache-Control","no-store");
   if(path.equals("/")||path.equals("/index.html")||path.equals("/preview.html")){res.sendRedirect(req.getContextPath()+"/entry.html?seb=required");return;}
   res.setStatus(403);res.setContentType("application/json");res.setCharacterEncoding("UTF-8");
   res.getWriter().write("{\"code\":\"SEB_REQUIRED\",\"error\":\"Esta aplicación exige Safe Exam Browser con la configuración autorizada. Revisa el diagnóstico de entrada o avisa al profesor.\",\"redirect\":\"/entry.html?seb=required\"}");return;
  }
  chain.doFilter(req,res);
 }
}
