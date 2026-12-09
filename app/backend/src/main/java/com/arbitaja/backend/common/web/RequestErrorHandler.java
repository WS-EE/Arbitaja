package com.arbitaja.backend.common.web;

import com.fasterxml.jackson.annotation.JsonProperty;
import com.fasterxml.jackson.databind.JsonMappingException;
import lombok.extern.log4j.Log4j2;
import org.springframework.beans.TypeMismatchException;
import org.hibernate.query.sqm.PathElementException;
import org.springframework.core.Ordered;
import org.springframework.dao.InvalidDataAccessApiUsageException;
import org.springframework.core.annotation.Order;
import org.springframework.data.mapping.PropertyReferenceException;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.lang.NonNull;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.context.request.WebRequest;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.servlet.mvc.method.annotation.ResponseEntityExceptionHandler;

import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/**
 * Spring MVC's own request errors (bad JSON, a wrongly typed or missing parameter, an unknown
 * method or path, an unknown sort property) with their real status, in the {@link ErrorResponse}
 * shape, for every controller (spec 0002, problem 4). It runs before the module handlers, whose
 * catch-all {@code Exception} handler would otherwise answer these with 500; they keep handling the
 * domain exceptions. Messages never contain internal class names.
 */
@Log4j2
@Order(Ordered.HIGHEST_PRECEDENCE)
@RestControllerAdvice
public class RequestErrorHandler extends ResponseEntityExceptionHandler {

    static final String INVALID_INPUT = "Invalid input";
    private static final Pattern UNRESOLVED_ATTRIBUTE = Pattern.compile("attribute '([^']+)'");

    /** A {@code sort} on a property the entity doesn't have, e.g. {@code ?sort=bogus}, on a derived query. */
    @ExceptionHandler(PropertyReferenceException.class)
    public ResponseEntity<Object> handleUnknownSortProperty(PropertyReferenceException ex) {
        log.warn("Unknown property in request: {}", ex.getMessage());
        return unknownSort(ex.getPropertyName());
    }

    /**
     * The same on an {@code @Query} method: Hibernate can't resolve the sort path, and Spring wraps it.
     * Any other misuse is a programming error: 500, the same answer as the module handlers' catch-all
     * (rethrowing would skip them and reach the servlet container's error page instead).
     */
    @ExceptionHandler(InvalidDataAccessApiUsageException.class)
    public ResponseEntity<Object> handleDataAccessMisuse(InvalidDataAccessApiUsageException ex) {
        for (Throwable cause = ex; cause != null; cause = cause.getCause()) {
            if (cause instanceof PathElementException pathError) {
                log.warn("Unknown property in request: {}", pathError.getMessage());
                Matcher attribute = UNRESOLVED_ATTRIBUTE.matcher(String.valueOf(pathError.getMessage()));
                return unknownSort(attribute.find() ? attribute.group(1) : "that property");
            }
        }
        log.error("Unexpected error: ", ex);
        return body(HttpStatus.INTERNAL_SERVER_ERROR, "Internal server error", "An unexpected error occurred");
    }

    private static ResponseEntity<Object> unknownSort(String property) {
        return body(HttpStatus.BAD_REQUEST, INVALID_INPUT, "Can't sort by '" + property + "'");
    }

    @Override
    protected ResponseEntity<Object> handleHttpMessageNotReadable(@NonNull HttpMessageNotReadableException ex,
        @NonNull HttpHeaders headers, @NonNull HttpStatusCode status, @NonNull WebRequest request) {
        log.warn("Unreadable request body: {}", ex.getMessage());
        return body(status, INVALID_INPUT, unreadableBodyMessage(ex));
    }

    @Override
    protected ResponseEntity<Object> handleTypeMismatch(@NonNull TypeMismatchException ex,
        @NonNull HttpHeaders headers, @NonNull HttpStatusCode status, @NonNull WebRequest request) {
        String name = ex instanceof MethodArgumentTypeMismatchException mismatch ? mismatch.getName() : ex.getPropertyName();
        return body(status, INVALID_INPUT, "Invalid value for '" + name + "'" + expected(ex.getRequiredType()));
    }

    /**
     * A {@code @Valid} body that breaks its annotations: {@code "<field>: <reason>"}, one per field,
     * using the JSON names scripts send ({@code competition_id}, not {@code competitionId}).
     */
    @Override
    protected ResponseEntity<Object> handleMethodArgumentNotValid(@NonNull MethodArgumentNotValidException ex,
        @NonNull HttpHeaders headers, @NonNull HttpStatusCode status, @NonNull WebRequest request) {
        Class<?> target = ex.getTarget() == null ? null : ex.getTarget().getClass();
        String message = ex.getBindingResult().getFieldErrors().stream()
            .map(error -> jsonName(target, error.getField()) + ": " + error.getDefaultMessage())
            .distinct()
            .sorted()
            .collect(Collectors.joining("; "));
        if (message.isEmpty()) {
            message = ex.getBindingResult().getGlobalErrors().stream()
                .map(error -> String.valueOf(error.getDefaultMessage()))
                .collect(Collectors.joining("; "));
        }
        log.warn("Invalid request body: {}", message);
        return body(status, INVALID_INPUT, message);
    }

    /** The JSON property name of a DTO field ({@code @JsonProperty}), or the field name itself. */
    static String jsonName(Class<?> type, String field) {
        for (Class<?> c = type; c != null && c != Object.class; c = c.getSuperclass()) {
            try {
                JsonProperty property = c.getDeclaredField(field).getAnnotation(JsonProperty.class);
                return property != null && !property.value().isEmpty() ? property.value() : field;
            } catch (NoSuchFieldException ignored) {
                // a field of a superclass, or a nested path such as roles[0].id
            }
        }
        return field;
    }

    @Override
    protected ResponseEntity<Object> handleMissingServletRequestParameter(@NonNull MissingServletRequestParameterException ex,
        @NonNull HttpHeaders headers, @NonNull HttpStatusCode status, @NonNull WebRequest request) {
        return body(status, INVALID_INPUT, "Required parameter '" + ex.getParameterName() + "' is missing");
    }

    /** Every other Spring MVC error (405, 415, 404 for an unknown path, …): its own status and reason. */
    @Override
    protected ResponseEntity<Object> handleExceptionInternal(@NonNull Exception ex, Object body,
        @NonNull HttpHeaders headers, @NonNull HttpStatusCode status, @NonNull WebRequest request) {
        if (status.is5xxServerError()) {
            log.error("Request failed: ", ex);
        } else {
            log.warn("Request refused ({}): {}", status.value(), ex.getMessage());
        }
        HttpStatus known = HttpStatus.resolve(status.value());
        String reason = known == null ? "Error" : known.getReasonPhrase();
        String message = status.is5xxServerError() ? "An unexpected error occurred" : reason;
        return ResponseEntity.status(status).headers(headers).body(new ErrorResponse(reason, message));
    }

    private static ResponseEntity<Object> body(HttpStatusCode status, String error, String message) {
        return ResponseEntity.status(status).body(new ErrorResponse(error, message));
    }

    /** Names the field when Jackson knows it (a wrong type), else says the JSON is malformed. */
    static String unreadableBodyMessage(HttpMessageNotReadableException ex) {
        if (ex.getCause() instanceof JsonMappingException mapping && !mapping.getPath().isEmpty()) {
            String field = mapping.getPath().stream()
                .map(ref -> ref.getFieldName() != null ? ref.getFieldName() : "[" + ref.getIndex() + "]")
                .collect(Collectors.joining(".")).replace(".[", "[");
            return "Field '" + field + "' has an invalid value";
        }
        if (ex.getCause() == null && ex.getMessage() != null && ex.getMessage().startsWith("Required request body is missing")) {
            return "The request body is missing";
        }
        return "The request body is not valid JSON";
    }

    private static String expected(Class<?> type) {
        if (type == null) {
            return "";
        }
        if (Number.class.isAssignableFrom(type) || (type.isPrimitive() && type != boolean.class)) {
            return ": expected a number";
        }
        if (type == Boolean.class || type == boolean.class) {
            return ": expected true or false";
        }
        return "";
    }
}
