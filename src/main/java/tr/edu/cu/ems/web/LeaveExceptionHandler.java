package tr.edu.cu.ems.web;

import java.util.Map;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import tr.edu.cu.ems.domain.exception.*;

@RestControllerAdvice
public class LeaveExceptionHandler {
    @ExceptionHandler(LeaveWorkflowException.class)
    public ResponseEntity<Map<String, String>> workflow(LeaveWorkflowException e) {
        int status;
        if (e instanceof LeaveRequestNotFoundException) status = 404;
        else if (e instanceof LeaveAuthorityException || e instanceof SelfApprovalException) status = 403;
        else if (e instanceof IllegalLeaveTransitionException
                || e instanceof LeaveConcurrentModificationException || e instanceof LeaveOverlapException) status = 409;
        else status = 422;
        return ResponseEntity.status(status).body(Map.of("error", e.getMessage()));
    }

    @ExceptionHandler({HttpMessageNotReadableException.class, MethodArgumentNotValidException.class})
    public ResponseEntity<Map<String, String>> invalidBody(Exception e) {
        return ResponseEntity.badRequest().body(Map.of("error",
                "Geçersiz istek. Zorunlu alanları, tarihleri, sayı aralıklarını ve metin uzunluklarını kontrol edin."));
    }
}
