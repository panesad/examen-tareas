import java.io.*;
import java.nio.charset.StandardCharsets;

public final class ExamInteractive {
 public static void main(String[] args)throws Exception{
  var keyboard=new BufferedInputStream(System.in);
  var console=System.out;
  byte[] marker=("\u001eEXAM:"+args[0]+"\u001f").getBytes(StandardCharsets.US_ASCII);
  System.setIn(new InputStream(){
   private byte[] line=new byte[0];private int offset;private boolean eof;
   private boolean fill()throws IOException{
    if(offset<line.length)return true;
    if(eof)return false;
    console.flush();System.err.flush();console.write(marker);console.flush();
    var next=new ByteArrayOutputStream();
    int b;while((b=keyboard.read())!=-1){next.write(b);if(b=='\n')break;}
    eof=b==-1;line=next.toByteArray();offset=0;return line.length>0;
   }
   @Override public synchronized int read()throws IOException{return fill()?line[offset++]&255:-1;}
   @Override public synchronized int read(byte[] b,int off,int len)throws IOException{
    java.util.Objects.checkFromIndexSize(off,len,b.length);if(len==0)return 0;if(!fill())return -1;
    int count=Math.min(len,line.length-offset);System.arraycopy(line,offset,b,off,count);offset+=count;return count;
   }
  });
  var main=Class.forName("examen.Main").getMethod("main",String[].class);
  main.setAccessible(true);
  try{main.invoke(null,(Object)new String[0]);}
  catch(java.lang.reflect.InvocationTargetException e){e.getCause().printStackTrace();System.exit(1);}
 }
}
