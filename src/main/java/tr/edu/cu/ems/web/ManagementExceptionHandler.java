package tr.edu.cu.ems.web;
import java.util.Map;
import org.springframework.dao.*;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import tr.edu.cu.ems.service.ManagementException;
@RestControllerAdvice
public class ManagementExceptionHandler {
    @ExceptionHandler(ManagementException.class)
    public ResponseEntity<Map<String,String>> management(ManagementException e){return ResponseEntity.status(e.getStatus()).body(Map.of("error",e.getMessage()));}
    @ExceptionHandler({DataIntegrityViolationException.class,OptimisticLockingFailureException.class})
    public ResponseEntity<Map<String,String>> conflict(Exception e){return ResponseEntity.status(409).body(Map.of("error","Kayıt çakışması. E-posta, departman kodu/adı, dönem veya yıl daha önce kullanılmış olabilir. Listeyi yenileyin."));}
}
