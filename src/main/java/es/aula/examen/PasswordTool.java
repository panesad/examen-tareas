package es.aula.examen;
import java.io.*;
import java.nio.file.*;
import java.nio.file.attribute.PosixFilePermissions;
import java.util.*;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
public class PasswordTool {
 public static void main(String[] args)throws Exception {
  Console console=System.console();if(console==null)throw new IllegalStateException("Ejecuta desde una terminal interactiva.");
  Path file=Path.of(args.length>0?args[0]:"config/admin.properties").toAbsolutePath();
  char[] first=console.readPassword("Nueva contraseña de administración (12 caracteres o más): "),second=console.readPassword("Repite la contraseña: ");
  try{if(first==null||second==null||first.length<12||first.length>60||!Arrays.equals(first,second))throw new IllegalArgumentException("Contraseñas distintas o longitud fuera de 12–60 caracteres.");
   Files.createDirectories(file.getParent());Path temp=Files.createTempFile(file.getParent(),"admin-",".tmp");
   try{Files.setPosixFilePermissions(temp,PosixFilePermissions.fromString("rw-------"));Properties props=new Properties();props.setProperty("passwordHash",new BCryptPasswordEncoder(12).encode(new String(first)));try(var out=Files.newOutputStream(temp)){props.store(out,"Credenciales de administración");}Files.move(temp,file,StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING);}finally{Files.deleteIfExists(temp);}
   console.printf("Credenciales guardadas. Usuario: admin. Reinicia la aplicación si estaba abierta.%n");
  }finally{if(first!=null)Arrays.fill(first,' ');if(second!=null)Arrays.fill(second,' ');}
 }
}
