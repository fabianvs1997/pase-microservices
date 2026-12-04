# auth-service

Servicio de autenticación de `transport-orders-api`. Registra usuarios y emite
tokens de acceso JWT (HS256). Es el único servicio que emite tokens: los demás
servicios los validan con el mismo `JWT_SECRET`.

- **Stack:** Java 21, Spring Boot 4.2.0, Spring Data JPA, Flyway, Spring Security,
  JJWT 0.12.7, springdoc-openapi 3.2.1, PostgreSQL 16, JaCoCo (mínimo 80% de líneas).
- **Puerto:** `8101` (`SERVER_PORT`).
- **Base de datos:** `auth_db` (una base por servicio, solo la tabla `users`).

## Endpoints

| Método | Ruta | Descripción |
|---|---|---|
| `POST` | `/api/v1/auth/register` | Registra un usuario (rol `USER`). Responde `201`. Email único: `409 USER_ALREADY_EXISTS`. Validación: `400`. |
| `POST` | `/api/v1/auth/login` | Devuelve el token de acceso (`accessToken`, `tokenType: Bearer`, `expiresIn` en segundos). Credenciales incorrectas: `401 INVALID_CREDENTIALS` (el mismo mensaje para email desconocido y contraseña incorrecta). |
| `GET` | `/api/v1/auth/me` | Devuelve el usuario del token Bearer. Sin token o con token inválido: `401`. |

Errores en `application/problem+json` (RFC 9457) con `code`, `traceId` y
`timestamp`: `400` validación, `401` sin token o credenciales incorrectas,
`404 USER_NOT_FOUND`, `409 USER_ALREADY_EXISTS`. Swagger UI en `/swagger-ui.html`
(con botón **Authorize**: pega el token y prueba los endpoints desde el navegador).

## Cómo funcionan los tokens

- **Firma:** HS256 con el secreto de la variable `JWT_SECRET` (mínimo 32 caracteres;
  el arranque falla si falta). El mismo valor en todos los servicios: un token
  emitido aquí vale en driver-service y en los demás sin re-login.
- **Issuer:** `auth-service`, el que validan los demás servicios.
- **Claims:** `sub` = email del usuario, `role` = `USER` o `ADMIN`.
- **Expiración:** 1 hora por defecto (`JWT_EXPIRATION_MS`, 3600000 ms).
- **Contraseñas:** nunca se guardan en claro; se guarda el hash BCrypt.

## Cómo correrlo

### Tests

```powershell
.\mvnw.cmd test
```

Los tests de repositorio y de integración usan Testcontainers (Postgres 16 real);
necesitas Docker corriendo. El resto son unitarios con Mockito y MockMvc.

Verificación completa con cobertura (falla si baja del 80%):

```powershell
.\mvnw.cmd verify
```

### Local con Postgres en Docker

```powershell
# crea un archivo .env con DB_USER, DB_PASSWORD y JWT_SECRET (nunca se sube a git)
docker compose up --build
```

El servicio queda en `http://localhost:8101`, Swagger en
`http://localhost:8101/swagger-ui.html`.

Si ya tienes un Postgres local escuchando en el `5432`, pon `DB_PORT=5433` en el `.env`
para publicar el del compose en otro puerto.

### Local con Postgres propio

```powershell
$env:DB_URL = "jdbc:postgresql://localhost:5432/auth_db"
$env:DB_USER = "postgres"
$env:DB_PASSWORD = "postgres"
$env:JWT_SECRET = "tu-secreto-de-al-menos-32-caracteres"
.\mvnw.cmd spring-boot:run
```

## Variables de entorno

| Variable | Default | Descripción |
|---|---|---|
| `DB_URL` | `jdbc:postgresql://localhost:5432/auth_db` | JDBC de Postgres |
| `DB_USER` | `postgres` | Usuario de la base |
| `DB_PASSWORD` | *(valor local en `application.yaml`)* | Contraseña de la base |
| `SERVER_PORT` | `8101` | Puerto del servicio |
| `DB_NAME` | `auth_db` | Solo `docker compose`: nombre de la base que crea el contenedor |
| `DB_PORT` | `5432` | Solo `docker compose`: puerto del host donde se publica Postgres |
| `JWT_SECRET` | *(sin default, obligatorio)* | Secreto HS256, mínimo 32 caracteres, el mismo en todos los servicios |
| `JWT_EXPIRATION_MS` | `3600000` | Expiración del token en milisegundos (1 hora) |
| `LOG_FORMAT` | `JSON` | `JSON` (estructurado) o `PLAIN` (legible) |

## Historial de commits (la estrategia)

El proyecto se construyó en 9 pasos pequeños con GitFlow: cada paso en su rama
`feature/*`, fusionada en `develop` por PR, que se puede revisar por separado:

1. Proyecto base desde Spring Initializr (Boot 4.2.0 + Java 21) — pom, mvnw, app, config.
2. Entidad User, repositorio y migración V1 — persistencia + test de repo.
3. DTOs de autenticación — contratos de entrada/salida.
4. Emisión y verificación de tokens JWT — `JwtService` + test.
5. Seguridad stateless y errores ProblemDetail — filtro JWT, 401/403, traceId.
6. Servicio de autenticación (registro y login) — lógica de negocio + tests.
7. Endpoints REST de autenticación — API pública + test de integración.
8. Dockerfile multi-stage y docker-compose local — empaquetado.
9. README del servicio — este archivo.

## Notas de Boot 4.2.0

- `spring-boot-starter-web` pasó a llamarse `spring-boot-starter-webmvc`.
- Los artefactos Testcontainers se renombraron (`testcontainers-junit-jupiter`,
  `testcontainers-postgresql`) y `PostgreSQLContainer` cambió de paquete a
  `org.testcontainers.postgresql`.
- springdoc 3.2.1, porque la línea 2.8.x solo soporta Boot 3.
- Los test slices tienen módulo y paquete propios: `@DataJpaTest` en
  `org.springframework.boot.data.jpa.test.autoconfigure`, `@AutoConfigureTestDatabase` en
  `org.springframework.boot.jdbc.test.autoconfigure` y `@AutoConfigureMockMvc` en
  `org.springframework.boot.webmvc.test.autoconfigure`.
- Spring MVC usa Jackson 3 (`tools.jackson`): el handler de seguridad usa `JsonMapper`
  y el de errores captura `JacksonException` / `InvalidFormatException` de ese paquete.
- `PropertyReferenceException` está en `org.springframework.data.core`.
- **Desviación deliberada:** `DB_USER`/`DB_PASSWORD` tienen default para que
  `./mvnw spring-boot:run` arranque sin variables de entorno; `JWT_SECRET` no tiene
  default a propósito: sin secreto el servicio no debe arrancar.
