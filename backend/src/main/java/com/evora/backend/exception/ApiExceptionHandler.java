package com.evora.backend.exception;

import com.evora.backend.config.RequestSizeLimitFilter.RequestBodyTooLargeException;
import java.net.URI;
import java.util.List;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.context.request.WebRequest;
import org.springframework.web.servlet.mvc.method.annotation.ResponseEntityExceptionHandler;

/**
 * Maps every API error to an RFC 9457 problem-details body.
 * <p>
 * Client-facing text is fixed or comes from {@link InvalidRequestException} and Bean Validation messages.
 * Exception messages from the persistence layer, SQL, and stack traces are never returned.
 */
@RestControllerAdvice
public class ApiExceptionHandler extends ResponseEntityExceptionHandler {

    private static final Logger LOG = LoggerFactory.getLogger(ApiExceptionHandler.class);

    @ExceptionHandler(ResourceNotFoundException.class)
    ProblemDetail notFound(ResourceNotFoundException ex) {
        return problem(HttpStatus.NOT_FOUND, "Not found", ex.getMessage());
    }

    @ExceptionHandler(InvalidRequestException.class)
    ProblemDetail invalid(InvalidRequestException ex) {
        ProblemDetail body = problem(HttpStatus.BAD_REQUEST, "Invalid request", ex.getMessage());
        body.setProperty("errors", List.of(Map.of("field", ex.getField(), "message", ex.getMessage())));
        return body;
    }

    @ExceptionHandler(AccountDeletedException.class)
    ProblemDetail accountDeleted(AccountDeletedException ex) {
        return problem(HttpStatus.FORBIDDEN, "Account deleted", ex.getMessage());
    }

    @ExceptionHandler(DataIntegrityViolationException.class)
    ProblemDetail conflict(DataIntegrityViolationException ex) {
        LOG.debug("Request rejected by a database constraint", ex);
        return problem(HttpStatus.CONFLICT, "Conflict", "The request conflicts with existing data.");
    }

    @ExceptionHandler(IdempotencyConflictException.class)
    ProblemDetail idempotencyConflict(IdempotencyConflictException ex) {
        ProblemDetail body = problem(HttpStatus.CONFLICT, "Conflict", ex.getMessage());
        body.setType(URI.create("https://evora.app/problems/idempotency-conflict"));
        return body;
    }

    @ExceptionHandler(ResourceDeletedException.class)
    ProblemDetail deleted(ResourceDeletedException ex) {
        ProblemDetail body = problem(HttpStatus.GONE, "Resource deleted", ex.getMessage());
        body.setType(URI.create("https://evora.app/problems/resource-deleted"));
        return body;
    }

    @ExceptionHandler(ActiveChargingSessionException.class)
    ProblemDetail activeSession(ActiveChargingSessionException ex) {
        ProblemDetail body = problem(HttpStatus.CONFLICT, "Charging session already in progress", ex.getMessage());
        body.setType(URI.create("https://evora.app/problems/active-session-conflict"));
        body.setProperty("activeSessionId", ex.getActiveSessionId());
        return body;
    }

    @ExceptionHandler(SyncVersionConflictException.class)
    ProblemDetail syncConflict(SyncVersionConflictException ex) {
        ProblemDetail body = problem(HttpStatus.CONFLICT, "Sync version conflict", ex.getMessage());
        body.setType(URI.create("https://evora.app/problems/sync-version-conflict"));
        body.setProperty("resourceType", ex.getResourceType());
        body.setProperty("expectedSyncVersion", ex.getExpectedSyncVersion());
        body.setProperty("currentSyncVersion", ex.getCurrentSyncVersion());
        body.setProperty("record", ex.getCurrentRecord());
        return body;
    }

    @ExceptionHandler(Exception.class)
    ProblemDetail unexpected(Exception ex) {
        LOG.error("Unhandled API error", ex);
        return problem(HttpStatus.INTERNAL_SERVER_ERROR, "Internal error", "An unexpected error occurred.");
    }

    @Override
    protected ResponseEntity<Object> handleMethodArgumentNotValid(
            MethodArgumentNotValidException ex, HttpHeaders headers, HttpStatusCode status, WebRequest request) {
        ProblemDetail body = problem(HttpStatus.BAD_REQUEST, "Invalid request", "One or more fields are invalid.");
        body.setProperty("errors", ex.getBindingResult().getFieldErrors().stream()
                .map(error -> Map.of(
                        "field", error.getField(),
                        "message", error.getDefaultMessage() == null ? "is invalid" : error.getDefaultMessage()))
                .toList());
        return handleExceptionInternal(ex, body, headers, HttpStatus.BAD_REQUEST, request);
    }

    /** A chunked body that grew past the size cap surfaces here, wrapped by the JSON reader: report it as 413. */
    @Override
    protected ResponseEntity<Object> handleHttpMessageNotReadable(
            HttpMessageNotReadableException ex, HttpHeaders headers, HttpStatusCode status, WebRequest request) {
        for (Throwable cause = ex; cause != null; cause = cause.getCause()) {
            if (cause instanceof RequestBodyTooLargeException tooLarge) {
                ProblemDetail body = problem(HttpStatus.CONTENT_TOO_LARGE, "Payload too large", tooLarge.getMessage());
                return handleExceptionInternal(ex, body, headers, HttpStatus.CONTENT_TOO_LARGE, request);
            }
        }
        return super.handleHttpMessageNotReadable(ex, headers, status, request);
    }

    private static ProblemDetail problem(HttpStatus status, String title, String detail) {
        ProblemDetail body = ProblemDetail.forStatusAndDetail(status, detail);
        body.setTitle(title);
        return body;
    }
}
