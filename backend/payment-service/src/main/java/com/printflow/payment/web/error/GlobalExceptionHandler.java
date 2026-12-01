package com.printflow.payment.web.error;

import java.util.LinkedHashMap;
import java.util.Map;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;

import static com.printflow.payment.web.error.Errors.*;

/** Clean French JSON errors, always with a correlation id for support. */
@RestControllerAdvice
public class GlobalExceptionHandler {

    private static ResponseEntity<Map<String, Object>> body(HttpStatus status, String msg) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("type", "about:blank");
        m.put("title", status.getReasonPhrase());
        m.put("status", status.value());
        m.put("detail", msg);
        m.put("correlationId", java.util.UUID.randomUUID().toString());
        return ResponseEntity.status(status).body(m);
    }

    @ExceptionHandler(MissingServletRequestParameterException.class)
    ResponseEntity<Map<String, Object>> missingParam(MissingServletRequestParameterException e) { return body(HttpStatus.BAD_REQUEST, "Paramètre manquant : " + e.getParameterName()); }

    @ExceptionHandler(org.springframework.web.HttpRequestMethodNotSupportedException.class)
    ResponseEntity<Map<String, Object>> methodNotSupported(Exception e) { return body(HttpStatus.METHOD_NOT_ALLOWED, "Méthode non supportée"); }

    @ExceptionHandler(org.springframework.web.servlet.resource.NoResourceFoundException.class)
    ResponseEntity<Map<String, Object>> noResource(Exception e) { return body(HttpStatus.NOT_FOUND, "Ressource introuvable"); }

    @ExceptionHandler(NotFoundException.class)
    ResponseEntity<Map<String, Object>> notFound(NotFoundException e) { return body(HttpStatus.NOT_FOUND, e.getMessage()); }

    @ExceptionHandler(ConflictException.class)
    ResponseEntity<Map<String, Object>> conflict(ConflictException e) { return body(HttpStatus.CONFLICT, e.getMessage()); }

    @ExceptionHandler(BadRequestException.class)
    ResponseEntity<Map<String, Object>> badRequest(BadRequestException e) { return body(HttpStatus.BAD_REQUEST, e.getMessage()); }

    @ExceptionHandler(DataIntegrityViolationException.class)
    ResponseEntity<Map<String, Object>> dataIntegrity(Exception e) { return body(HttpStatus.CONFLICT, "Conflit de données"); }

    @ExceptionHandler(org.springframework.dao.OptimisticLockingFailureException.class)
    ResponseEntity<Map<String, Object>> optimistic(Exception e) { return body(HttpStatus.CONFLICT, "Modification concurrente, réessayez"); }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    ResponseEntity<Map<String, Object>> invalid(MethodArgumentNotValidException e) {
        String msg = e.getBindingResult().getFieldErrors().stream().findFirst()
                .map(f -> f.getField() + " : " + (f.getDefaultMessage() == null ? "invalide" : f.getDefaultMessage())).orElse("Requête invalide");
        return body(HttpStatus.BAD_REQUEST, msg);
    }

    @ExceptionHandler({HttpMessageNotReadableException.class, MethodArgumentTypeMismatchException.class})
    ResponseEntity<Map<String, Object>> unreadable(Exception e) { return body(HttpStatus.BAD_REQUEST, "Corps de requête illisible"); }

    @ExceptionHandler(RemoteServiceException.class)
    ResponseEntity<Map<String, Object>> remote(RemoteServiceException e) { return body(HttpStatus.BAD_GATEWAY, e.getMessage()); }

    @ExceptionHandler(com.printflow.payment.security.BearerRelayClient.TransientRemoteException.class)
    ResponseEntity<Map<String, Object>> relay(com.printflow.payment.security.BearerRelayClient.TransientRemoteException e) { return body(HttpStatus.BAD_GATEWAY, e.getMessage()); }
}
