package com.artgallery.exception;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.ControllerAdvice;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.context.request.WebRequest;

import java.util.HashMap;
import java.util.Map;

/**
 * Single codebase-wide exception handler. Three typed exceptions, each mapped
 * to the correct HTTP status:
 *   - ResourceNotFoundException  -> 404 (the thing you asked for doesn't exist)
 *   - InvalidBidException        -> 400 (bid request is malformed or violates a rule)
 *   - InsufficientFundsException -> 400 (wallet doesn't have enough available balance)
 */
@ControllerAdvice
public class GlobalExceptionHandler {

    @ExceptionHandler(ResourceNotFoundException.class)
    public Object handleNotFound(ResourceNotFoundException ex, Model model, WebRequest request) {
        return respond(HttpStatus.NOT_FOUND, "Not Found", ex.getMessage(), "error/404", model, request);
    }

    @ExceptionHandler(InvalidBidException.class)
    public Object handleInvalidBid(InvalidBidException ex, Model model, WebRequest request) {
        return respond(HttpStatus.BAD_REQUEST, "Bad Request", ex.getMessage(), "error/500", model, request);
    }

    @ExceptionHandler(InsufficientFundsException.class)
    public Object handleInsufficientFunds(InsufficientFundsException ex, Model model, WebRequest request) {
        return respond(HttpStatus.BAD_REQUEST, "Bad Request", ex.getMessage(), "error/500", model, request);
    }

    // Genuine catch-all — anything landing here is an unmigrated or truly
    // unexpected RuntimeException. Treated as a real 500, no string-matching.
    @ExceptionHandler(RuntimeException.class)
    public Object handleUnexpected(RuntimeException ex, Model model, WebRequest request) {
        return respond(HttpStatus.INTERNAL_SERVER_ERROR, "Internal Server Error",
                "Something went wrong. Please try again.", "error/500", model, request);
    }

    private Object respond(HttpStatus status, String error, String message,
                           String viewName, Model model, WebRequest request) {
        String path = request.getDescription(false);

        if (path.contains("uri=/api/")) {
            Map<String, Object> body = new HashMap<>();
            body.put("status", status.value());
            body.put("error", error);
            body.put("message", message);
            return ResponseEntity.status(status).body(body);
        }

        model.addAttribute("message", message);
        return viewName;
    }
}