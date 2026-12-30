package com.example.demo.exception;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.dao.TransientDataAccessException;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.transaction.CannotCreateTransactionException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.context.request.WebRequest;
import org.springframework.web.method.annotation.HandlerMethodValidationException;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.servlet.mvc.method.annotation.ResponseEntityExceptionHandler;

@RestControllerAdvice
public class ApiExceptionHandler extends ResponseEntityExceptionHandler {

    private static final Logger log =
            LoggerFactory.getLogger(ApiExceptionHandler.class);

    // Define a consistent error response format.
    public record ApiError(
            int status,
            String code,
            String message
    ) {
    }

    // Handle Spring MVC exceptions and preserve HTTP status codes.
    @Override
    protected ResponseEntity<Object> handleExceptionInternal(
            Exception ex,
            Object body,
            HttpHeaders headers,
            HttpStatusCode status,
            WebRequest request) {

        String message = switch (ex) {

            case MethodArgumentNotValidException invalid ->
                    invalid.getBindingResult()
                            .getFieldErrors()
                            .stream()
                            .map(error -> error.getField()
                                    + " " + error.getDefaultMessage())
                            .sorted()
                            .findFirst()
                            .orElse("Invalid request body");

            case HttpMessageNotReadableException ignored ->
                    "Invalid JSON or field type";

            case MissingServletRequestParameterException missing ->
                    "Missing parameter: " + missing.getParameterName();

            case MethodArgumentTypeMismatchException mismatch ->
                    "Invalid parameter: " + mismatch.getName();

            case HandlerMethodValidationException invalid ->
                    invalid.getParameterValidationResults()
                            .stream()
                            .map(result ->
                                    result.getMethodParameter()
                                            .getParameterName())
                            .findFirst()
                            .map(name -> "Invalid parameter: " + name)
                            .orElse("Invalid request parameters");

            case ResponseStatusException failure
                    when failure.getReason() != null ->
                    failure.getReason();

            default -> "Request failed";
        };

        if (status.is5xxServerError()) {
            log.error("MVC request failed", ex);
            message = "Internal server error";
        }

        HttpStatus known = HttpStatus.resolve(status.value());

        String code = known == null
                ? "HTTP_" + status.value()
                : known.name();

        return super.handleExceptionInternal(
                ex,
                new ApiError(status.value(), code, message),
                headers,
                status,
                request
        );
    }

    // Handle temporary database failures.
    @ExceptionHandler({
            DataAccessResourceFailureException.class,
            TransientDataAccessException.class,
            CannotCreateTransactionException.class
    })
    public ResponseEntity<ApiError> unavailable(Exception ex) {

        log.error("Database temporarily unavailable", ex);

        return ResponseEntity.status(503).body(
                new ApiError(
                        503,
                        "SERVICE_UNAVAILABLE",
                        "Database temporarily unavailable"
                )
        );
    }

    // Handle unexpected exceptions.
    @ExceptionHandler(Exception.class)
    public ResponseEntity<ApiError> unexpected(Exception ex) {

        log.error("Unexpected request failure", ex);

        return ResponseEntity.internalServerError().body(
                new ApiError(
                        500,
                        "INTERNAL_SERVER_ERROR",
                        "Internal server error"
                )
        );
    }
}
