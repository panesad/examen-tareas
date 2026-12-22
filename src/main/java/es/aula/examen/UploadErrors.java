package es.aula.examen;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MaxUploadSizeExceededException;
import org.springframework.http.*;
import java.util.Map;
@RestControllerAdvice
public class UploadErrors {
 @ExceptionHandler(MaxUploadSizeExceededException.class)public ResponseEntity<?> oversized(){return ResponseEntity.status(413).body(Map.of("error","El archivo supera el límite de subida permitido."));}
}
