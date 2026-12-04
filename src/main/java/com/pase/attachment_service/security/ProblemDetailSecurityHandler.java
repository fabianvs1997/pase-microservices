package com.pase.attachment_service.security;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ProblemDetail;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.web.AuthenticationEntryPoint;
import org.springframework.security.web.access.AccessDeniedHandler;
import org.springframework.stereotype.Component;
import tools.jackson.databind.json.JsonMapper;

import java.io.IOException;
import java.net.URI;
import java.time.Instant;
import java.util.Locale;

/**
 * Escribe las respuestas 401/403 que produce la cadena de seguridad (antes de que se ejecute ningún
 * controlador) en formato {@code application/problem+json}, con {@code code}, {@code traceId} y
 * {@code timestamp}, con el mismo formato que el resto de servicios.
 *
 * <p>Usa el {@link JsonMapper} de Jackson 3, que es el que configura Spring Boot 4.
 */
@Component
public class ProblemDetailSecurityHandler implements AuthenticationEntryPoint, AccessDeniedHandler {

    /** Prefijo del campo {@code type} de los ProblemDetail; le sigue el código en minúsculas y con guiones. */
    public static final String TYPE_PREFIX = "urn:problem-type:transport-orders:";
    /** Clave del MDC con el id de traza de la petición. */
    public static final String TRACE_ID_KEY = "traceId";

    private static final Logger log = LoggerFactory.getLogger(ProblemDetailSecurityHandler.class);

    private final JsonMapper jsonMapper;

    /** @param jsonMapper serializador JSON configurado por Spring Boot */
    public ProblemDetailSecurityHandler(JsonMapper jsonMapper) {
        this.jsonMapper = jsonMapper;
    }

    /**
     * Petición sin autenticar: responde 401 con la cabecera {@code WWW-Authenticate: Bearer}. Si el filtro
     * JWT rechazó el token, el detalle lo indica; si no había token, pide autenticarse.
     */
    @Override
    public void commence(HttpServletRequest request, HttpServletResponse response,
                         AuthenticationException authException) throws IOException {
        Object error = request.getAttribute(JwtAuthenticationFilter.AUTH_ERROR_ATTRIBUTE);
        String detail = error != null ? error.toString() : "Se requiere autenticación para acceder a este recurso";
        log.warn("Petición no autenticada status=401 path={} detail={}", request.getRequestURI(), detail);
        response.setHeader(HttpHeaders.WWW_AUTHENTICATE, "Bearer");
        write(response, request, HttpStatus.UNAUTHORIZED, "UNAUTHORIZED", detail);
    }

    /** Usuario autenticado sin permiso para el recurso: responde 403. */
    @Override
    public void handle(HttpServletRequest request, HttpServletResponse response,
                       AccessDeniedException accessDeniedException) throws IOException {
        log.warn("Acceso denegado status=403 path={}", request.getRequestURI());
        write(response, request, HttpStatus.FORBIDDEN, "FORBIDDEN",
                "No tienes permiso para acceder a este recurso");
    }

    /** Escribe el ProblemDetail con {@code code}, {@code traceId} y {@code timestamp}. */
    private void write(HttpServletResponse response, HttpServletRequest request, HttpStatus status,
                       String code, String detail) throws IOException {
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(status, detail);
        problem.setTitle(status.getReasonPhrase());
        problem.setType(URI.create(TYPE_PREFIX + code.toLowerCase(Locale.ROOT).replace('_', '-')));
        problem.setInstance(URI.create(request.getRequestURI()));
        problem.setProperty("code", code);
        problem.setProperty("traceId", MDC.get(TRACE_ID_KEY));
        problem.setProperty("timestamp", Instant.now());

        response.setStatus(status.value());
        response.setContentType(MediaType.APPLICATION_PROBLEM_JSON_VALUE);
        jsonMapper.writeValue(response.getOutputStream(), problem);
    }
}
