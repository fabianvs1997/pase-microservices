package com.pase.attachment_service.config;

import com.pase.attachment_service.exception.GlobalExceptionHandler;
import jakarta.servlet.DispatcherType;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.lang.NonNull;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.UUID;
import java.util.regex.Pattern;

import static net.logstash.logback.argument.StructuredArguments.kv;

/**
 * Asigna a cada petición un identificador de correlación: reutiliza el {@code X-Request-Id} entrante
 * si es válido o genera uno nuevo. El identificador se guarda en el MDC como {@code traceId} (así aparece
 * en todas las líneas de log de la petición), se devuelve en la cabecera {@code X-Request-Id} de la
 * respuesta y se incluye en los cuerpos de error.
 *
 * <p>Se ejecuta antes que cualquier otro filtro y también en la redirección interna de Tomcat a
 * {@code /error}, donde reutiliza el identificador original. Al terminar cada petición registra una
 * línea de acceso en el logger {@code http.access} con método, ruta, estado y duración.
 */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE)
public class TraceIdFilter extends OncePerRequestFilter {

    /** Cabecera HTTP con la que se recibe y se devuelve el identificador de correlación. */
    public static final String REQUEST_ID_HEADER = "X-Request-Id";
    private static final String TRACE_ID_ATTRIBUTE = TraceIdFilter.class.getName() + ".traceId";
    private static final Pattern SAFE_ID = Pattern.compile("[A-Za-z0-9._-]{8,64}");
    private static final Logger log = LoggerFactory.getLogger("http.access");

    /**
     * Activa el filtro también en la redirección a {@code /error}, para que la respuesta de error
     * conserve el mismo {@code traceId}.
     *
     * @return siempre {@code false}
     */
    @Override
    protected boolean shouldNotFilterErrorDispatch() {
        return false;
    }

    /**
     * Publica el {@code traceId} en el MDC y en la respuesta, ejecuta el resto de la cadena, registra
     * la línea de acceso y limpia el MDC al terminar.
     *
     * @param request  petición en curso
     * @param response respuesta en curso
     * @param chain    resto de la cadena de filtros
     * @throws ServletException si algún filtro o el servlet falla
     * @throws IOException      si hay un error de entrada/salida
     */
    @Override
    protected void doFilterInternal(@NonNull HttpServletRequest request, @NonNull HttpServletResponse response,
                                    @NonNull FilterChain chain) throws ServletException, IOException {
        String traceId = resolveTraceId(request);
        request.setAttribute(TRACE_ID_ATTRIBUTE, traceId);
        MDC.put(GlobalExceptionHandler.TRACE_ID_KEY, traceId);
        response.setHeader(REQUEST_ID_HEADER, traceId);

        long start = System.nanoTime();
        try {
            chain.doFilter(request, response);
        } finally {
            if (request.getDispatcherType() == DispatcherType.REQUEST) {
                log.info("{} {} -> {}", request.getMethod(), request.getRequestURI(), response.getStatus(),
                        kv("method", request.getMethod()),
                        kv("path", request.getRequestURI()),
                        kv("status", response.getStatus()),
                        kv("durationMs", (System.nanoTime() - start) / 1_000_000));
            }
            MDC.remove(GlobalExceptionHandler.TRACE_ID_KEY);
        }
    }

    /**
     * Obtiene el identificador de la petición: el ya asignado (en la redirección a {@code /error}),
     * el de la cabecera {@code X-Request-Id} si es seguro, o un UUID nuevo.
     */
    private static String resolveTraceId(HttpServletRequest request) {
        Object existing = request.getAttribute(TRACE_ID_ATTRIBUTE);
        if (existing != null) {
            return existing.toString();
        }
        String incoming = request.getHeader(REQUEST_ID_HEADER);
        // Solo se aceptan identificadores que no puedan inyectar nada en los logs ni en las cabeceras.
        return incoming != null && SAFE_ID.matcher(incoming).matches() ? incoming : UUID.randomUUID().toString();
    }
}
