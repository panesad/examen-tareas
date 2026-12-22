package es.aula.examen;
import jakarta.servlet.*;import jakarta.servlet.http.*;import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;import org.springframework.boot.web.servlet.FilterRegistrationBean;import org.springframework.context.annotation.*;import org.springframework.core.Ordered;import com.fasterxml.jackson.databind.*;import com.fasterxml.jackson.databind.node.*;import java.net.*;import java.net.http.*;import java.io.*;import java.nio.charset.StandardCharsets;import java.time.Duration;import java.util.*;import java.util.regex.*;
@Configuration @ConditionalOnProperty(name="classrooms.enabled",havingValue="true")
public class ClassroomGateway {
 @Bean FilterRegistrationBean<Filter> classroomProxyFilter(ClassroomCatalog catalog,ObjectMapper mapper){var registration=new FilterRegistrationBean<Filter>(new Gateway(catalog,mapper));registration.setOrder(Ordered.HIGHEST_PRECEDENCE+50);registration.addUrlPatterns("/*");return registration;}
 static final class Gateway implements Filter {
  private final java.util.concurrent.Semaphore requests=new java.util.concurrent.Semaphore(32);
  private final ClassroomCatalog catalog;private final ObjectMapper mapper;private final HttpClient http=HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).followRedirects(HttpClient.Redirect.NEVER).build();
  private static final Pattern ROUTE=Pattern.compile("^/aula/([a-z][a-z0-9-]{0,39})(/.*)?$");private static final Set<String> HOP=Set.of("connection","keep-alive","proxy-authenticate","proxy-authorization","te","trailer","transfer-encoding","upgrade","host","content-length","expect","accept-encoding");
  Gateway(ClassroomCatalog catalog,ObjectMapper mapper){this.catalog=catalog;this.mapper=mapper;}
  private boolean internal(HttpServletRequest req){return catalog.secret().equals(req.getHeader("X-Aula-Internal"))&&(req.getRemoteAddr().equals("127.0.0.1")||req.getRemoteAddr().equals("::1"));}
  public void doFilter(ServletRequest request,ServletResponse response,FilterChain chain)throws IOException,ServletException{
   var req=(HttpServletRequest)request;var res=(HttpServletResponse)response;
   if(internal(req)){if(catalog.initialRestorePending()){res.sendError(503,"Reinicia la aplicación para completar la importación del aula principal.");return;}stamp(req);chain.doFilter(req,res);return;}
   String raw=req.getRequestURI();var match=ROUTE.matcher(raw);
   if(!match.matches()){
    if(raw.startsWith("/aula/")){res.sendError(404);return;}
    if(!raw.startsWith("/aulas")&&!raw.equals("/api/csrf")&&!raw.equals("/aula-context.js")){if(catalog.initialRestorePending()&&(StudentGate.protectedPath(StudentGate.requestPath(req))||raw.startsWith("/admin/")||raw.startsWith("/entry"))){res.sendError(503,"Reinicia la aplicación para completar la importación del aula principal.");return;}var initial=catalog.room("principal");if(initial!=null&&!initial.enabled()&&(StudentGate.protectedPath(StudentGate.requestPath(req))||raw.startsWith("/admin/")||raw.startsWith("/entry"))){res.sendError(404);return;}stamp(req);}
    chain.doFilter(req,res);return;
   }
   var room=catalog.room(match.group(1));if(room==null||!room.enabled()){res.sendError(404);return;}String suffix=match.group(2);if(suffix==null){res.setStatus(302);res.setHeader("Location",raw+"/");return;}
   try{String decoded=URLDecoder.decode(suffix,StandardCharsets.UTF_8);if(decoded.contains("\\")||decoded.contains(";")||decoded.contains("//")||decoded.chars().anyMatch(Character::isISOControl)||Arrays.stream(decoded.split("/")).anyMatch(p->p.equals(".")||p.equals(".."))||raw.toLowerCase(Locale.ROOT).matches(".*%(2f|5c|25).*")){res.sendError(400);return;}}catch(IllegalArgumentException e){res.sendError(400);return;}
   if(suffix.startsWith("/aulas")||suffix.startsWith("/aula/")){res.sendError(404);return;}
   if(room.initial()&&catalog.initialRestorePending()){res.sendError(503,"Reinicia la aplicación para completar la importación del aula principal.");return;}String prefix="/aula/"+room.slug();if(suffix.equals("/admin")||suffix.equals("/admin/")){res.setStatus(302);res.setHeader("Location",prefix+"/admin/panel.html");return;}if(!requests.tryAcquire()){res.sendError(503,"Demasiadas peticiones simultáneas. Reintenta.");return;}try{int port;try{port=catalog.port(room);}catch(RuntimeException e){res.setStatus(503);res.setContentType("application/json;charset=UTF-8");mapper.writeValue(res.getOutputStream(),Map.of("error","No se pudo abrir el aula. El administrador debe revisar el servidor."));return;}
   String target="http://127.0.0.1:"+port+(room.initial()?suffix:raw)+(req.getQueryString()==null?"":"?"+req.getQueryString());
   try{
    var builder=HttpRequest.newBuilder(URI.create(target)).timeout(Duration.ofSeconds(150));
    for(String name:Collections.list(req.getHeaderNames())){String lower=name.toLowerCase(Locale.ROOT);if(HOP.contains(lower)||lower.startsWith("x-forwarded-")||lower.equals("forwarded")||lower.equals("x-aula-internal"))continue;for(String value:Collections.list(req.getHeaders(name)))builder.header(name,value);}
    builder.header("X-Aula-Internal",catalog.secret());builder.header("X-Forwarded-Proto",req.getScheme());builder.header("X-Forwarded-Host",req.getServerName()+((req.getScheme().equals("https")&&req.getServerPort()==443||req.getScheme().equals("http")&&req.getServerPort()==80)?"":":"+req.getServerPort()));if(room.initial())builder.header("X-Forwarded-Prefix",prefix);
    String method=req.getMethod();boolean body=!Set.of("GET","HEAD").contains(method);if(req.getContentLengthLong()>11L*1024*1024){res.sendError(413);return;}builder.method(method,body?HttpRequest.BodyPublishers.ofInputStream(()->{try{return req.getInputStream();}catch(IOException e){throw new UncheckedIOException(e);}}):HttpRequest.BodyPublishers.noBody());
    var reply=http.send(builder.build(),HttpResponse.BodyHandlers.ofInputStream());res.setStatus(reply.statusCode());
    for(var entry:reply.headers().map().entrySet()){String key=entry.getKey();if(HOP.contains(key.toLowerCase(Locale.ROOT)))continue;for(String value:entry.getValue()){if(key.equalsIgnoreCase("location"))value=classroomLocation(value,prefix,req);res.addHeader(key,value);}}
    if(method.equals("HEAD")){reply.body().close();return;}
    String type=reply.headers().firstValue("content-type").orElse("");
    try(var in=reply.body()){
     if(type.contains("application/json")){byte[] bytes=in.readAllBytes();JsonNode node=mapper.readTree(bytes);rewrite(node,prefix);res.getOutputStream().write(mapper.writeValueAsBytes(node));}
     else if(type.contains("text/html")){String html=new String(in.readAllBytes(),StandardCharsets.UTF_8);Pattern links=Pattern.compile("(?i)((?:src|href|action|poster)\\s*=\\s*[\\\"'])/(?!/|aula/)");html=links.matcher(html).replaceAll("$1"+prefix+"/");res.getOutputStream().write(html.getBytes(StandardCharsets.UTF_8));}
     else in.transferTo(res.getOutputStream());
    }
   }catch(InterruptedException e){Thread.currentThread().interrupt();if(!res.isCommitted())res.sendError(503);}catch(Exception e){org.slf4j.LoggerFactory.getLogger(getClass()).warn("No se pudo completar una petición del aula {}",room.slug());if(!res.isCommitted()){res.resetBuffer();res.setStatus(502);res.setContentType("application/json;charset=UTF-8");mapper.writeValue(res.getOutputStream(),Map.of("error","El aula no ha respondido. Reintenta o avisa al administrador."));}}
   }finally{requests.release();}
  }
  private String classroomLocation(String value,String prefix,HttpServletRequest req){
   try{URI u=URI.create(value);if(u.isAbsolute()){int port=u.getPort()<0?("https".equalsIgnoreCase(u.getScheme())?443:80):u.getPort();if(!req.getScheme().equalsIgnoreCase(u.getScheme())||!req.getServerName().equalsIgnoreCase(u.getHost())||req.getServerPort()!=port)return value;value=u.getRawPath()+(u.getRawQuery()==null?"":"?"+u.getRawQuery())+(u.getRawFragment()==null?"":"#"+u.getRawFragment());}
   }catch(IllegalArgumentException e){return value;}
   return value.startsWith("/")&&!value.startsWith("//")&&!value.equals(prefix)&&!value.startsWith(prefix+"/")?prefix+value:value;
  }
  private void stamp(HttpServletRequest req){var room=catalog.room("principal");var session=req.getSession(false);if(room==null||session==null)return;Integer version=(Integer)session.getAttribute("aulaPasswordVersion");if(version!=null&&version!=room.passwordVersion())session.removeAttribute("SPRING_SECURITY_CONTEXT");session.setAttribute("aulaPasswordVersion",room.passwordVersion());}
  private void rewrite(JsonNode node,String prefix){if(node instanceof ObjectNode object){var names=new ArrayList<String>();object.fieldNames().forEachRemaining(names::add);for(String key:names){JsonNode value=object.get(key);if(Set.of("redirect","url","preview","adminUrl","src").contains(key)&&value.isTextual()&&value.asText().startsWith("/")&&!value.asText().startsWith("//")&&!value.asText().startsWith(prefix+"/"))object.put(key,prefix+value.asText());else rewrite(value,prefix);}}else if(node instanceof ArrayNode array)for(var value:array)rewrite(value,prefix);}
 }
}
