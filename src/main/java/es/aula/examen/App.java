package es.aula.examen;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
@org.springframework.scheduling.annotation.EnableScheduling
@SpringBootApplication
public class App { public static void main(String[] args) { boolean multi=!java.util.Arrays.asList(args).contains("--classrooms.enabled=false")&&!"false".equalsIgnoreCase(System.getenv("CLASSROOMS_ENABLED"));ClassroomRuntime.enabled=multi;SpringApplication application=new SpringApplication(App.class);application.setDefaultProperties(java.util.Map.of("classrooms.enabled",multi));application.run(args); } }
