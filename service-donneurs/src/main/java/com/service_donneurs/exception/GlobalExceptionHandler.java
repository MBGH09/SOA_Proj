package com.service_donneurs.exception;

import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.context.request.WebRequest;
import org.springframework.web.server.ResponseStatusException;

import io.grpc.Status;
import io.grpc.StatusRuntimeException;
import jakarta.servlet.http.HttpServletRequest;

/**
 * S3-10 — central error handler.
 *
 * Every endpoint returns the same JSON envelope:
 * <pre>
 * {
 *   "timestamp": "2026-11-30T20:00:00Z",
 *   "status":    409,
 *   "error":     "Conflict",
 *   "message":   "Etape invalide",
 *   "path":      "/api/v1/dons/5/prelevement"
 * }
 * </pre>
 * Validation errors (400) also include a {@code fieldErrors} list.
 * No stack trace is ever exposed.
 */
@RestControllerAdvice
public class GlobalExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(GlobalExceptionHandler.class);

    // -------------------------------------------------------------------------
    // Bean-validation errors → 400 with field details
    // -------------------------------------------------------------------------

    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<Map<String, Object>> handleValidation(
            MethodArgumentNotValidException ex,
            HttpServletRequest request) {

        List<Map<String, String>> fieldErrors = ex.getBindingResult()
                .getFieldErrors()
                .stream()
                .map(fe -> Map.of(
                        "field", fe.getField(),
                        "message", fe.getDefaultMessage() != null ? fe.getDefaultMessage() : "invalid"))
                .toList();

        return build(HttpStatus.BAD_REQUEST, "Validation failed", request.getRequestURI(),
                Map.of("fieldErrors", fieldErrors));
    }

    // -------------------------------------------------------------------------
    // Business exceptions thrown as ResponseStatusException
    // -------------------------------------------------------------------------

    @ExceptionHandler(ResponseStatusException.class)
    public ResponseEntity<Map<String, Object>> handleResponseStatus(
            ResponseStatusException ex,
            HttpServletRequest request) {

        HttpStatus status = HttpStatus.resolve(ex.getStatusCode().value());
        if (status == null) {
            status = HttpStatus.INTERNAL_SERVER_ERROR;
        }
        return build(status, ex.getReason() != null ? ex.getReason() : ex.getMessage(),
                request.getRequestURI(), Map.of());
    }

    // -------------------------------------------------------------------------
    // gRPC failures → map well-known codes to HTTP
    // -------------------------------------------------------------------------

    @ExceptionHandler(StatusRuntimeException.class)
    public ResponseEntity<Map<String, Object>> handleGrpc(
            StatusRuntimeException ex,
            HttpServletRequest request) {

        Status.Code code = ex.getStatus().getCode();
        HttpStatus http = switch (code) {
            case NOT_FOUND          -> HttpStatus.NOT_FOUND;
            case INVALID_ARGUMENT   -> HttpStatus.BAD_REQUEST;
            case ALREADY_EXISTS     -> HttpStatus.CONFLICT;
            case FAILED_PRECONDITION -> HttpStatus.CONFLICT;
            case UNAVAILABLE        -> HttpStatus.SERVICE_UNAVAILABLE;
            case DEADLINE_EXCEEDED  -> HttpStatus.GATEWAY_TIMEOUT;
            default                 -> HttpStatus.BAD_GATEWAY;
        };

        String message = "Don & Stock: " + ex.getStatus().getDescription();
        log.warn("gRPC error {} mapped to HTTP {}: {}", code, http.value(), message);
        return build(http, message, request.getRequestURI(), Map.of());
    }

    // -------------------------------------------------------------------------
    // Catch-all → 500 without a stack trace
    // -------------------------------------------------------------------------

    @ExceptionHandler(Exception.class)
    public ResponseEntity<Map<String, Object>> handleAll(
            Exception ex,
            HttpServletRequest request) {

        log.error("Unhandled exception on {}", request.getRequestURI(), ex);
        return build(HttpStatus.INTERNAL_SERVER_ERROR, "Internal server error",
                request.getRequestURI(), Map.of());
    }

    // -------------------------------------------------------------------------
    // Helper
    // -------------------------------------------------------------------------

    private ResponseEntity<Map<String, Object>> build(
            HttpStatus status,
            String message,
            String path,
            Map<String, Object> extras) {

        Map<String, Object> body = new LinkedHashMap<>();
        body.put("timestamp", Instant.now().toString());
        body.put("status", status.value());
        body.put("error", status.getReasonPhrase());
        body.put("message", message);
        body.put("path", path);
        body.putAll(extras);
        return ResponseEntity.status(status).body(body);
    }
}
