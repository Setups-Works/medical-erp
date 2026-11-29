package com.setupsworks.meno.common.error;

import java.net.URI;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import jakarta.validation.ConstraintViolation;
import jakarta.validation.ConstraintViolationException;
import jakarta.validation.Path;

import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.servlet.mvc.method.annotation.ResponseEntityExceptionHandler;

/**
 * Turns {@link MenoException} into Problem Details (docs/api/API_GUIDELINES.md).
 * Spring's base class already renders validation and framework errors as Problem Details; the one it doesn't know is
 * {@link ConstraintViolationException}, thrown by method validation on {@code @Validated} controllers (a query or
 * path parameter outside its bounds), which would otherwise be a 500.
 */
@RestControllerAdvice
class ProblemDetailsHandler extends ResponseEntityExceptionHandler {

    private static final String TYPE_BASE = "https://meno.app/problems/";
    static final String VALIDATION_FAILED = "COMMON_VALIDATION_FAILED";

    @ExceptionHandler(MenoException.class)
    ResponseEntity<ProblemDetail> handleMenoException(MenoException ex) {
        ProblemDetail body = ProblemDetail.forStatusAndDetail(ex.status(), ex.getMessage());
        body.setType(typeFor(ex.code()));
        body.setTitle(ex.status().getReasonPhrase());
        body.setProperty("code", ex.code());
        ex.properties().forEach(body::setProperty);
        return ResponseEntity.status(ex.status()).body(body);
    }

    /**
     * A request parameter broke a constraint ({@code size=500} with {@code @Max(200)}): 400 with one
     * {@code errors[]} entry per parameter, {@code field} = the parameter name, {@code code} = the constraint
     * ({@code MAX}, {@code SIZE}, …), the same shape the web client puts next to its fields.
     */
    @ExceptionHandler(ConstraintViolationException.class)
    ResponseEntity<ProblemDetail> handleConstraintViolation(ConstraintViolationException ex) {
        HttpStatus status = HttpStatus.BAD_REQUEST;
        ProblemDetail body = ProblemDetail.forStatusAndDetail(status, "Some request values are not valid.");
        body.setType(typeFor(VALIDATION_FAILED));
        body.setTitle(status.getReasonPhrase());
        body.setProperty("code", VALIDATION_FAILED);
        List<Map<String, String>> errors = ex.getConstraintViolations().stream()
                .sorted(Comparator.comparing((ConstraintViolation<?> v) -> v.getPropertyPath().toString()))
                .map(v -> Map.of("field", leaf(v.getPropertyPath()), "code", constraintCode(v),
                        "message", String.valueOf(v.getMessage())))
                .toList();
        body.setProperty("errors", errors);
        return ResponseEntity.status(status).body(body);
    }

    /** {@code listUsers.size} → {@code size}; {@code changeAccess.r.roleCodes[0]} keeps its last node. */
    private static String leaf(Path path) {
        String name = "";
        for (Path.Node node : path) {
            name = node.getName() == null ? name : node.getName();
        }
        return name;
    }

    /** {@code jakarta.validation.constraints.Max} → {@code MAX}, {@code NotBlank} → {@code NOT_BLANK}. */
    private static String constraintCode(ConstraintViolation<?> v) {
        String simple = v.getConstraintDescriptor().getAnnotation().annotationType().getSimpleName();
        return simple.replaceAll("([a-z0-9])([A-Z])", "$1_$2").toUpperCase(Locale.ROOT);
    }

    /** {@code AUTH_INVALID_CREDENTIALS} → {@code https://meno.app/problems/auth-invalid-credentials}. */
    static URI typeFor(String code) {
        return URI.create(TYPE_BASE + code.toLowerCase(Locale.ROOT).replace('_', '-'));
    }
}
