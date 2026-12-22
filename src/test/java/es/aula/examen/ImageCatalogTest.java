package es.aula.examen;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.io.TempDir;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.nio.file.*;
import java.awt.image.BufferedImage;
import java.io.*;
import javax.imageio.ImageIO;
import static org.junit.jupiter.api.Assertions.*;
class ImageCatalogTest {
 @TempDir Path temp;
 static byte[] png(int width,int height)throws IOException{var out=new ByteArrayOutputStream();ImageIO.write(new BufferedImage(width,height,BufferedImage.TYPE_INT_RGB),"png",out);return out.toByteArray();}
 ImageCatalog catalog()throws IOException{return new ImageCatalog(temp,new ObjectMapper());}
 @Test void validatesNormalizesAndPersistsImages()throws Exception{var c=catalog();byte[] png=png(3,2);var item=c.upload("Árbol Aula.PNG",png);assertEquals("arbol-aula.png",item.name());assertEquals("imagenes/arbol-aula.png",item.path());assertEquals(3,item.width());assertArrayEquals(png,c.get(item.name()).bytes());var restored=catalog();assertEquals(1,restored.list().size());assertTrue(new String(restored.bundle(),java.nio.charset.StandardCharsets.UTF_8).contains("data:image/png;base64,"));assertTrue(restored.delete(item.name()));assertEquals(0,catalog().list().size());}
 @Test void rejectsFakeImagesWrongExtensionsAndTraversal()throws Exception{var c=catalog();assertThrows(IllegalArgumentException.class,()->c.upload("fake.png","<script>bad</script>".getBytes()));assertThrows(IllegalArgumentException.class,()->c.upload("photo.jpg",png(1,1)));assertThrows(IllegalArgumentException.class,()->c.upload("../photo.png",png(1,1)));assertThrows(IllegalArgumentException.class,()->c.upload("photo.svg",png(1,1)));}
 @Test void rejectsDuplicatesSizeAndDimensions()throws Exception{var c=catalog();c.upload("foto.png",png(1,1));assertThrows(IllegalArgumentException.class,()->c.upload("FOTO.PNG",png(1,1)));assertThrows(IllegalArgumentException.class,()->c.upload("huge.png",new byte[ImageCatalog.MAX_FILE+1]));assertThrows(IllegalArgumentException.class,()->c.upload("wide.png",png(4097,1)));}
 @Test void capsNumberAndDoesNotOverwriteOriginal()throws Exception{var c=catalog();for(int i=0;i<50;i++)c.upload("image-"+i+".png",png(1,1));assertThrows(IllegalArgumentException.class,()->c.upload("extra.png",png(1,1)));assertEquals(50,c.list().size());assertFalse(Files.exists(temp.resolve("extra.png")));}
 @Test void acceptsRealJpegAndWebp()throws Exception{var c=catalog();var out=new ByteArrayOutputStream();ImageIO.write(new BufferedImage(2,2,BufferedImage.TYPE_INT_RGB),"jpeg",out);assertEquals("image/jpeg",c.upload("foto.jpg",out.toByteArray()).mediaType());byte[] webp=java.util.Base64.getDecoder().decode("UklGRjoAAABXRUJQVlA4IC4AAADQAQCdASoCAAIAAUAmJaACdLoB+AADsAD+82mX/mwIGaH0wf+mkeNI8aR8poAA");assertEquals("image/webp",c.upload("foto.webp",webp).mediaType());}
}
