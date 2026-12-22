package es.aula.examen;

import java.io.*;import java.util.*;import java.util.concurrent.*;
import org.springframework.stereotype.Service;import org.springframework.beans.factory.annotation.Value;

/** The only bridge to Podman. No student text becomes a host shell command. */
@Service public class LinuxEngine {
 static final java.util.concurrent.ExecutorService IO=Executors.newCachedThreadPool(r->{Thread t=new Thread(r,"linux-io");t.setDaemon(true);return t;});
 private final String binary;
 public LinuxEngine(@Value("${linux.podman:podman}")String binary){this.binary=binary;}
 Process start(List<String> args)throws IOException{var command=new ArrayList<String>();command.add(binary);command.addAll(args);return new ProcessBuilder(command).start();}
 record Result(int code,byte[] output,String error){}
 Result exec(List<String> args,byte[] input,int seconds,int maximum)throws IOException{
  Process p=start(args);Future<byte[]> out=IO.submit(()->read(p.getInputStream(),maximum)),err=IO.submit(()->read(p.getErrorStream(),8192));
  Future<?> writer=IO.submit(()->{try(var stream=p.getOutputStream()){if(input!=null)stream.write(input);}return null;});
  try{
   if(!p.waitFor(seconds,TimeUnit.SECONDS))throw new IOException("Tiempo de espera agotado.");
   byte[] bytes=out.get(2,TimeUnit.SECONDS);String error=new String(err.get(2,TimeUnit.SECONDS),java.nio.charset.StandardCharsets.UTF_8);writer.get(2,TimeUnit.SECONDS);return new Result(p.exitValue(),bytes,error);
  }catch(InterruptedException e){Thread.currentThread().interrupt();throw new IOException("Operación interrumpida.",e);}catch(ExecutionException|TimeoutException e){throw new IOException("No se pudo leer la salida del laboratorio.",e);}finally{p.destroyForcibly();out.cancel(true);err.cancel(true);writer.cancel(true);}
 }
 private static byte[] read(InputStream in,int maximum)throws IOException{try(in){var out=new ByteArrayOutputStream();byte[] buffer=new byte[8192];int n;while((n=in.read(buffer))!=-1){if(out.size()+n>maximum)throw new IOException("Salida del laboratorio demasiado grande.");out.write(buffer,0,n);}return out.toByteArray();}}
}
