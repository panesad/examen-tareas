package es.aula.examen;
import org.springframework.stereotype.Component;import org.springframework.beans.factory.annotation.Value;
import java.util.*;import java.nio.file.*;import java.sql.*;
@Component public class PrivateSqlSettings {
 final Properties p=new Properties();final String prefix;private final String problem;
 public PrivateSqlSettings(@Value("${tasks.sql.credentials-file:config/task-sql.properties}")String file){String error="";try{try(var in=Files.newInputStream(Path.of(file))){p.load(in);}if(!p.getProperty("prefix","").matches("et[a-f0-9]{8}(a[a-f0-9]{4})?")||!p.getProperty("user","").equals(p.getProperty("prefix","").substring(0,10)+"admin")||p.getProperty("password","").isBlank())throw new IllegalArgumentException();}catch(Exception e){error="Configura SQL con scripts/setup-task-sql.sh y reinicia la aplicación.";}prefix=p.getProperty("prefix","");problem=error;}
 public boolean configured(){return problem.isEmpty();}public String problem(){return problem;}
 public Connection admin()throws SQLException{if(!configured())throw new SQLException(problem);return open("",p.getProperty("user"),p.getProperty("password"));}
 public Connection open(String db,String user,String password)throws SQLException{if(!db.isEmpty()&&!db.matches(prefix+"[a-z0-9]+"))throw new SQLException("Base no permitida.");Properties credentials=new Properties();credentials.setProperty("user",user);credentials.setProperty("password",password);return DriverManager.getConnection("jdbc:mysql://127.0.0.1:3306/"+db+"?allowMultiQueries=false&allowLoadLocalInfile=false&connectTimeout=3000&socketTimeout=10000&sslMode=DISABLED&allowPublicKeyRetrieval=true&characterEncoding=UTF-8&queryTimeoutKillsConnection=true&maxAllowedPacket=2097152",credentials);}
}
