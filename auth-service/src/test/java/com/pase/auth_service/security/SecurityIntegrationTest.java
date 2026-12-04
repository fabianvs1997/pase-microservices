package com.pase.auth_service.security;

import com.jayway.jsonpath.JsonPath;
import com.pase.auth_service.config.JwtProperties;
import com.pase.auth_service.service.JwtService;
import com.pase.auth_service.support.PostgresContainerConfig;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

import java.lang.reflect.Constructor;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.UUID;

import static org.hamcrest.Matchers.matchesPattern;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Full application context + real PostgreSQL: verifies register, login and the security filter chain end to end. */
@SpringBootTest
@AutoConfigureMockMvc
@Import(PostgresContainerConfig.class)
@ActiveProfiles("test")
class SecurityIntegrationTest {

    private static final String REGISTER = "/api/v1/auth/register";
    private static final String LOGIN = "/api/v1/auth/login";
    private static final String ME = "/api/v1/auth/me";

    @Autowired
    private MockMvc mvc;

    @Autowired
    private JwtService jwtService;

    @Autowired
    private JwtProperties jwtProperties;

    @Test
    void registerReturns201AndUserResponse() throws Exception {
        mvc.perform(post(REGISTER).contentType(MediaType.APPLICATION_JSON).content(credentials(uniqueEmail())))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.email").exists())
                .andExpect(jsonPath("$.role").value("USER"))
                .andExpect(jsonPath("$.password").doesNotExist());
    }

    @Test
    void registeringSameEmailTwiceReturns409() throws Exception {
        String body = credentials(uniqueEmail());
        mvc.perform(post(REGISTER).contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.password").doesNotExist());

        mvc.perform(post(REGISTER).contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("USER_ALREADY_EXISTS"));
    }

    @Test
    void registerValidatesEmailAndPasswordLength() throws Exception {
        mvc.perform(post(REGISTER).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"not-an-email\",\"password\":\"short\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.length()").value(2));
    }

    @Test
    void loginReturnsBearerToken() throws Exception {
        String token = registerAndLogin();

        assertThatTokenLooksLikeJwt(token);
        mvc.perform(get(ME).header("Authorization", "Bearer " + token))
                .andExpect(status().isOk());
    }

    @Test
    void loginWithWrongPasswordReturns401() throws Exception {
        String email = uniqueEmail();
        mvc.perform(post(REGISTER).contentType(MediaType.APPLICATION_JSON).content(credentials(email)))
                .andExpect(status().isCreated());

        mvc.perform(post(LOGIN).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"" + email + "\",\"password\":\"wrong-password\"}"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("INVALID_CREDENTIALS"));
    }

    @Test
    void loginWithUnknownEmailGivesSameAnswerAsWrongPassword() throws Exception {
        mvc.perform(post(LOGIN).contentType(MediaType.APPLICATION_JSON)
                        .content(credentials(uniqueEmail())))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.detail").value("Invalid e-mail or password"));
    }

    @Test
    void meWithValidTokenReturnsCurrentUser() throws Exception {
        String email = uniqueEmail();
        String token = registerAndLogin(email);

        mvc.perform(get(ME).header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.email").value(email))
                .andExpect(jsonPath("$.role").value("USER"));
    }

    @Test
    void meWithoutTokenReturns401Problem() throws Exception {
        mvc.perform(get(ME))
                .andExpect(status().isUnauthorized())
                .andExpect(content().contentType(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(header().string("WWW-Authenticate", "Bearer"))
                .andExpect(jsonPath("$.code").value("UNAUTHORIZED"));
    }

    @Test
    void meWithExpiredTokenReturns401() throws Exception {
        String expired = jwtServiceAt(Instant.now().minus(Duration.ofHours(2)))
                .generateToken("someone@example.com", "USER");

        mvc.perform(get(ME).header("Authorization", "Bearer " + expired))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.detail").value("Access token is invalid or expired"));
    }

    @Test
    void tokenSignedWithForeignKeyReturns401() throws Exception {
        String forged = new JwtService(new JwtProperties("forged-secret-forged-secret-forged-secret!!", 60_000))
                .generateToken("admin@example.com", "ADMIN");

        mvc.perform(get(ME).header("Authorization", "Bearer " + forged))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void errorResponsesCarryTheCallersRequestIdAsTraceId() throws Exception {
        mvc.perform(get(ME).header("X-Request-Id", "client-correlation-42"))
                .andExpect(status().isUnauthorized())
                .andExpect(header().string("X-Request-Id", "client-correlation-42"))
                .andExpect(jsonPath("$.traceId").value("client-correlation-42"));
    }

    @Test
    void unsafeRequestIdIsReplacedWithGeneratedOne() throws Exception {
        mvc.perform(get(ME).header("X-Request-Id", "evil value; level=ERROR injected"))
                .andExpect(header().string("X-Request-Id", matchesPattern("[0-9a-f-]{36}")))
                .andExpect(jsonPath("$.traceId", matchesPattern("[0-9a-f-]{36}")));
    }

    @Test
    void healthAndApiDocsArePublic() throws Exception {
        mvc.perform(get("/actuator/health")).andExpect(status().isOk());
        mvc.perform(get("/v3/api-docs")).andExpect(status().isOk());
    }

    private String registerAndLogin() throws Exception {
        return registerAndLogin(uniqueEmail());
    }

    private String registerAndLogin(String email) throws Exception {
        String body = credentials(email);
        mvc.perform(post(REGISTER).contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isCreated());
        String response = mvc.perform(post(LOGIN).contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.tokenType").value("Bearer"))
                .andReturn().getResponse().getContentAsString();
        return JsonPath.read(response, "$.accessToken");
    }

    private static void assertThatTokenLooksLikeJwt(String token) {
        org.assertj.core.api.Assertions.assertThat(token.split("\\.")).hasSize(3);
    }

    /** JwtService with the application's real key but a clock fixed in the past. */
    private JwtService jwtServiceAt(Instant instant) throws Exception {
        Constructor<JwtService> constructor = JwtService.class.getDeclaredConstructor(JwtProperties.class, Clock.class);
        constructor.setAccessible(true);
        return constructor.newInstance(jwtProperties, Clock.fixed(instant, ZoneOffset.UTC));
    }

    private static String uniqueEmail() {
        return "user-" + UUID.randomUUID() + "@example.com";
    }

    private static String credentials(String email) {
        return "{\"email\":\"" + email + "\",\"password\":\"S3cure-Passw0rd\"}";
    }
}
