package es.aula.examen;
import org.junit.jupiter.api.*;import org.junit.jupiter.api.io.TempDir;import java.nio.file.*;import java.net.*;import java.nio.*;import java.nio.channels.*;import java.io.*;import static org.junit.jupiter.api.Assertions.*;
class SqlTunnelTest {
 @TempDir Path dir;
 @Test void tunnelHasFixedTargetForwardsBytesAndRemovesSocket()throws Exception{
  try(var echo=new ServerSocket(0,4,InetAddress.getByName("127.0.0.1"))){SqlTunnel tunnel;try{tunnel=new SqlTunnel(dir,new InetSocketAddress("127.0.0.1",echo.getLocalPort()));}catch(IOException|UnsupportedOperationException e){Assumptions.abort("Este entorno no permite Unix sockets: "+e.getMessage());return;}
   try(tunnel){assertTrue(Files.exists(tunnel.path()));var accepted=new Thread(()->{try(var socket=echo.accept()){byte[] msg=socket.getInputStream().readNBytes(4);socket.getOutputStream().write(msg);socket.getOutputStream().flush();}catch(IOException ignored){}});accepted.setDaemon(true);accepted.start();try(var client=SocketChannel.open(StandardProtocolFamily.UNIX)){client.connect(UnixDomainSocketAddress.of(tunnel.path()));client.write(ByteBuffer.wrap(new byte[]{1,2,3,4}));var reply=ByteBuffer.allocate(4);while(reply.hasRemaining())assertTrue(client.read(reply)>0);assertArrayEquals(new byte[]{1,2,3,4},reply.array());}accepted.join(2000);}
   assertFalse(Files.exists(dir.resolve("mysql.sock")));
  }
 }
}
