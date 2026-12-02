package com.satellite.eclipse.controller;

import java.util.Map;

import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

/** Keep malformed request details out of public responses. */
@RestControllerAdvice
public class EclipseApiExceptionHandler {
    @ExceptionHandler(HttpMessageNotReadableException.class)
    public ResponseEntity<Map<String, String>> unreadableRequest(HttpMessageNotReadableException error) {
        return ResponseEntity.badRequest().body(Map.of("error", "Corps JSON invalide ou types de champs incorrects"));
    }
}
