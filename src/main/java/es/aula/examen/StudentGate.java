package es.aula.examen;
import jakarta.servlet.*;
import jakarta.servlet.http.*;
import org.springframework.web.filter.OncePerRequestFilter;
import java.io.IOException;
public class StudentGate extends OncePerRequestFilter {
 public static final String KEY="studentPermit";private final Admissions admissions;
 public StudentGate(Admissions admissions){this.admissions=admissions;}
 public static boolean protectedPath(String path){return path.equals("/")||path.equals("/index.html")||(path.equals("/local-terminal.js")||path.equals("/linux-terminal.html")||path.equals("/linux-terminal.js")||path.equals("/network.js")||path.equals("/spring.js")||path.equals("/spring-database.js")||path.equals("/linux.js")||path.equals("/sql-analysis.js")||path.equals("/vendor/sql-analysis-worker.js")||path.equals("/web-analysis.js")||path.equals("/vendor/web-analysis-worker.js")||path.equals("/learning.js")||path.equals("/task-client.js")||(path.equals("/app.js")||path.equals("/execution.js")||path.equals("/input-lines.js")||path.equals("/editor-tools.js")||path.equals("/line-numbers.js"))||path.equals("/image-tools.js")||path.equals("/student-images.js")||path.equals("/java-files.js")||path.equals("/database.js")||path.equals("/sql-diagram.js")||path.equals("/sql.js"))||path.equals("/preview.html")||path.equals("/preview.js")||path.equals("/api/execute")||path.startsWith("/api/student/");}
 public static String requestPath(HttpServletRequest req){
  String path=req.getServletPath();if(path!=null&&!path.isEmpty())return path;
  String raw=req.getRequestURI().substring(req.getContextPath().length());
  try{return java.net.URI.create(raw).getPath();}catch(IllegalArgumentException e){return raw;}
 }
 @Override protected void doFilterInternal(HttpServletRequest req,HttpServletResponse res,FilterChain chain)throws ServletException,IOException{
  String path=requestPath(req);
  boolean protectedPath=protectedPath(path);
  if(protectedPath){HttpSession session=req.getSession(false);String id=session==null?null:(String)session.getAttribute(KEY);
   if(id==null||admissions.touch(id)==null){
    if(session!=null)session.removeAttribute(KEY);
    if(path.startsWith("/api/")){res.setStatus(401);res.setContentType("application/json");res.setCharacterEncoding("UTF-8");res.getWriter().write("{\"error\":\"Sesión no autorizada o caducada.\",\"redirect\":\"/entry.html\"}");}
    else res.sendRedirect(req.getContextPath()+"/entry.html");return;
   }
  }
  chain.doFilter(req,res);
 }
}
