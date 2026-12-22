package es.aula.examen;
import java.nio.file.*;
import java.util.*;
import java.io.*;
import org.springframework.context.annotation.*;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.core.userdetails.*;
import org.springframework.security.provisioning.InMemoryUserDetailsManager;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.csrf.CsrfFilter;
import org.springframework.security.web.util.matcher.AntPathRequestMatcher;
@Configuration
public class SecurityConfig {
 @Bean UserDetailsService admins(@Value("${admin.credentials-file:config/admin.properties}")String file)throws IOException {
  Properties props=new Properties();try(var input=Files.newInputStream(Path.of(file))){props.load(input);}
  String hash=props.getProperty("passwordHash","");
  if(!hash.matches("\\$2[aby]\\$\\d{2}\\$[./A-Za-z0-9]{53}"))throw new IllegalStateException("Configura la contraseña con scripts/setup-admin.sh antes de arrancar.");
  return new InMemoryUserDetailsManager(User.withUsername("admin").password(hash).roles("ADMIN").build());
 }
 @Bean BCryptPasswordEncoder passwords(){return new BCryptPasswordEncoder();}
 @Bean SecurityFilterChain security(HttpSecurity http,Admissions admissions,SebSettings seb,TaskCatalog tasks)throws Exception{
  http.csrf(c->c.ignoringRequestMatchers(new AntPathRequestMatcher("/lab-preview/**")));
  http.authorizeHttpRequests(a->a.requestMatchers("/admin/login.html","/admin/login.js","/admin/login").permitAll().requestMatchers("/admin/**").hasRole("ADMIN").anyRequest().permitAll())
   .formLogin(f->f.loginPage("/admin/login.html").loginProcessingUrl("/admin/login").defaultSuccessUrl("/admin/panel.html",true).failureUrl("/admin/login.html?error"))
   .logout(l->l.logoutRequestMatcher(new AntPathRequestMatcher("/admin/logout","POST")).addLogoutHandler((req,res,auth)->{var session=req.getSession(false);if(session!=null)admissions.revoke((String)session.getAttribute(StudentGate.KEY));}).logoutSuccessUrl("/admin/login.html"))
   .requestCache(c->c.disable())
   .exceptionHandling(e->e.authenticationEntryPoint((req,res,ex)->{if(req.getRequestURI().substring(req.getContextPath().length()).startsWith("/admin/api/")){res.setStatus(401);res.setContentType("application/json");res.setCharacterEncoding("UTF-8");res.getWriter().write("{\"error\":\"Inicia sesión como administrador.\"}");}else res.sendRedirect(req.getContextPath()+"/admin/login.html");}))
   .addFilterBefore(new TaskAccessGate(tasks),CsrfFilter.class)
   .addFilterBefore(new StudentGate(admissions),TaskAccessGate.class)
   .addFilterBefore(new SebGate(seb),StudentGate.class);
  // La cabecera CSP de vista previa controla qué página puede incrustarla.
  http.headers(h->h.frameOptions(f->f.disable()));
  return http.build();
 }
}
