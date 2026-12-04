package com.pase.order_service.exception;


import jakarta.servlet.RequestDispatcher;
import jakarta.servlet.http.HttpServletRequest;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.beans.TypeMismatchException;
import org.springframework.context.MessageSourceResolvable;
import org.springframework.data.core.PropertyReferenceException;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.lang.NonNull;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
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
 * Convierte todas las excepciones en respuestas {@code application/problem+json} (RFC 9457) con un {@code code}
 * estable, el {@code traceId} de la petición y un {@code timestamp}. Las respuestas 401/403 de la cadena de
 * seguridad las escribe {@link com.pase.order_service.security.ProblemDetailSecurityHandler} con el mismo formato.
 */
@RestControllerAdvice
public class GlobalExceptionHandler extends ResponseEntityExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(GlobalExceptionHandler.class);

    /** Clave del MDC con el id de traza de la petición (lo pone {@code TraceIdFilter}). */
    public static final String TRACE_ID_KEY = "traceId";
    /** Prefijo del campo {@code type} de los ProblemDetail; le sigue el código en minúsculas y con guiones. */
    public static final String TYPE_PREFIX = "urn:problem-type:transport-orders:";

    private static final Map<Class<? extends DomainException>, HttpStatus> STATUS_BY_EXCEPTION = Map.of(
            ResourceNotFoundException.class, HttpStatus.NOT_FOUND,
            ConflictException.class, HttpStatus.CONFLICT,
            DriverServiceUnavailableException.class, HttpStatus.SERVICE_UNAVAILABLE);

    /**
     * Errores de negocio: 404 si el recurso no existe, 409 si el estado no permite la operación, 503 si
     * driver-service no está disponible y 422 para cualquier otro.
     *
     * @param ex      excepción de dominio lanzada
     * @param request petición en curso
     * @return respuesta {@code application/problem+json}
     */
    @ExceptionHandler(DomainException.class)
    public ResponseEntity<ProblemDetail> handleDomain(DomainException ex, HttpServletRequest request) {
        HttpStatus status = STATUS_BY_EXCEPTION.getOrDefault(ex.getClass(), HttpStatus.UNPROCESSABLE_ENTITY);
        log.warn("Regla de negocio incumplida code={} status={} detail={}", ex.getCode(), status.value(), ex.getMessage());
        return problem(status, ex.getCode(), ex.getMessage(), request);
    }

    /**
     * Conflicto de bloqueo optimista: otra petición modificó el recurso a la vez. Responde 409.
     *
     * @param ex      excepción de bloqueo optimista
     * @param request petición en curso
     * @return respuesta {@code application/problem+json} con código {@code CONCURRENT_MODIFICATION}
     */
    @ExceptionHandler(ObjectOptimisticLockingFailureException.class)
    public ResponseEntity<ProblemDetail> handleOptimisticLock(ObjectOptimisticLockingFailureException ex,
                                                              HttpServletRequest request) {
        log.warn("Modificación concurrente detectada: {}", ex.getMessage());
        return problem(HttpStatus.CONFLICT, "CONCURRENT_MODIFICATION",
                "Otra petición modificó el recurso; vuelve a cargarlo e inténtalo de nuevo", request);
    }

    /**
     * Parámetro de ruta o de consulta con un tipo incorrecto (por ejemplo, un UUID mal formado). Responde 400.
     *
     * @param ex      excepción de conversión de tipo
     * @param request petición en curso
     * @return respuesta {@code application/problem+json} con código {@code INVALID_PARAMETER}
     */
    @ExceptionHandler(MethodArgumentTypeMismatchException.class)
    public ResponseEntity<ProblemDetail> handleTypeMismatch(MethodArgumentTypeMismatchException ex,
                                                            HttpServletRequest request) {
        String expected = ex.getRequiredType() == null ? "un valor válido" : describe(ex.getRequiredType());
        return problem(HttpStatus.BAD_REQUEST, "INVALID_PARAMETER",
                "El parámetro '" + ex.getName() + "' tiene un valor no válido '" + ex.getValue() + "'; se esperaba " + expected,
                request);
    }

    /**
     * Ordenación por una propiedad que no existe (por ejemplo, {@code ?sort=foo}). Responde 400.
     *
     * @param ex      excepción de Spring Data con la propiedad desconocida
     * @param request petición en curso
     * @return respuesta {@code application/problem+json} con código {@code INVALID_SORT}
     */
    @ExceptionHandler(PropertyReferenceException.class)
    public ResponseEntity<ProblemDetail> handleBadSortProperty(PropertyReferenceException ex,
                                                               HttpServletRequest request) {
        return problem(HttpStatus.BAD_REQUEST, "INVALID_SORT",
                "No se puede ordenar por '" + ex.getPropertyName() + "'", request);
    }

    /**
     * Cualquier error no previsto. Se registra completo en el log y el cliente solo recibe el {@code traceId}
     * como referencia. Responde 500.
     *
     * @param ex      excepción no controlada
     * @param request petición en curso
     * @return respuesta {@code application/problem+json} con código {@code INTERNAL_ERROR}
     */
    @ExceptionHandler(Exception.class)
    public ResponseEntity<ProblemDetail> handleUnexpected(Exception ex, HttpServletRequest request) {
        log.error("Excepción no controlada en {} {}", request.getMethod(), request.getRequestURI(), ex);
        return problem(HttpStatus.INTERNAL_SERVER_ERROR, "INTERNAL_ERROR",
                "Ocurrió un error inesperado. Referencia: " + MDC.get(TRACE_ID_KEY), request);
    }

    // ---- Excepciones de Spring MVC que gestiona ResponseEntityExceptionHandler ----

    /**
     * Errores de {@code @Valid} en el cuerpo y de conversión en los filtros de consulta (por ejemplo,
     * {@code ?status=LOST}): añade {@code errors[]} con un elemento por campo.
     */
    @Override
    protected ResponseEntity<Object> handleMethodArgumentNotValid(@NonNull MethodArgumentNotValidException ex,
                                                                  @NonNull HttpHeaders headers,
                                                                  @NonNull HttpStatusCode status,
                                                                  @NonNull WebRequest request) {
        List<Map<String, Object>> errors = ex.getBindingResult().getAllErrors().stream()
                .map(error -> error instanceof FieldError fe
                        ? fieldError(fe.getField(), fieldMessage(fe))
                        : fieldError(error.getObjectName(), error.getDefaultMessage()))
                .toList();
        ProblemDetail body = ex.getBody();
        body.setDetail("La validación de la petición falló: " + errors.size() + " campo(s) no válido(s)");
        body.setProperty("errors", errors);
        return handleExceptionInternal(ex, body, headers, status, request);
    }

    /** Errores de validación en parámetros del método (ruta, consulta, cabeceras): añade {@code errors[]}. */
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
        body.setDetail("La validación de la petición falló: " + errors.size() + " parámetro(s) no válido(s)");
        body.setProperty("errors", errors);
        return handleExceptionInternal(ex, body, headers, status, request);
    }

    /** Cuerpo ausente o JSON inválido: devuelve un mensaje claro sin detalles internos. */
    @Override
    protected ResponseEntity<Object> handleHttpMessageNotReadable(@NonNull HttpMessageNotReadableException ex,
                                                                  @NonNull HttpHeaders headers,
                                                                  @NonNull HttpStatusCode status,
                                                                  @NonNull WebRequest request) {
        ProblemDetail body = ProblemDetail.forStatusAndDetail(status, readableMessage(ex));
        body.setTitle(HttpStatus.BAD_REQUEST.getReasonPhrase());
        return handleExceptionInternal(ex, body, headers, status, request);
    }

    /** Todo ProblemDetail generado por el framework recibe también code, traceId, timestamp e instance. */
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
            log.warn("Petición rechazada status={} detail={}", statusCode.value(), problem.getDetail());
        }
        return response == null ? ResponseEntity.status(statusCode).headers(headers).build() : response;
    }

    /** Construye la respuesta {@code application/problem+json} para los handlers propios de esta clase. */
    private ResponseEntity<ProblemDetail> problem(HttpStatus status, String code, String detail,
                                                  HttpServletRequest request) {
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(status, detail);
        problem.setTitle(status.getReasonPhrase());
        enrich(problem, code, originalUri(request));
        return ResponseEntity.status(status).body(problem);
    }

    /** Cuando Tomcat rechaza una petición, la redirige a /error; aquí se informa la ruta real. */
    private static String originalUri(HttpServletRequest request) {
        Object original = request.getAttribute(RequestDispatcher.ERROR_REQUEST_URI);
        return original != null ? original.toString() : request.getRequestURI();
    }

    /** Añade {@code code}, {@code type}, {@code instance}, {@code traceId} y {@code timestamp} al ProblemDetail. */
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

    /** Los valores rechazados no se devuelven a propósito: pueden contener contraseñas u otros secretos. */
    private static Map<String, Object> fieldError(String field, String message) {
        Map<String, Object> error = new LinkedHashMap<>();
        error.put("field", field);
        error.put("message", message);
        return error;
    }

    /** Devuelve el mensaje por defecto de un error de validación. */
    private static String message(MessageSourceResolvable error) {
        return error.getDefaultMessage();
    }

    /**
     * Explica un JSON inválido sin exponer detalles internos del parser: valor de enum incorrecto, tipo incorrecto
     * o sintaxis rota. Usa las excepciones de Jackson 3 ({@code tools.jackson}), que es el que usa Spring MVC en Boot 4.
     */
    private static String readableMessage(HttpMessageNotReadableException ex) {
        if (ex.getCause() instanceof InvalidFormatException ife) {
            String field = ife.getPath().stream()
                    .map(ref -> ref.getPropertyName() != null ? ref.getPropertyName() : "[" + ref.getIndex() + "]")
                    .reduce((a, b) -> a + "." + b)
                    .orElse("body");
            return "El campo '" + field + "' tiene un valor no válido '" + ife.getValue() + "'; se esperaba "
                    + describe(ife.getTargetType());
        }
        if (ex.getCause() instanceof JacksonException) {
            return "El cuerpo de la petición no es un JSON válido";
        }
        return "Falta el cuerpo de la petición o no se puede leer";
    }

    /**
     * Mensaje de un error de campo. Si el valor no se pudo convertir al tipo del campo, se explica qué se
     * esperaba en lugar del mensaje técnico de Spring (que incluye nombres de clases Java).
     */
    private static String fieldMessage(FieldError error) {
        if (error.contains(TypeMismatchException.class)) {
            Class<?> type = error.unwrap(TypeMismatchException.class).getRequiredType();
            return "valor no válido; se esperaba " + (type == null ? "un valor válido" : describe(type));
        }
        return error.getDefaultMessage();
    }

    /** Describe el tipo esperado: los valores permitidos si es un enum, el formato si es una fecha o el nombre del tipo. */
    private static String describe(Class<?> type) {
        if (type.isEnum()) {
            return "uno de " + Arrays.toString(type.getEnumConstants());
        }
        if (type == Instant.class) {
            return "una fecha ISO-8601, por ejemplo 2026-12-01T00:00:00Z";
        }
        return type.getSimpleName();
    }
}
