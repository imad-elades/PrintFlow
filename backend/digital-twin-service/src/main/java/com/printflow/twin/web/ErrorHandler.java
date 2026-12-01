package com.printflow.twin.web;

import com.printflow.twin.security.BearerRelayClient;
import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

@RestControllerAdvice
public class ErrorHandler {
    @ExceptionHandler(BearerRelayClient.TransientRemoteException.class)
    ResponseEntity<Map<String, Object>> remote(BearerRelayClient.TransientRemoteException e) {
        return ResponseEntity.status(HttpStatus.BAD_GATEWAY).body(Map.of("status", 502, "detail", "Données atelier indisponibles : " + e.getMessage()));
    }
}
