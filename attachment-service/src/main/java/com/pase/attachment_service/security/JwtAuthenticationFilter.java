package com.pase.attachment_service.security;

import com.pase.attachment_service.service.JwtService;
import io.jsonwebtoken.Claims;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpHeaders;
import org.springframework.lang.NonNull;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.authentication.WebAuthenticationDetailsSource;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.List;

/**
 * Autentica las peticiones que traen {@code Authorization: Bearer <jwt>}. El usuario se construye con los
 * claims verificados del token, así que no hace falta consultar la base de datos en cada petición. Las
 * peticiones sin un token válido siguen sin autenticar y las reglas de seguridad las rechazan con 401.
 *
 * <p>No es un bean de Spring a propósito: solo se añade a la cadena de seguridad, para que Spring Boot no
 * lo registre además como un filtro de servlet normal.
 */
public class JwtAuthenticationFilter extends OncePerRequestFilter {

    /** Atributo de la petición con el motivo del rechazo, que luego muestra la respuesta 401. */
    public static final String AUTH_ERROR_ATTRIBUTE = "auth.error";
    private static final Logger log = LoggerFactory.getLogger(JwtAuthenticationFilter.class);
    private static final String BEARER_PREFIX = "Bearer ";

    private final JwtService jwtService;

    /** @param jwtService verificación de los tokens */
    public JwtAuthenticationFilter(JwtService jwtService) {
        this.jwtService = jwtService;
    }

    /**
     * Si la petición trae un token Bearer válido, deja al usuario autenticado en el contexto de seguridad;
     * si es inválido, guarda el motivo para la respuesta 401. En ambos casos continúa la cadena.
     */
    @Override
    protected void doFilterInternal(@NonNull HttpServletRequest request, @NonNull HttpServletResponse response,
                                    @NonNull FilterChain chain) throws ServletException, IOException {
        String header = request.getHeader(HttpHeaders.AUTHORIZATION);
        if (header != null && header.startsWith(BEARER_PREFIX)
                && SecurityContextHolder.getContext().getAuthentication() == null) {
            String token = header.substring(BEARER_PREFIX.length()).trim();
            jwtService.parse(token).ifPresentOrElse(
                    claims -> authenticate(claims, request),
                    () -> {
                        log.debug("Token Bearer rechazado en {} {}", request.getMethod(), request.getRequestURI());
                        request.setAttribute(AUTH_ERROR_ATTRIBUTE, "El token de acceso no es válido o ha caducado");
                    });
        }
        chain.doFilter(request, response);
    }

    /** Crea la autenticación con el {@code subject} del token y su rol como autoridad {@code ROLE_<rol>}. */
    private static void authenticate(Claims claims, HttpServletRequest request) {
        String role = claims.get(JwtService.ROLE_CLAIM, String.class);
        List<SimpleGrantedAuthority> authorities = role == null
                ? List.of()
                : List.of(new SimpleGrantedAuthority("ROLE_" + role));
        var authentication = new UsernamePasswordAuthenticationToken(claims.getSubject(), null, authorities);
        authentication.setDetails(new WebAuthenticationDetailsSource().buildDetails(request));
        SecurityContextHolder.getContext().setAuthentication(authentication);
    }
}
