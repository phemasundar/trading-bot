package com.hemasundar.api;

import lombok.extern.slf4j.Slf4j;
import org.apache.catalina.connector.ClientAbortException;
import org.apache.commons.lang3.StringUtils;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.ErrorResponseException;
import org.springframework.web.HttpRequestMethodNotSupportedException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.HandlerMethodValidationException;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.servlet.resource.NoResourceFoundException;

import java.io.IOException;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Collectors;

/**
 * Centralized exception handler translating controller and service exceptions
 * into consistent JSON error responses across all REST endpoints.
 */
@Slf4j
@RestControllerAdvice
public class GlobalApiExceptionHandler {

    /**
     * Handles missing static resources or unmapped asset paths without logging an error stack trace.
     *
     * @param e the raised {@link NoResourceFoundException}
     * @return HTTP 404 Not Found with an {@code error} field
     */
    @ExceptionHandler(NoResourceFoundException.class)
    public ResponseEntity<Map<String, String>> handleNoResourceFound(NoResourceFoundException e) {
        log.debug("Static resource not found: {}", e.getResourcePath());
        return ResponseEntity.status(HttpStatus.NOT_FOUND)
                .body(Map.of("error", "Resource not found: " + StringUtils.defaultString(e.getResourcePath())));
    }

    /**
     * Handles malformed JSON payloads, missing required parameters, or type conversion mismatches.
     *
     * @param e the raised client request exception
     * @return HTTP 400 Bad Request with an {@code error} field
     */
    @ExceptionHandler({
            HttpMessageNotReadableException.class,
            MissingServletRequestParameterException.class,
            MethodArgumentTypeMismatchException.class
    })
    public ResponseEntity<Map<String, String>> handleBadRequest(Exception e) {
        log.warn("Malformed REST request: {}", e.getMessage());
        return ResponseEntity.badRequest()
                .body(Map.of("error", "Invalid request: " + StringUtils.defaultString(e.getMessage())));
    }

    /**
     * Handles Jakarta Bean Validation failures on single DTO bodies.
     *
     * @param e the raised {@link MethodArgumentNotValidException}
     * @return HTTP 400 Bad Request with a concise {@code error} field
     */
    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<Map<String, String>> handleMethodArgumentNotValid(MethodArgumentNotValidException e) {
        String message = e.getBindingResult().getFieldErrors().stream()
                .map(err -> err.getField() + ": " + StringUtils.defaultString(err.getDefaultMessage()))
                .collect(Collectors.joining("; "));
        if (StringUtils.isBlank(message)) {
            message = "Validation failed";
        }
        log.warn("Request validation failed: {}", message);
        return ResponseEntity.badRequest().body(Map.of("error", message));
    }

    /**
     * Handles Jakarta Bean Validation failures on container/method parameters (e.g., {@code List<@Valid ...>}).
     *
     * @param e the raised {@link HandlerMethodValidationException}
     * @return HTTP 400 Bad Request with a concise {@code error} field
     */
    @ExceptionHandler(HandlerMethodValidationException.class)
    public ResponseEntity<Map<String, String>> handleHandlerMethodValidation(HandlerMethodValidationException e) {
        String message = e.getAllErrors().stream()
                .map(err -> err.getDefaultMessage())
                .filter(Objects::nonNull)
                .collect(Collectors.joining("; "));
        if (StringUtils.isBlank(message)) {
            message = "Validation failed";
        }
        log.warn("Method validation failed: {}", message);
        return ResponseEntity.badRequest().body(Map.of("error", message));
    }

    /**
     * Handles unsupported HTTP method requests while preserving HTTP 405 status semantics.
     *
     * @param e the raised {@link HttpRequestMethodNotSupportedException}
     * @return HTTP 405 Method Not Allowed with an {@code error} field
     */
    @ExceptionHandler(HttpRequestMethodNotSupportedException.class)
    public ResponseEntity<Map<String, String>> handleMethodNotSupported(HttpRequestMethodNotSupportedException e) {
        log.warn("Method not supported: {}", e.getMessage());
        return ResponseEntity.status(HttpStatus.METHOD_NOT_ALLOWED)
                .body(Map.of("error", StringUtils.defaultIfBlank(e.getMessage(), "Method not allowed")));
    }

    /**
     * Handles Spring MVC {@link ErrorResponseException} subclasses while preserving their HTTP status codes.
     *
     * @param e the raised {@link ErrorResponseException}
     * @return HTTP error response matching {@code e.getStatusCode()}
     */
    @ExceptionHandler(ErrorResponseException.class)
    public ResponseEntity<Map<String, String>> handleErrorResponse(ErrorResponseException e) {
        log.warn("Request error ({}): {}", e.getStatusCode(), e.getMessage());
        String detail = e.getBody() != null ? e.getBody().getDetail() : null;
        return ResponseEntity.status(e.getStatusCode())
                .body(Map.of("error", StringUtils.defaultIfBlank(detail, StringUtils.defaultString(e.getMessage()))));
    }

    /**
     * Handles invalid request arguments or configuration parameters.
     *
     * @param e the raised {@link IllegalArgumentException}
     * @return HTTP 400 Bad Request with an {@code error} field
     */
    @ExceptionHandler(IllegalArgumentException.class)
    public ResponseEntity<Map<String, String>> handleIllegalArgument(IllegalArgumentException e) {
        String message = StringUtils.defaultIfBlank(e.getMessage(), "Invalid request parameters");
        return ResponseEntity.badRequest().body(Map.of("error", message));
    }

    /**
     * Handles unavailable external resources or missing prerequisites such as dynamic
     * securities lists.
     *
     * @param e the raised {@link IllegalStateException}
     * @return HTTP 503 Service Unavailable with an {@code error} field
     */
    @ExceptionHandler(IllegalStateException.class)
    public ResponseEntity<Map<String, String>> handleIllegalState(IllegalStateException e) {
        log.error("Service unavailable: {}", e.getMessage());
        return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE)
                .body(Map.of("error", "Failed to load securities: " + StringUtils.defaultString(e.getMessage())));
    }

    /**
     * Suppresses noisy stack traces when a browser closes the socket mid-response
     * (e.g., navigating away or refreshing on mobile while JSON is streaming).
     *
     * @param e the raised {@link ClientAbortException}
     */
    @ExceptionHandler(ClientAbortException.class)
    public void handleClientAbort(ClientAbortException e) {
        log.debug("Client disconnected before response completed: {}", e.getMessage());
    }

    /**
     * Handles I/O failures from disk resources, market data APIs, or Supabase persistence.
     *
     * @param e the raised {@link IOException}
     * @return HTTP 500 Internal Server Error with an {@code error} field
     */
    @ExceptionHandler(IOException.class)
    public ResponseEntity<Map<String, String>> handleIOException(IOException e) {
        log.error("I/O failure in REST request: {}", e.getMessage(), e);
        return ResponseEntity.internalServerError()
                .body(Map.of("error", StringUtils.defaultIfBlank(e.getMessage(), "I/O failure")));
    }

    /**
     * Fallback handler for any unexpected exceptions thrown by REST controllers.
     *
     * @param e the raised {@link Exception}
     * @return HTTP 500 Internal Server Error with an {@code error} field
     */
    @ExceptionHandler(Exception.class)
    public ResponseEntity<Map<String, String>> handleGenericException(Exception e) {
        log.error("Unexpected error in REST request: {}", e.getMessage(), e);
        return ResponseEntity.internalServerError()
                .body(Map.of("error", StringUtils.defaultIfBlank(e.getMessage(), "Internal server error")));
    }
}
