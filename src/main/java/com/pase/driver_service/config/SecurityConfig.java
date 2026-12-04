package com.pase.driver_service.config;

import com.pase.driver_service.security.JwtAuthenticationFilter;
import com.pase.driver_service.security.ProblemDetailSecurityHandler;
import com.pase.driver_service.service.JwtService;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;

/**
 * Seguridad JWT sin estado: este servicio valida los tokens por sí mismo (el gateway no valida nada).
 * Todas las peticiones, salvo los endpoints públicos de abajo, necesitan un token Bearer válido firmado
 * con el {@code JWT_SECRET} compartido (el mismo que el monolito y auth-service) y emitido por
 * {@code transport-orders-api}.
 *
 * <p>Aquí no hay login: los tokens los emite auth-service (por ahora, {@code POST /api/v1/auth/login} del
 * monolito con el mismo secreto). Todavía no hay reglas por rol: el monolito solo tiene el rol USER, así que
 * cualquier token válido basta. No hay {@code PasswordEncoder} ni {@code AuthenticationManager} a propósito:
 * pertenecen al flujo de login, no a la validación.
 */
@Configuration
@EnableWebSecurity
public class SecurityConfig {

    private static final String[] PUBLIC_ENDPOINTS = {
            "/v3/api-docs/**",
            "/swagger-ui/**",
            "/swagger-ui.html",
            "/actuator/health/**",
            "/error"
    };

    /**
     * Cadena de filtros de seguridad: sin sesión ni CSRF, endpoints públicos abiertos, el resto autenticado,
     * y los errores 401/403 en formato {@code problem+json}.
     *
     * @param http          configurador de seguridad HTTP
     * @param jwtService    verificación de los tokens
     * @param problemHandler escritor de las respuestas 401/403
     * @return la cadena de filtros configurada
     * @throws Exception si la configuración de Spring Security falla
     */
    @Bean
    SecurityFilterChain securityFilterChain(HttpSecurity http, JwtService jwtService,
                                            ProblemDetailSecurityHandler problemHandler) throws Exception {
        return http
                // API JWT sin estado: no hay cookies ni sesiones, así que la protección CSRF no aplica.
                .csrf(AbstractHttpConfigurer::disable)
                .httpBasic(AbstractHttpConfigurer::disable)
                .formLogin(AbstractHttpConfigurer::disable)
                .logout(AbstractHttpConfigurer::disable)
                .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .authorizeHttpRequests(auth -> auth
                        .requestMatchers(PUBLIC_ENDPOINTS).permitAll()
                        .anyRequest().authenticated())
                .exceptionHandling(ex -> ex
                        .authenticationEntryPoint(problemHandler)
                        .accessDeniedHandler(problemHandler))
                .addFilterBefore(new JwtAuthenticationFilter(jwtService), UsernamePasswordAuthenticationFilter.class)
                .build();
    }
}
