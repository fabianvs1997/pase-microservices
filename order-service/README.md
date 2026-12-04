# order-service

Microservicio de **órdenes de transporte**. Crea y consulta órdenes, controla su ciclo de vida con una máquina
de estados y les asigna un conductor validándolo contra `driver-service`.

Spring Boot 4.2 · Java 21 · PostgreSQL 16 · Flyway · JWT (HS256) · Resilience4j · puerto **8103**.

## Endpoints

Todos requieren `Authorization: Bearer <token>`.

| Método  | Ruta                            | Descripción                                                            | Respuestas              |
|---------|---------------------------------|------------------------------------------------------------------------|-------------------------|
| `POST`  | `/api/v1/orders`                | Crea una orden en `CREATED`, sin conductor.                            | 201, 400                |
| `GET`   | `/api/v1/orders/{id}`           | Una orden.                                                             | 200, 400, 404           |
| `GET`   | `/api/v1/orders`                | Lista paginada con filtros (ver abajo).                                | 200, 400                |
| `PATCH` | `/api/v1/orders/{id}/status`    | Cambia el estado según la máquina de estados.                          | 200, 400, 404, 409      |
| `POST`  | `/api/v1/orders/{id}/assign`    | Asigna un conductor de driver-service. El estado no cambia.           | 200, 400, 404, 409, 503 |

Públicos: `/actuator/health` (y `/liveness`, `/readiness`), `/swagger-ui.html` y `/v3/api-docs` (no en prod).

### Listado

`GET /api/v1/orders?status=CREATED&origin=cdmx&from=2026-12-01T00:00:00Z&page=0&size=20`

| Parámetro     | Filtro                                                                         |
|---------------|--------------------------------------------------------------------------------|
| `status`      | Estado exacto: `CREATED`, `IN_TRANSIT`, `DELIVERED`, `CANCELLED`                |
| `origin`      | El origen **contiene** el texto, sin distinguir mayúsculas                      |
| `destination` | El destino **contiene** el texto, sin distinguir mayúsculas                     |
| `from`, `to`  | Rango de `createdAt` en ISO-8601 (`2026-12-01T00:00:00Z`), extremos incluidos   |

Por defecto 20 por página (máximo 100), las más recientes primero (`createdAt` descendente).

### Máquina de estados

```
CREATED ──► IN_TRANSIT ──► DELIVERED
   │             │
   └──► CANCELLED ◄┘
```

`DELIVERED` y `CANCELLED` son terminales. Cualquier otra transición responde **409 `INVALID_STATUS_TRANSITION`**.

### Asignar conductor

Las comprobaciones se hacen en este orden:

1. La orden existe; si no, **404 `ORDER_NOT_FOUND`**.
2. Está en `CREATED`; si no, **409 `ORDER_NOT_ASSIGNABLE`**.
3. Se consulta `GET /api/v1/drivers/{driverId}` en driver-service; si responde 404, **404 `DRIVER_NOT_FOUND`**.
4. El conductor está activo; si no, **409 `DRIVER_NOT_AVAILABLE`**.
5. Se guardan `driverId` y `driverName` (el nombre de ese momento, para no consultar driver-service al leer la orden).

No hay clave foránea a conductores: viven en driver-service. Se puede reasignar mientras la orden siga en `CREATED`.

**Resiliencia:** cada llamada a driver-service tiene un timeout de 2 s y un reintento ante fallos de red, timeouts
o 5xx. Un circuit breaker deja de llamar durante 30 s si fallan al menos la mitad de las últimas 10 llamadas
(mínimo 5). Si driver-service no está disponible, la asignación responde **503 `DRIVER_SERVICE_UNAVAILABLE`**,
nunca 500.

### Errores

Siguen RFC 9457 (`application/problem+json`) con un `code` estable y un `traceId` igual a la cabecera
`X-Request-Id`:

| Estado | `code`                                                                                                  |
|--------|---------------------------------------------------------------------------------------------------------|
| 400    | `BAD_REQUEST` (con `errors[]` por campo), `INVALID_PARAMETER`, `INVALID_SORT`                            |
| 401    | `UNAUTHORIZED`                                                                                          |
| 404    | `ORDER_NOT_FOUND`, `DRIVER_NOT_FOUND`                                                                   |
| 409    | `INVALID_STATUS_TRANSITION`, `ORDER_NOT_ASSIGNABLE`, `DRIVER_NOT_AVAILABLE`, `CONCURRENT_MODIFICATION`  |
| 503    | `DRIVER_SERVICE_UNAVAILABLE`                                                                            |

`CONCURRENT_MODIFICATION`: otra petición cambió la misma orden a la vez (bloqueo optimista); basta con volver a
intentarlo.

## Autenticación

Este servicio **no emite tokens**, solo los valida. Los emite **auth-service** (`POST /api/v1/auth/login`), firmados
con el mismo `JWT_SECRET` y con issuer `auth-service`. Copia el `accessToken` y úsalo como Bearer (o en el botón
**Authorize** de Swagger).

Al asignar un conductor, order-service reenvía ese mismo token a driver-service, que también lo valida.

## Perfiles

Se eligen con la variable de entorno `SPRING_PROFILES_ACTIVE`. Sin ella se usa `dev`.

| Perfil | Uso                | Base de datos y driver-service                                                        | Logs         | Swagger |
|--------|--------------------|---------------------------------------------------------------------------------------|--------------|---------|
| `dev`  | Desarrollo local   | `localhost:5435/orders_db`, usuario `postgres` y `http://localhost:8102` por defecto  | texto, DEBUG | sí      |
| `qa`   | Entorno de pruebas | todo por variables de entorno                                                         | JSON         | sí      |
| `prod` | Producción         | todo por variables de entorno                                                         | JSON         | no      |

## Variables de entorno

| Variable                    | Obligatoria           | Descripción                                                                 |
|-----------------------------|-----------------------|-----------------------------------------------------------------------------|
| `DB_URL`                    | sí (salvo en dev)     | JDBC, p. ej. `jdbc:postgresql://host:5432/orders_db`                        |
| `DB_USER`                   | sí (salvo en dev)     | Usuario de PostgreSQL                                                       |
| `DB_PASSWORD`               | sí                    | Contraseña de PostgreSQL                                                    |
| `JWT_SECRET`                | sí                    | El mismo secreto que auth-service y driver-service; mínimo 32 caracteres    |
| `DRIVER_SERVICE_URL`        | sí (salvo en dev)     | URL base de driver-service, p. ej. `http://driver-service:8102`             |
| `SPRING_PROFILES_ACTIVE`    | no (`dev`)            | `dev`, `qa` o `prod`                                                        |
| `SERVER_PORT`               | no (8103)             | Puerto HTTP                                                                 |
| `LOG_FORMAT`                | no                    | `JSON` o `PLAIN`                                                            |
| `DOCKER_DRIVER_SERVICE_URL` | no                    | Solo docker compose: driver-service visto desde el contenedor (por defecto `http://host.docker.internal:8102`) |
| `DB_HOST_PORT`              | no (5435)             | Solo docker compose: puerto del host para PostgreSQL                        |

Sin `DB_PASSWORD` o `JWT_SECRET` la aplicación **no arranca**: no hay valores por defecto en el repositorio.

En local, copia `.env.example` a `.env` y rellénalo. El `.env` está en `.gitignore`; lo leen tanto Spring (al
arrancar desde la raíz del proyecto) como docker compose. **Los secretos van solo en `.env`, nunca en `.env.example`.**

## Ejecutar en local

Necesita driver-service en `http://localhost:8102` para asignar conductores, y auth-service para obtener tokens.

**Con el PostgreSQL de docker compose** (lo que usa dev por defecto, en el puerto 5435):

```bash
cp .env.example .env              # rellena DB_PASSWORD y JWT_SECRET
docker compose up -d postgres     # solo la base de datos
./mvnw spring-boot:run            # perfil dev
```

**Todo en Docker** (order-service y su PostgreSQL; driver-service se usa el del host):

```bash
cp .env.example .env              # rellena DB_PASSWORD y JWT_SECRET
docker compose up --build         # perfil dev
```

Dentro del contenedor, `localhost` es el propio contenedor; por eso compose llega a driver-service con
`http://host.docker.internal:8102` (`DOCKER_DRIVER_SERVICE_URL`).

Swagger: <http://localhost:8103/swagger-ui.html>

## Prueba manual

```bash
# 1. Token de auth-service
TOKEN=$(curl -s -X POST localhost:8101/api/v1/auth/login -H 'Content-Type: application/json' \
  -d '{"email":"tu@correo.com","password":"..."}' | jq -r .accessToken)

# 2. Crear una orden (201, en CREATED)
ID=$(curl -s -X POST localhost:8103/api/v1/orders -H "Authorization: Bearer $TOKEN" \
  -H 'Content-Type: application/json' \
  -d '{"origin":"Av. Reforma 222, CDMX","destination":"Blvd. 5 de Mayo 10, Puebla"}' | jq -r .id)

# 3. Asignar un conductor: inactivo → 409 DRIVER_NOT_AVAILABLE; activo → 200 con driverName
curl -s -X POST localhost:8103/api/v1/orders/$ID/assign -H "Authorization: Bearer $TOKEN" \
  -H 'Content-Type: application/json' -d '{"driverId":"<id de driver-service>"}'

# 4. Cambiar el estado: IN_TRANSIT → 200; después volver a CREATED → 409 INVALID_STATUS_TRANSITION
curl -s -X PATCH localhost:8103/api/v1/orders/$ID/status -H "Authorization: Bearer $TOKEN" \
  -H 'Content-Type: application/json' -d '{"status":"IN_TRANSIT"}'

# 5. La orden ya no sale entre las CREATED
curl -s "localhost:8103/api/v1/orders?status=CREATED" -H "Authorization: Bearer $TOKEN"
```

## Imagen Docker

```bash
docker build -t order-service .
docker run -p 8103:8103 \
  -e DB_URL=jdbc:postgresql://host:5432/orders_db -e DB_USER=... -e DB_PASSWORD=... \
  -e JWT_SECRET=... -e DRIVER_SERVICE_URL=http://driver-service:8102 \
  order-service                                # perfil prod por defecto; -e SPRING_PROFILES_ACTIVE=qa para QA
```

La imagen corre como usuario sin privilegios y tiene `HEALTHCHECK` sobre `/actuator/health/liveness`.

## Tests

```bash
./mvnw verify
```

Necesita Docker en marcha (Testcontainers levanta un PostgreSQL 16 real). Incluye la prueba manual completa como
test de integración (`OrderFlowIntegrationTest`), con un driver-service simulado. `verify` exige al menos un 80 % de
cobertura de líneas (JaCoCo); el informe queda en `target/site/jacoco/index.html`.

## Migraciones

En `src/main/resources/db/migration` (Flyway). Nunca se edita una migración ya aplicada: siempre una nueva
`V<n>__...sql`.
