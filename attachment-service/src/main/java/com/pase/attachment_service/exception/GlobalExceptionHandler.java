package com.pase.attachment_service.exception;

import jakarta.servlet.RequestDispatcher;
import jakarta.servlet.http.HttpServletRequest;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.lang.NonNull;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.context.request.ServletWebRequest;
import org.springframework.web.context.request.WebRequest;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.multipart.MaxUploadSizeExceededException;
import org.springframework.web.servlet.mvc.method.annotation.ResponseEntityExceptionHandler;

import java.net.URI;
import java.time.Instant;
import java.util.Arrays;
import java.util.Locale;
import java.util.Map;

/**
 * Convierte todas las excepciones en respuestas {@code application/problem+json} (RFC 9457) con un {@code code}
 * estable, el {@code traceId} de la petición y un {@code timestamp}. Las respuestas 401/403 de la cadena de
 * seguridad las escribe {@link com.pase.attachment_service.security.ProblemDetailSecurityHandler} con el mismo
 * formato.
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
            FileValidationException.class, HttpStatus.BAD_REQUEST,
            OrderServiceUnavailableException.class, HttpStatus.SERVICE_UNAVAILABLE);

    /**
     * Errores de negocio: 404 si el recurso no existe, 409 si la orden no admite adjuntos, 400 si el archivo
     * no es válido, 503 si order-service no está disponible y 422 para cualquier otro.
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
     * Parámetro de ruta o de consulta con un tipo incorrecto (por ejemplo, un UUID mal formado o un
     * {@code kind} desconocido). Responde 400.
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
     * Archivo mayor que {@code spring.servlet.multipart.max-file-size}: es un archivo no válido más, así que
     * responde 400 {@code INVALID_FILE} en lugar del 413 por defecto.
     */
    @Override
    protected ResponseEntity<Object> handleMaxUploadSizeExceededException(
            @NonNull MaxUploadSizeExceededException ex, @NonNull HttpHeaders headers,
            @NonNull HttpStatusCode status, @NonNull WebRequest request) {
        ProblemDetail body = ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST,
                "El archivo supera el tamaño máximo permitido");
        body.setTitle(HttpStatus.BAD_REQUEST.getReasonPhrase());
        body.setProperty("code", FileValidationException.CODE);
        return handleExceptionInternal(ex, body, headers, HttpStatus.BAD_REQUEST, request);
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
        String finalCode = problem.getProperties().get("code").toString();
        problem.setType(URI.create(TYPE_PREFIX + finalCode.toLowerCase(Locale.ROOT).replace('_', '-')));
        if (path != null) {
            problem.setInstance(URI.create(path));
        }
        problem.setProperty("traceId", MDC.get(TRACE_ID_KEY));
        problem.setProperty("timestamp", Instant.now());
    }

    /** Describe el tipo esperado: los valores permitidos si es un enum o el nombre del tipo. */
    private static String describe(Class<?> type) {
        if (type.isEnum()) {
            return "uno de " + Arrays.toString(type.getEnumConstants());
        }
        return type.getSimpleName();
    }
}
