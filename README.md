# driver-service

Microservicio de **conductores** del sistema de pedidos de transporte. Registra conductores, lista los
disponibles (activos) y permite desactivarlos. `order-service` lo consulta al asignar un conductor a un pedido.

Spring Boot 4.2 · Java 21 · PostgreSQL 16 · Flyway · JWT (HS256) · puerto **8102**.

## Endpoints

Todos requieren `Authorization: Bearer <token>`.

| Método  | Ruta                     | Descripción                                                        | Respuestas         |
|---------|--------------------------|--------------------------------------------------------------------|--------------------|
| `POST`  | `/api/v1/drivers`        | Registra un conductor (licencia única, se guarda en mayúsculas).   | 201, 400, 409      |
| `GET`   | `/api/v1/drivers`        | Lista los conductores **activos**, paginado (`page`, `size`, `sort`). | 200, 400        |
| `GET`   | `/api/v1/drivers/{id}`   | Un conductor, activo o no (lo usa order-service).                  | 200, 400, 404      |
| `PATCH` | `/api/v1/drivers/{id}`   | Cambia `name` y/o `active`. Con `{"active": false}` lo desactiva.  | 200, 400, 404, 409 |

Públicos: `/actuator/health` (y `/liveness`, `/readiness`), `/swagger-ui.html` y `/v3/api-docs` (no en prod).

Los errores siguen RFC 9457 (`application/problem+json`) con un `code` estable (`DRIVER_NOT_FOUND`,
`DRIVER_ALREADY_EXISTS`, `CONCURRENT_MODIFICATION`…) y un `traceId` igual a la cabecera `X-Request-Id`.

## Autenticación

Este servicio **no emite tokens**, solo los valida. Los emite **auth-service**, firmados con el mismo `JWT_SECRET` y con issuer `auth-service`. Copia el
`accessToken` y úsalo como Bearer (o en el botón **Authorize** de Swagger).

## Perfiles

Se eligen con la variable de entorno `SPRING_PROFILES_ACTIVE`. Sin ella se usa `dev`.

| Perfil | Uso                  | Base de datos                                    | Logs  | Swagger |
|--------|----------------------|--------------------------------------------------|-------|---------|
| `dev`  | Desarrollo local     | `localhost:5432/drivers_db`, usuario `postgres` por defecto | texto, DEBUG | sí |
| `qa`   | Entorno de pruebas   | todo por variables de entorno                    | JSON  | sí      |
| `prod` | Producción           | todo por variables de entorno                    | JSON  | no      |

## Variables de entorno

| Variable            | Obligatoria              | Descripción                                                    |
|---------------------|--------------------------|----------------------------------------------------------------|
| `DB_URL`            | sí (salvo en dev)        | JDBC, p. ej. `jdbc:postgresql://host:5432/drivers_db`          |
| `DB_USER`           | sí (salvo en dev)        | Usuario de PostgreSQL                                          |
| `DB_PASSWORD`       | sí                       | Contraseña de PostgreSQL                                       |
| `JWT_SECRET`        | sí                       | El mismo secreto que auth-service; mínimo 32 caracteres        |
| `SERVER_PORT`       | no (8102)                | Puerto HTTP                                                    |
| `LOG_FORMAT`        | no                       | `JSON` o `PLAIN`                                               |
| `JWT_EXPIRATION_MS` | no (3600000)             | Solo afecta a los tokens generados en los tests                |

Sin `DB_PASSWORD` o `JWT_SECRET` la aplicación **no arranca**: no hay valores por defecto en el repositorio.

En local, copia `.env.example` a `.env` y rellénalo. El `.env` está en `.gitignore`; lo leen tanto Spring
(al arrancar desde la raíz del proyecto) como docker compose.

## Ejecutar en local

**Con tu PostgreSQL** (base `drivers_db` creada; Flyway crea las tablas):

```bash
cp .env.example .env      # rellena DB_PASSWORD y JWT_SECRET
./mvnw spring-boot:run    # perfil dev
```

**Todo en Docker** (PostgreSQL expuesto en el puerto 5434 del host; se cambia con `DB_HOST_PORT`):

```bash
cp .env.example .env      # rellena DB_PASSWORD y JWT_SECRET
./mvnw package            # la imagen usa el jar de target/
docker compose up --build
```

Swagger: <http://localhost:8102/swagger-ui.html>

## Imagen Docker

```bash
./mvnw package                                 # genera target/driver-service-*.jar
docker build -t driver-service .
docker run -p 8102:8102 \
  -e DB_URL=jdbc:postgresql://host:5432/drivers_db -e DB_USER=... -e DB_PASSWORD=... \
  -e JWT_SECRET=... driver-service            # perfil prod por defecto; -e SPRING_PROFILES_ACTIVE=qa para QA
```

La imagen corre como usuario sin privilegios y tiene `HEALTHCHECK` sobre `/actuator/health/liveness`.

## Tests

```bash
./mvnw verify
```

Necesita Docker en marcha (Testcontainers levanta un PostgreSQL 16 real). `verify` exige al menos un 80 % de
cobertura de líneas (JaCoCo); el informe queda en `target/site/jacoco/index.html`.

## Migraciones

En `src/main/resources/db/migration` (Flyway). Nunca se edita una migración ya aplicada: siempre una nueva `V<n>__...sql`.
