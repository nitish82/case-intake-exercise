package com.example.caseintake.web;

import jakarta.servlet.http.HttpServletRequest;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.ErrorResponse;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * An error nobody planned for (a file that cannot be read, a bug) must not show the screen a file path or a Java
 * message. The full detail goes to the server log; the reader gets a plain sentence. Errors that already carry a
 * status and a message meant for the reader (a missing document, a review conflict, a wrong password) pass through.
 */
@RestControllerAdvice
class UnexpectedErrorHandler {

    private static final Logger log = LoggerFactory.getLogger(UnexpectedErrorHandler.class);

    @ExceptionHandler(RuntimeException.class)
    ResponseEntity<Map<String, Object>> unexpected(RuntimeException e, HttpServletRequest request) {
        if (e instanceof ErrorResponse) {
            throw e; // Spring answers these with their own status and message.
        }
        log.error("Unexpected error on {} {}", request.getMethod(), request.getRequestURI(), e);
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("status", 500);
        body.put("error", HttpStatus.INTERNAL_SERVER_ERROR.getReasonPhrase());
        body.put("message", "Something went wrong on the server. Please try again; if it keeps happening, contact support.");
        body.put("path", request.getRequestURI());
        return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body(body);
    }
}
