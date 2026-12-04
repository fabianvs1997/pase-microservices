package com.pase.auth_service.exception;

import jakarta.servlet.RequestDispatcher;
import jakarta.servlet.http.HttpServletRequest;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.context.MessageSourceResolvable;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.core.PropertyReferenceException;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.lang.NonNull;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.security.core.AuthenticationException;
import org.springframework.validation.FieldError;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.context.request.ServletWebRequest;
import org.springframework.web.context.request.WebRequest;
import org.springframework.web.method.annotation.HandlerMethodValidationException;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.servlet.mvc.method.annotation.ResponseEntityExceptionHandler;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.exc.InvalidFormatException;

import java.net.URI;
import java.time.Instant;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Turns every error into an RFC 9457 {@code application/problem+json} body with:
 * {@code type, title, status, detail, instance} plus {@code code}, {@code traceId}, {@code timestamp}
 * and, for validation failures, {@code errors[]} with one entry per invalid field.
 *
 * <p>Failed logins always answer the same 401 {@code INVALID_CREDENTIALS}, whether the e-mail
 * is unknown or the password is wrong, so accounts cannot be enumerated.
 */
@RestControllerAdvice
public class GlobalExceptionHandler extends ResponseEntityExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(GlobalExceptionHandler.class);

    public static final String TRACE_ID_KEY = "traceId";
    private static final String TYPE_PREFIX = "urn:problem-type:transport-orders:";

    private static final Map<Class<? extends DomainException>, HttpStatus> STATUS_BY_EXCEPTION = Map.of(
            ResourceNotFoundException.class, HttpStatus.NOT_FOUND,
            DuplicateResourceException.class, HttpStatus.CONFLICT);

    @ExceptionHandler(DomainException.class)
    public ResponseEntity<ProblemDetail> handleDomain(DomainException ex, HttpServletRequest request) {
        HttpStatus status = STATUS_BY_EXCEPTION.getOrDefault(ex.getClass(), HttpStatus.UNPROCESSABLE_ENTITY);
        log.warn("Business rule violated code={} status={} detail={}", ex.getCode(), status.value(), ex.getMessage());
        return problem(status, ex.getCode(), ex.getMessage(), request);
    }

    @ExceptionHandler(AuthenticationException.class)
    public ResponseEntity<ProblemDetail> handleAuthentication(AuthenticationException ex,
                                                              HttpServletRequest request) {
        log.warn("Authentication failed: {}", ex.getClass().getSimpleName());
        // Same message for unknown e-mail and wrong password, so accounts cannot be enumerated.
        return problem(HttpStatus.UNAUTHORIZED, "INVALID_CREDENTIALS", "Invalid e-mail or password", request);
    }

    @ExceptionHandler(ObjectOptimisticLockingFailureException.class)
    public ResponseEntity<ProblemDetail> handleOptimisticLock(ObjectOptimisticLockingFailureException ex,
                                                              HttpServletRequest request) {
        log.warn("Concurrent modification detected: {}", ex.getMessage());
        return problem(HttpStatus.CONFLICT, "CONCURRENT_MODIFICATION",
                "The resource was modified by another request; reload it and try again", request);
    }

    @ExceptionHandler(DataIntegrityViolationException.class)
    public ResponseEntity<ProblemDetail> handleDataIntegrity(DataIntegrityViolationException ex,
                                                             HttpServletRequest request) {
        log.warn("Data integrity violation: {}", ex.getMostSpecificCause().getMessage());
        return problem(HttpStatus.CONFLICT, "DATA_INTEGRITY_VIOLATION",
                "The request conflicts with existing data", request);
    }

    @ExceptionHandler(MethodArgumentTypeMismatchException.class)
    public ResponseEntity<ProblemDetail> handleTypeMismatch(MethodArgumentTypeMismatchException ex,
                                                            HttpServletRequest request) {
        String expected = ex.getRequiredType() == null ? "a valid value" : describe(ex.getRequiredType());
        return problem(HttpStatus.BAD_REQUEST, "INVALID_PARAMETER",
                "Parameter '" + ex.getName() + "' has invalid value '" + ex.getValue() + "'; expected " + expected,
                request);
    }

    @ExceptionHandler(PropertyReferenceException.class)
    public ResponseEntity<ProblemDetail> handleBadSortProperty(PropertyReferenceException ex,
                                                               HttpServletRequest request) {
        return problem(HttpStatus.BAD_REQUEST, "INVALID_SORT",
                "Cannot sort by '" + ex.getPropertyName() + "'", request);
    }

    @ExceptionHandler(Exception.class)
    public ResponseEntity<ProblemDetail> handleUnexpected(Exception ex, HttpServletRequest request) {
        log.error("Unhandled exception on {} {}", request.getMethod(), request.getRequestURI(), ex);
        return problem(HttpStatus.INTERNAL_SERVER_ERROR, "INTERNAL_ERROR",
                "An unexpected error occurred. Reference: " + MDC.get(TRACE_ID_KEY), request);
    }

    // ---- Spring MVC exceptions handled by ResponseEntityExceptionHandler ----

    @Override
    protected ResponseEntity<Object> handleMethodArgumentNotValid(@NonNull MethodArgumentNotValidException ex,
                                                                  @NonNull HttpHeaders headers,
                                                                  @NonNull HttpStatusCode status,
                                                                  @NonNull WebRequest request) {
        List<Map<String, Object>> errors = ex.getBindingResult().getAllErrors().stream()
                .map(error -> error instanceof FieldError fe
                        ? fieldError(fe.getField(), fe.getDefaultMessage())
                        : fieldError(error.getObjectName(), error.getDefaultMessage()))
                .toList();
        ProblemDetail body = ex.getBody();
        body.setDetail("Request validation failed: " + errors.size() + " invalid field(s)");
        body.setProperty("errors", errors);
        return handleExceptionInternal(ex, body, headers, status, request);
    }

    @Override
    protected ResponseEntity<Object> handleHandlerMethodValidationException(
            @NonNull HandlerMethodValidationException ex, @NonNull HttpHeaders headers,
            @NonNull HttpStatusCode status, @NonNull WebRequest request) {
        List<Map<String, Object>> errors = ex.getParameterValidationResults().stream()
                .flatMap(result -> result.getResolvableErrors().stream()
                        .map(error -> fieldError(result.getMethodParameter().getParameterName(),
                                message(error))))
                .toList();
        ProblemDetail body = ex.getBody();
        body.setDetail("Request validation failed: " + errors.size() + " invalid parameter(s)");
        body.setProperty("errors", errors);
        return handleExceptionInternal(ex, body, headers, status, request);
    }

    @Override
    protected ResponseEntity<Object> handleHttpMessageNotReadable(@NonNull HttpMessageNotReadableException ex,
                                                                  @NonNull HttpHeaders headers,
                                                                  @NonNull HttpStatusCode status,
                                                                  @NonNull WebRequest request) {
        ProblemDetail body = ProblemDetail.forStatusAndDetail(status, readableMessage(ex));
        body.setTitle(HttpStatus.BAD_REQUEST.getReasonPhrase());
        return handleExceptionInternal(ex, body, headers, status, request);
    }

    /** Every framework-generated ProblemDetail also gets code, traceId, timestamp and instance. */
    @Override
    protected @NonNull ResponseEntity<Object> handleExceptionInternal(@NonNull Exception ex, Object body,
                                                                      @NonNull HttpHeaders headers,
                                                                      @NonNull HttpStatusCode statusCode,
                                                                      @NonNull WebRequest request) {
        ResponseEntity<Object> response = super.handleExceptionInternal(ex, body, headers, statusCode, request);
        if (response != null && response.getBody() instanceof ProblemDetail problem) {
            String code = HttpStatus.resolve(statusCode.value()) == null
                    ? "HTTP_" + statusCode.value()
                    : HttpStatus.valueOf(statusCode.value()).name();
            enrich(problem, code, request instanceof ServletWebRequest swr ? originalUri(swr.getRequest()) : null);
            log.warn("Request rejected status={} detail={}", statusCode.value(), problem.getDetail());
        }
        return response == null ? ResponseEntity.status(statusCode).headers(headers).build() : response;
    }

    private ResponseEntity<ProblemDetail> problem(HttpStatus status, String code, String detail,
                                                  HttpServletRequest request) {
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(status, detail);
        problem.setTitle(status.getReasonPhrase());
        enrich(problem, code, originalUri(request));
        return ResponseEntity.status(status).body(problem);
    }

    /** When Tomcat rejects a request it is re-dispatched to /error; report the real path. */
    private static String originalUri(HttpServletRequest request) {
        Object original = request.getAttribute(RequestDispatcher.ERROR_REQUEST_URI);
        return original != null ? original.toString() : request.getRequestURI();
    }

    private static void enrich(ProblemDetail problem, String code, String path) {
        if (problem.getProperties() == null || !problem.getProperties().containsKey("code")) {
            problem.setProperty("code", code);
        }
        problem.setType(URI.create(TYPE_PREFIX + code.toLowerCase(Locale.ROOT).replace('_', '-')));
        if (path != null) {
            problem.setInstance(URI.create(path));
        }
        problem.setProperty("traceId", MDC.get(TRACE_ID_KEY));
        problem.setProperty("timestamp", Instant.now());
    }

    /** Rejected values are deliberately not echoed back: they may contain passwords or other secrets. */
    private static Map<String, Object> fieldError(String field, String message) {
        Map<String, Object> error = new LinkedHashMap<>();
        error.put("field", field);
        error.put("message", message);
        return error;
    }

    private static String message(MessageSourceResolvable error) {
        return error.getDefaultMessage();
    }

    /** Explains bad JSON without leaking parser internals: wrong enum value, wrong type or broken syntax. */
    private static String readableMessage(HttpMessageNotReadableException ex) {
        if (ex.getCause() instanceof InvalidFormatException ife) {
            String field = ife.getPath().stream()
                    .map(ref -> ref.getPropertyName() != null ? ref.getPropertyName() : "[" + ref.getIndex() + "]")
                    .reduce((a, b) -> a + "." + b)
                    .orElse("body");
            return "Field '" + field + "' has invalid value '" + ife.getValue() + "'; expected "
                    + describe(ife.getTargetType());
        }
        if (ex.getCause() instanceof JacksonException) {
            return "Malformed JSON request body";
        }
        return "Request body is missing or unreadable";
    }

    private static String describe(Class<?> type) {
        if (type.isEnum()) {
            return "one of " + Arrays.toString(type.getEnumConstants());
        }
        return type.getSimpleName();
    }
}
