package com.setupsworks.marunthagam.common.error;

import java.net.URI;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import jakarta.validation.ConstraintViolation;
import jakarta.validation.ConstraintViolationException;
import jakarta.validation.Path;

import org.springframework.context.MessageSourceResolvable;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.validation.FieldError;
import org.springframework.validation.method.ParameterErrors;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.context.request.WebRequest;
import org.springframework.web.method.annotation.HandlerMethodValidationException;
import org.springframework.web.servlet.mvc.method.annotation.ResponseEntityExceptionHandler;

import tools.jackson.databind.DatabindException;

/**
 * Turns {@link MarunthagamException} into Problem Details (docs/api/API_GUIDELINES.md).
 * Spring's base class already renders framework errors as Problem Details. Validation failures all get one shape,
 * code {@code COMMON_VALIDATION_FAILED} with {@code errors[]} ({@code field}, {@code code}, {@code message}) that the
 * web client puts next to its fields: an invalid {@code @Valid} body (MethodArgumentNotValidException), a parameter on
 * a controller without {@code @Validated} (HandlerMethodValidationException), and {@link ConstraintViolationException}
 * from {@code @Validated} controllers, which Spring doesn't know and would otherwise be a 500.
 */
@RestControllerAdvice
class ProblemDetailsHandler extends ResponseEntityExceptionHandler {

    private static final String TYPE_BASE = "https://meno.app/problems/";
    static final String VALIDATION_FAILED = "COMMON_VALIDATION_FAILED";

    @ExceptionHandler(MarunthagamException.class)
    ResponseEntity<ProblemDetail> handleMarunthagamException(MarunthagamException ex) {
        ProblemDetail body = ProblemDetail.forStatusAndDetail(ex.status(), ex.getMessage());
        body.setType(typeFor(ex.code()));
        body.setTitle(ex.status().getReasonPhrase());
        body.setProperty("code", ex.code());
        ex.properties().forEach(body::setProperty);
        return ResponseEntity.status(ex.status()).body(body);
    }

    /** Two people saved the same record at the same moment and the other one won: 409, the same answer as a stale {@code If-Match}. */
    @ExceptionHandler(org.springframework.dao.ConcurrencyFailureException.class)
    ResponseEntity<ProblemDetail> handleConcurrentChange(org.springframework.dao.ConcurrencyFailureException ex) {
        return handleMarunthagamException(new MarunthagamException(HttpStatus.CONFLICT, "COMMON_VERSION_CONFLICT",
                "Someone else changed this just now. Reload to see the latest, then try again."));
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

    /** An invalid {@code @Valid} request body: one entry per field ({@code lines[0].qty} keeps its path). */
    @Override
    protected ResponseEntity<Object> handleMethodArgumentNotValid(MethodArgumentNotValidException ex,
            HttpHeaders headers, HttpStatusCode status, WebRequest request) {
        List<Map<String, String>> errors = new ArrayList<>();
        ex.getBindingResult().getFieldErrors().forEach(fe -> errors.add(fieldError(fe)));
        ex.getBindingResult().getGlobalErrors().forEach(ge -> errors.add(Map.of("field", ge.getObjectName(),
                "code", resolvableCode(ge), "message", String.valueOf(ge.getDefaultMessage()))));
        return validationProblem(errors);
    }

    /** Built-in method validation (controllers without {@code @Validated}): per parameter, or per body field. */
    @Override
    protected ResponseEntity<Object> handleHandlerMethodValidationException(HandlerMethodValidationException ex,
            HttpHeaders headers, HttpStatusCode status, WebRequest request) {
        List<Map<String, String>> errors = new ArrayList<>();
        ex.getParameterValidationResults().forEach(result -> {
            if (result instanceof ParameterErrors pe) {
                pe.getFieldErrors().forEach(fe -> errors.add(fieldError(fe)));
                return;
            }
            String name = String.valueOf(result.getMethodParameter().getParameterName());
            result.getResolvableErrors().forEach(e -> errors.add(Map.of("field", name, "code", resolvableCode(e),
                    "message", String.valueOf(e.getDefaultMessage()))));
        });
        return validationProblem(errors);
    }

    /** A body Jackson can't read: names the field when it knows it, instead of Spring's bare "Failed to read request". Never echoes the value. */
    @Override
    protected ResponseEntity<Object> handleHttpMessageNotReadable(HttpMessageNotReadableException ex,
            HttpHeaders headers, HttpStatusCode status, WebRequest request) {
        if (ex.getCause() instanceof DatabindException bad && !bad.getPath().isEmpty()) {
            StringBuilder field = new StringBuilder();
            bad.getPath().forEach(ref -> {
                if (ref.getPropertyName() == null) {
                    field.append('[').append(ref.getIndex()).append(']');
                } else {
                    field.append(field.isEmpty() ? "" : ".").append(ref.getPropertyName());
                }
            });
            return validationProblem(List.of(Map.of("field", field.toString(), "code", "INVALID",
                    "message", "This value is missing or not in the expected format.")));
        }
        return super.handleHttpMessageNotReadable(ex, headers, status, request);
    }

    private static ResponseEntity<Object> validationProblem(List<Map<String, String>> errors) {
        HttpStatus status = HttpStatus.BAD_REQUEST;
        ProblemDetail body = ProblemDetail.forStatusAndDetail(status, "Some request values are not valid.");
        body.setType(typeFor(VALIDATION_FAILED));
        body.setTitle(status.getReasonPhrase());
        body.setProperty("code", VALIDATION_FAILED);
        body.setProperty("errors", errors.stream().sorted(Comparator.comparing(e -> e.get("field"))).toList());
        return ResponseEntity.status(status).body(body);
    }

    private static Map<String, String> fieldError(FieldError fe) {
        return Map.of("field", fe.getField(), "code", resolvableCode(fe),
                "message", String.valueOf(fe.getDefaultMessage()));
    }

    /**
     * Spring's codes run from specific to plain ({@code NotBlank.r.name}, …, {@code NotBlank}); the last is the
     * constraint, shaped like {@link #constraintCode}: {@code NotBlank} → {@code NOT_BLANK}.
     */
    private static String resolvableCode(MessageSourceResolvable r) {
        String[] codes = r.getCodes();
        String simple = codes == null || codes.length == 0 ? "INVALID" : codes[codes.length - 1];
        return simple.replaceAll("([a-z0-9])([A-Z])", "$1_$2").toUpperCase(Locale.ROOT);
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
