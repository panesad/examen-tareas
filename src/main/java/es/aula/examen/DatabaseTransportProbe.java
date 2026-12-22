package es.aula.examen;
import java.net.*;import java.nio.file.*;import java.io.*;import java.util.*;import java.util.concurrent.*;
/** Teacher preflight: checks the actual network=none transport without SQL credentials or databases. */
public final class DatabaseTransportProbe {
 public static void main(String[] args)throws Exception{
  String podman=System.getenv().getOrDefault("PODMAN","podman");
  String[] images={System.getenv().getOrDefault("JAVA_IMAGE","localhost/examen-java:3"),System.getenv().getOrDefault("PYTHON_IMAGE","localhost/examen-python:4"),System.getenv().getOrDefault("SPRING_IMAGE","localhost/examen-spring:2")};
  Path dir=Files.createTempDirectory("aula-db-probe-");
  try(var echo=new ServerSocket(0,4,InetAddress.getByName("127.0.0.1"));var tunnel=new SqlTunnel(dir,new InetSocketAddress("127.0.0.1",echo.getLocalPort()))){
   Thread accept=new Thread(()->{while(!echo.isClosed())try{Socket s=echo.accept();Thread t=new Thread(()->{try(s){byte[] b=new byte[1024];int n;while((n=s.getInputStream().read(b))!=-1){s.getOutputStream().write(b,0,n);s.getOutputStream().flush();}}catch(IOException ignored){}});t.setDaemon(true);t.start();}catch(IOException ignored){}},"db-probe-echo");accept.setDaemon(true);accept.start();
   for(int i=0;i<images.length;i++){
    String name="aula-db-probe-"+UUID.randomUUID();
    String check=i==0?"import zipfile\nassert 'com/mysql/cj/jdbc/Driver.class' in zipfile.ZipFile('/opt/mysql-connector-j.jar').namelist()\n":i==1?"import mysql.connector\n":"import zipfile,glob\nassert 'com/mysql/cj/jdbc/Driver.class' in zipfile.ZipFile(glob.glob('/opt/lib/mysql-connector-j-*.jar')[0]).namelist()\n";
    String code=check+"import runpy, threading, socket, time, os\nthreading.Thread(target=lambda: runpy.run_path('/opt/aula-db-proxy.py',run_name='__main__'),daemon=True).start()\nfor _ in range(100):\n if os.path.exists('/tmp/aula-db-ready'): break\n time.sleep(.05)\nwith socket.create_connection(('127.0.0.1',13306),timeout=3) as c:\n c.sendall(b'AULA-DB-TRANSPORT')\n result=b''\n while len(result)<17: result+=c.recv(17-len(result))\n assert result==b'AULA-DB-TRANSPORT',result\nprint('Canal local y conector correctos')\n";
    var command=new ArrayList<>(List.of(podman,"run","--rm","--name",name,"--pull=never","--network=none","--read-only","--cap-drop=ALL","--security-opt=no-new-privileges",i==2?"--userns=keep-id:uid=1001,gid=1001":"--userns=keep-id","--memory=128m","--pids-limit=32","--tmpfs=/tmp:rw,nosuid,nodev,size=8m,mode=1777","--volume",dir+":/bridge:ro","--env","AULA_DB_SOCKET=/bridge/mysql.sock","--env","AULA_DB_PORT=13306","--entrypoint=python3",images[i],"-I","-B","-c",code));
    if(i==2)command.addAll(command.indexOf("--memory=128m"),List.of("--user","1001:1001"));
    try{var process=new ProcessBuilder(command).inheritIO().start();if(!process.waitFor(25,TimeUnit.SECONDS)){process.destroyForcibly();throw new IOException("La prueba de transporte ha tardado demasiado.");}if(process.exitValue()!=0)throw new IOException("Falla el transporte SQL de "+images[i]);}
    finally{try{new ProcessBuilder(podman,"rm","-f",name).redirectError(ProcessBuilder.Redirect.DISCARD).redirectOutput(ProcessBuilder.Redirect.DISCARD).start().waitFor(5,TimeUnit.SECONDS);}catch(Exception ignored){}}
   }
  }finally{try(var files=Files.walk(dir)){for(Path p:files.sorted(Comparator.reverseOrder()).toList())Files.deleteIfExists(p);}}
 }
}
