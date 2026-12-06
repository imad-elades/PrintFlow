package com.printflow.communication.web.error;

import java.util.Map;
import java.util.stream.Collectors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;

/** Consistent REST errors: 400 validation, 404 missing, 409 business conflict, 502 downstream failure. */
@RestControllerAdvice
public class GlobalExceptionHandler {
    private static final Logger log = LoggerFactory.getLogger(GlobalExceptionHandler.class);

    private ProblemDetail pd(HttpStatus s, String detail) {
        ProblemDetail p = ProblemDetail.forStatusAndDetail(s, detail);
        p.setTitle(s.getReasonPhrase());
        String cid = org.slf4j.MDC.get("correlationId");
        if (cid != null) p.setProperty("correlationId", cid);
        return p;
    }

    @ExceptionHandler(org.springframework.web.bind.MissingServletRequestParameterException.class)
    public ProblemDetail missingParam(org.springframework.web.bind.MissingServletRequestParameterException e) { return pd(HttpStatus.BAD_REQUEST, "Missing required parameter: " + e.getParameterName()); }

    @ExceptionHandler(org.springframework.web.HttpRequestMethodNotSupportedException.class)
    public ProblemDetail methodNotAllowed(org.springframework.web.HttpRequestMethodNotSupportedException e) { return pd(HttpStatus.METHOD_NOT_ALLOWED, "Method not allowed on this resource"); }

    @ExceptionHandler(org.springframework.web.servlet.resource.NoResourceFoundException.class)
    public ProblemDetail noResource(org.springframework.web.servlet.resource.NoResourceFoundException e) { return pd(HttpStatus.NOT_FOUND, "Resource not found"); }

    @ExceptionHandler(NotFoundException.class)
    public ProblemDetail notFound(NotFoundException e) { return pd(HttpStatus.NOT_FOUND, e.getMessage()); }

    @ExceptionHandler(ForbiddenException.class)
    public ProblemDetail forbidden(ForbiddenException e) { return pd(HttpStatus.FORBIDDEN, e.getMessage()); }

    @ExceptionHandler(ConflictException.class)
    public ProblemDetail conflict(ConflictException e) { return pd(HttpStatus.CONFLICT, e.getMessage()); }

    @ExceptionHandler(BadRequestException.class)
    public ProblemDetail bad(BadRequestException e) { return pd(HttpStatus.BAD_REQUEST, e.getMessage()); }

    @ExceptionHandler(DataIntegrityViolationException.class)
    public ProblemDetail integrity(DataIntegrityViolationException e) {
        log.warn("Data integrity violation: {}", e.getMostSpecificCause().getMessage());
        return pd(HttpStatus.CONFLICT, "Data integrity violation (duplicate or missing reference)");
    }

    @ExceptionHandler(org.springframework.dao.OptimisticLockingFailureException.class)
    public ProblemDetail stale(org.springframework.dao.OptimisticLockingFailureException e) {
        return pd(HttpStatus.CONFLICT, "The record was changed by someone else. Reload and try again.");
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ProblemDetail invalid(MethodArgumentNotValidException e) {
        ProblemDetail p = pd(HttpStatus.BAD_REQUEST, "Validation failed");
        Map<String, String> errors = e.getBindingResult().getFieldErrors().stream()
            .collect(Collectors.toMap(f -> f.getField(), f -> String.valueOf(f.getDefaultMessage()), (a, b) -> a));
        p.setProperty("errors", errors);
        return p;
    }

    @ExceptionHandler({HttpMessageNotReadableException.class, MethodArgumentTypeMismatchException.class})
    public ProblemDetail unreadable(Exception e) { return pd(HttpStatus.BAD_REQUEST, "Malformed request"); }

    @ExceptionHandler(TooManyRequestsException.class)
    public org.springframework.http.ResponseEntity<ProblemDetail> tooMany(TooManyRequestsException e) {
        return org.springframework.http.ResponseEntity.status(HttpStatus.TOO_MANY_REQUESTS).body(pd(HttpStatus.TOO_MANY_REQUESTS, e.getMessage()));
    }

    @ExceptionHandler(RemoteServiceException.class)
    public ProblemDetail remote(RemoteServiceException e) {
        log.error("Downstream failure", e);
        return pd(HttpStatus.BAD_GATEWAY, e.getMessage());
    }
}
