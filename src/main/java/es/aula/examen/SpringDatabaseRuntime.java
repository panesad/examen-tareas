package es.aula.examen;
import java.io.*;import java.nio.file.*;import java.nio.file.attribute.PosixFilePermissions;import java.util.*;
/** Resources owned by one running container, not by a worker thread. The SQL space outlives this bridge. */
final class SpringDatabaseRuntime implements AutoCloseable {
 private TaskSql.SpringAccess access;private SqlTunnel tunnel;private Path directory;private boolean closed;
 SpringDatabaseRuntime(TaskSql database,String permit,String task,String ddl)throws IOException{
  try{access=database.spring(permit,task);directory=Files.createTempDirectory("spring-db-");Files.setPosixFilePermissions(directory,PosixFilePermissions.fromString("rwx------"));tunnel=new SqlTunnel(directory.resolve("db"));var values=new LinkedHashMap<>(access.environment());values.put("AULA_DB_SOCKET","/bridge/db/mysql.sock");values.put("AULA_DB_ENABLED","1");values.put("AULA_JPA_DDL",ddl);Path env=directory.resolve("environment");Files.createFile(env,PosixFilePermissions.asFileAttribute(PosixFilePermissions.fromString("rw-------")));var text=new StringBuilder();values.forEach((k,v)->text.append(k).append('=').append(v).append('\n'));Files.writeString(env,text.toString());}
  catch(IOException|RuntimeException e){close();throw e;}
 }
 List<String> arguments(){return List.of("--volume",directory+":/bridge:ro","--env-file",directory.resolve("environment").toString());}
 @Override public String toString(){return "SpringDatabaseRuntime[credenciales privadas]";}
 @Override public synchronized void close(){if(closed)return;closed=true;if(tunnel!=null)tunnel.close();if(access!=null)access.close();if(directory!=null)try(var stream=Files.walk(directory)){for(Path p:stream.sorted(Comparator.reverseOrder()).toList())Files.deleteIfExists(p);}catch(IOException e){org.slf4j.LoggerFactory.getLogger(getClass()).warn("No se pudo eliminar una carpeta temporal de conexión Spring.");}}
}
