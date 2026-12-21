package com.clicklease.leasedemoapp.lease.web;

import com.clicklease.leasedemoapp.lease.domain.InvalidDomainValueException;
import com.clicklease.leasedemoapp.lease.service.ApplicationNotFoundException;
import com.clicklease.leasedemoapp.lease.service.RetryNotAllowedException;
import com.fasterxml.jackson.databind.JsonMappingException;
import com.fasterxml.jackson.databind.exc.MismatchedInputException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.validation.FieldError;
import org.springframework.web.ErrorResponse;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.MissingRequestHeaderException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;

import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;
import java.util.stream.Collectors;

/**
 * Turns errors from the lease API into {@code { "errors": [ { "field", "message" } ] }}.
 * Responses never include rejected values or exception messages, and logs record only exception
 * types, because a message (from Jackson, Postgres or Hibernate) could quote the full Tax ID.
 */
@RestControllerAdvice(basePackageClasses = LeaseApplicationController.class)
public class GlobalExceptionHandler {

    static final String MALFORMED_BODY = "The request body is not valid JSON for this request";
    static final String WHOLE_DOLLARS = "Enter a whole dollar amount";
    static final String UNEXPECTED = "Something went wrong. Please try again.";

    private static final Logger log = LoggerFactory.getLogger(GlobalExceptionHandler.class);

    @ExceptionHandler(MethodArgumentNotValidException.class)
    ResponseEntity<ErrorsResponse> invalidBody(MethodArgumentNotValidException ex) {
        List<ErrorsResponse.FieldMessage> errors = ex.getBindingResult().getFieldErrors().stream()
                .sorted(Comparator.comparing(FieldError::getField))
                .map(e -> new ErrorsResponse.FieldMessage(e.getField(), e.getDefaultMessage()))
                .toList();
        return ResponseEntity.badRequest().body(new ErrorsResponse(errors));
    }

    /** Unparseable JSON, or a value of the wrong type (such as 1200.50 for the amount). */
    @ExceptionHandler(HttpMessageNotReadableException.class)
    ResponseEntity<ErrorsResponse> unreadableBody(HttpMessageNotReadableException ex) {
        if (ex.getCause() instanceof MismatchedInputException mismatch) {
            String field = fieldName(mismatch);
            if ("amountUsd".equals(field)) {
                return ResponseEntity.badRequest().body(ErrorsResponse.of(field, WHOLE_DOLLARS));
            }
            if (field != null) {
                return ResponseEntity.badRequest().body(ErrorsResponse.of(field, "Invalid value"));
            }
        }
        return ResponseEntity.badRequest().body(ErrorsResponse.of(null, MALFORMED_BODY));
    }

    @ExceptionHandler(MissingRequestHeaderException.class)
    ResponseEntity<ErrorsResponse> missingHeader(MissingRequestHeaderException ex) {
        return ResponseEntity.badRequest()
                .body(ErrorsResponse.of(ex.getHeaderName(), ex.getHeaderName() + " header is required"));
    }

    /** A header, path variable or query parameter of the wrong type. The rejected value is never echoed. */
    @ExceptionHandler(MethodArgumentTypeMismatchException.class)
    ResponseEntity<ErrorsResponse> typeMismatch(MethodArgumentTypeMismatchException ex) {
        Class<?> type = ex.getRequiredType();
        String message;
        if (type != null && type.isEnum()) {
            message = "Must be one of " + Arrays.stream(type.getEnumConstants())
                    .map(Object::toString).sorted().collect(Collectors.joining(", "));
        } else if (UUID.class.equals(type)) {
            message = "Must be a valid UUID";
        } else {
            message = "Invalid value";
        }
        return ResponseEntity.badRequest().body(ErrorsResponse.of(ex.getName(), message));
    }

    /** Domain messages are fixed text that never echoes the input. */
    @ExceptionHandler(InvalidDomainValueException.class)
    ResponseEntity<ErrorsResponse> invalidDomainValue(InvalidDomainValueException ex) {
        return ResponseEntity.badRequest().body(ErrorsResponse.of(null, ex.getMessage()));
    }

    @ExceptionHandler(ApplicationNotFoundException.class)
    ResponseEntity<ErrorsResponse> notFound(ApplicationNotFoundException ex) {
        return ResponseEntity.status(HttpStatus.NOT_FOUND).body(ErrorsResponse.of(null, ex.getMessage()));
    }

    @ExceptionHandler(RetryNotAllowedException.class)
    ResponseEntity<ErrorsResponse> retryNotAllowed(RetryNotAllowedException ex) {
        return ResponseEntity.status(HttpStatus.CONFLICT).body(ErrorsResponse.of(null, ex.getMessage()));
    }

    /**
     * Catch-all. Spring's own HTTP errors (405, 415, ...) keep their status; anything else is a
     * 500 with a generic body. Only exception types are logged, never messages.
     */
    @ExceptionHandler(Exception.class)
    ResponseEntity<ErrorsResponse> unexpected(Exception ex) {
        if (ex instanceof ErrorResponse errorResponse) {
            HttpStatusCode status = errorResponse.getStatusCode();
            return ResponseEntity.status(status).body(ErrorsResponse.of(null, "Request could not be processed"));
        }
        log.error("Unhandled {} (root cause {}); message omitted to protect sensitive data",
                ex.getClass().getName(), rootCause(ex).getClass().getName());
        return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body(ErrorsResponse.of(null, UNEXPECTED));
    }

    private static String fieldName(JsonMappingException ex) {
        List<JsonMappingException.Reference> path = ex.getPath();
        return path.isEmpty() ? null : path.get(path.size() - 1).getFieldName();
    }

    private static Throwable rootCause(Throwable ex) {
        Throwable t = ex;
        while (t.getCause() != null && t.getCause() != t) {
            t = t.getCause();
        }
        return t;
    }
}
