package es.aula.examen;
import java.io.*;import java.net.*;import java.nio.*;import java.nio.channels.*;import java.nio.file.*;import java.nio.file.attribute.PosixFilePermissions;import java.util.*;import java.util.concurrent.*;import java.util.concurrent.atomic.*;
/** Execution-scoped Unix socket. Only its fixed MySQL target is reachable; container stays network=none. */
final class SqlTunnel implements AutoCloseable {
 private static final Semaphore GLOBAL=new Semaphore(64);
 private final ServerSocketChannel server;private final Path path;private final InetSocketAddress target;private final Set<SocketChannel> channels=ConcurrentHashMap.newKeySet();private final AtomicInteger clients=new AtomicInteger();private volatile boolean closed;
 SqlTunnel(Path directory)throws IOException{this(directory,new InetSocketAddress("127.0.0.1",3306));}
 SqlTunnel(Path directory,InetSocketAddress target)throws IOException{
  this.target=target;Files.createDirectories(directory);Files.setPosixFilePermissions(directory,PosixFilePermissions.fromString("rwx------"));path=directory.resolve("mysql.sock");
  server=ServerSocketChannel.open(StandardProtocolFamily.UNIX);try{server.bind(UnixDomainSocketAddress.of(path));Files.setPosixFilePermissions(path,PosixFilePermissions.fromString("rw-------"));}catch(IOException e){server.close();throw e;}
  daemon("db-accept",this::accept);
 }
 Path path(){return path;}
 private static void daemon(String name,Runnable action){var t=new Thread(action,name);t.setDaemon(true);t.start();}
 private void accept(){while(!closed)try{var local=server.accept();if(clients.incrementAndGet()>2){clients.decrementAndGet();local.close();continue;}if(!GLOBAL.tryAcquire()){clients.decrementAndGet();local.close();continue;}channels.add(local);daemon("db-connect",()->connect(local));}catch(IOException e){if(!closed)close();}}
 private void connect(SocketChannel local){
  var remoteRef=new AtomicReference<SocketChannel>();var done=new AtomicBoolean();
  Runnable finish=()->{if(done.compareAndSet(false,true)){channels.remove(local);try{local.close();}catch(IOException ignored){}var peer=remoteRef.get();if(peer!=null){channels.remove(peer);try{peer.close();}catch(IOException ignored){}}clients.decrementAndGet();GLOBAL.release();}};
  try{if(closed)throw new IOException("Closed");var remote=SocketChannel.open();remoteRef.set(remote);channels.add(remote);if(closed)throw new IOException("Closed");remote.socket().connect(target,3000);
   daemon("db-return",()->{try{pump(remote,local);}catch(IOException ignored){}finally{finish.run();}});
   try{pump(local,remote);}finally{finish.run();}
  }catch(IOException e){finish.run();}
 }
 private static void pump(SocketChannel from,SocketChannel to)throws IOException{var b=ByteBuffer.allocate(8192);while(from.read(b)>=0){b.flip();while(b.hasRemaining())to.write(b);b.clear();}}
 @Override public void close(){closed=true;try{server.close();}catch(IOException ignored){}for(var channel:channels)try{channel.close();}catch(IOException ignored){}try{Files.deleteIfExists(path);}catch(IOException ignored){}}
}
