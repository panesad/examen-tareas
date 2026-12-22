package es.aula.examen;
import org.springframework.web.filter.OncePerRequestFilter;import jakarta.servlet.*;import jakarta.servlet.http.*;import java.io.IOException;
public class TaskAccessGate extends OncePerRequestFilter {
 private final TaskCatalog tasks;public TaskAccessGate(TaskCatalog tasks){this.tasks=tasks;}
 @Override protected void doFilterInternal(HttpServletRequest req,HttpServletResponse res,FilterChain chain)throws ServletException,IOException{
  String path=StudentGate.requestPath(req),prefix="/api/student/tasks/";
  if(path.startsWith(prefix)){String task=path.substring(prefix.length()).split("/",2)[0];var session=req.getSession(false);try{tasks.authorized(session==null?null:(String)session.getAttribute(StudentGate.KEY),task);}catch(TaskCatalog.Forbidden e){res.setStatus(403);res.setContentType("application/json;charset=UTF-8");res.getWriter().write("{\"error\":\"Esta tarea no está asignada a tu grupo.\"}");return;}catch(JavaWorkspaces.Gone e){res.setStatus(401);res.setContentType("application/json;charset=UTF-8");res.getWriter().write("{\"error\":\"Sesión cerrada.\",\"redirect\":\"/entry.html\"}");return;}}
  chain.doFilter(req,res);
 }
}
