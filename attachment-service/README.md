# attachment-service

Microservicio de **archivos adjuntos de órdenes de transporte**. Sube, lista y descarga documentos PDF e imágenes
PNG/JPEG de la asignación de una orden, comprobando contra `order-service` que la orden existe y tiene conductor.

Spring Boot 4.2 · Java 21 · PostgreSQL 16 · Flyway · JWT (HS256) · Resilience4j · puerto **8104**.

## Endpoints

Todos requieren `Authorization: Bearer <token>`.

| Método | Ruta                                                            | Descripción                                            | Respuestas              |
|--------|-----------------------------------------------------------------|--------------------------------------------------------|-------------------------|
| `POST` | `/api/v1/orders/{orderId}/attachments?kind=DOCUMENT\|IMAGE`      | Sube un archivo (multipart, parte `file`).             | 201, 400, 404, 409, 503 |
| `GET`  | `/api/v1/orders/{orderId}/attachments`                          | Archivos de la orden, del más antiguo al más reciente. | 200, 400, 404, 503      |
| `GET`  | `/api/v1/orders/{orderId}/attachments/{attachmentId}/download` | Descarga un archivo.                                   | 200, 400, 404           |

Públicos: `/actuator/health` (y `/liveness`, `/readiness`), `/swagger-ui.html` y `/v3/api-docs`.

### Subir un archivo

| `kind`     | Tipos admitidos           | Extensiones          |
|------------|---------------------------|----------------------|
| `DOCUMENT` | `application/pdf`         | `pdf`                |
| `IMAGE`    | `image/png`, `image/jpeg` | `png`, `jpg`, `jpeg` |

Las comprobaciones se hacen en este orden:

1. Se consulta `GET /api/v1/orders/{orderId}` en order-service; si responde 404, **404 `ORDER_NOT_FOUND`**.
2. La orden tiene conductor asignado; si no, **409 `ORDER_NOT_ASSIGNED`**. El estado de la orden no importa.
3. El archivo es válido para su `kind`; si no, **400 `INVALID_FILE`**:
   - no está vacío y pesa como máximo **5 MB**;
   - la extensión y el `Content-Type` declarado corresponden al `kind` (`application/octet-stream` se acepta);
   - los primeros bytes del archivo (su firma real) son de un tipo admitido: un ejecutable renombrado a `.pdf` se
     rechaza aunque diga ser `application/pdf`.
4. Se guarda el archivo en disco con un nombre generado (`<uuid>.<ext>`) y sus metadatos en la base de datos. Si
   fallan los metadatos, se borra el archivo para no dejar huérfanos.

Responde **201** con los metadatos y la cabecera `Location` apuntando a la URL de descarga.

Del nombre que envía el cliente solo se guarda el último segmento (sin rutas), y nunca forma parte de una ruta en
disco. No hay clave foránea a órdenes: viven en order-service.

### Descargar

Responde con el `Content-Type` y el tamaño del archivo, `Content-Disposition: attachment` con el nombre original
(también en UTF-8) y `X-Content-Type-Options: nosniff`. Un adjunto solo se encuentra a través de su propia orden: pedirlo
con otro `orderId` responde **404 `ATTACHMENT_NOT_FOUND`**. La descarga no consulta order-service.

### Resiliencia

Cada llamada a order-service tiene un timeout de 2 s y un reintento ante fallos de red, timeouts o 5xx. Un circuit
breaker deja de llamar durante 30 s si fallan al menos la mitad de las últimas 10 llamadas (mínimo 5). Si
order-service no está disponible, la subida y el listado responden **503 `ORDER_SERVICE_UNAVAILABLE`**, nunca 500.

### Errores

Siguen RFC 9457 (`application/problem+json`) con un `code` estable y un `traceId` igual a la cabecera
`X-Request-Id`:

| Estado | `code`                                                     |
|--------|------------------------------------------------------------|
| 400    | `INVALID_FILE`, `INVALID_PARAMETER`, `BAD_REQUEST`         |
| 401    | `UNAUTHORIZED`                                             |
| 404    | `ORDER_NOT_FOUND`, `ATTACHMENT_NOT_FOUND`                  |
| 409    | `ORDER_NOT_ASSIGNED`                                       |
| 500    | `INTERNAL_ERROR` (el detalle solo da el `traceId`)         |
| 503    | `ORDER_SERVICE_UNAVAILABLE`                                |

`INVALID_PARAMETER`: un id que no es UUID o un `kind` desconocido. `BAD_REQUEST`: falta `kind` o la parte `file`.

## Autenticación

Este servicio **no emite tokens**, solo los valida. Los emite **auth-service** (`POST /api/v1/auth/login`), firmados
con el mismo `JWT_SECRET` y con issuer `auth-service`. Copia el `accessToken` y úsalo como Bearer (o en el botón
**Authorize** de Swagger).

Al consultar una orden, attachment-service reenvía ese mismo token a order-service, que también lo valida.

## Variables de entorno

| Variable                   | Obligatoria   | Descripción                                                                                   |
|----------------------------|---------------|-----------------------------------------------------------------------------------------------|
| `DB_PASSWORD`              | sí            | Contraseña de PostgreSQL                                                                      |
| `JWT_SECRET`               | sí            | El mismo secreto que auth, driver y order-service; mínimo 32 caracteres                       |
| `DB_URL`                   | no            | JDBC; por defecto `jdbc:postgresql://localhost:5436/attach_db`                                |
| `DB_USER`                  | no            | Usuario de PostgreSQL; por defecto `postgres`                                                 |
| `ORDER_SERVICE_URL`        | no            | URL base de order-service; por defecto `http://localhost:8103`                                |
| `STORAGE_PATH`             | no            | Carpeta de los archivos subidos; por defecto `./uploads` (en Docker, `/app/uploads`)          |
| `SERVER_PORT`              | no (8104)     | Puerto HTTP                                                                                   |
| `LOG_FORMAT`               | no (`JSON`)   | `JSON` o `PLAIN`                                                                              |
| `DOCKER_ORDER_SERVICE_URL` | no            | Solo docker compose: order-service visto desde el contenedor (por defecto `http://host.docker.internal:8103`) |
| `DB_HOST_PORT`             | no (5436)     | Solo docker compose: puerto del host para PostgreSQL                                          |

Sin `DB_PASSWORD` o `JWT_SECRET` la aplicación **no arranca**: no hay valores por defecto en el repositorio.

En local, copia `.env.example` a `.env` y rellénalo. El `.env` está en `.gitignore`; lo leen tanto Spring (al
arrancar desde la raíz del proyecto) como docker compose. **Los secretos van solo en `.env`, nunca en `.env.example`.**

### Tamaño máximo

`spring.servlet.multipart.max-file-size` limita cada archivo a **5 MB** y `max-request-size` la petición completa a
6 MB (para que quepan el archivo de 5 MB y las cabeceras del multipart). `server.tomcat.max-swallow-size` es también
6 MB: cuando un archivo supera el límite, Tomcat deja de leerlo y descarta el resto de la petición antes de responder
el 400. Si el resto pasara de ese valor, cortaría la conexión y el cliente no recibiría la respuesta.

## Ejecutar en local

Necesita order-service en `http://localhost:8103` para subir y listar, y auth-service para obtener tokens.

**Con el PostgreSQL de docker compose** (el que se usa por defecto, en el puerto 5436):

```bash
cp .env.example .env              # rellena DB_PASSWORD y JWT_SECRET
docker compose up -d postgres     # solo la base de datos
./mvnw spring-boot:run
```

Los archivos se guardan en `./uploads` (ignorada por git).

**Todo en Docker** (attachment-service y su PostgreSQL; order-service se usa el del host):

```bash
cp .env.example .env              # rellena DB_PASSWORD y JWT_SECRET
./mvnw package                    # la imagen usa el jar de target/
docker compose up --build
```

Dentro del contenedor, `localhost` es el propio contenedor; por eso compose llega a order-service con
`http://host.docker.internal:8103` (`DOCKER_ORDER_SERVICE_URL`). Los archivos subidos van al volumen
`attachments-files` y sobreviven a reinicios y a reconstrucciones de la imagen.

Swagger: <http://localhost:8104/swagger-ui.html>

## Prueba manual

```bash
# 1. Token de auth-service
TOKEN=$(curl -s -X POST localhost:8101/api/v1/auth/login -H 'Content-Type: application/json' \
  -d '{"email":"tu@correo.com","password":"..."}' | jq -r .accessToken)

# 2. Una orden de order-service con conductor asignado
ORDER_ID=<id de una orden con conductor>

# 3. Subir un PDF y una imagen (201)
curl -s -X POST "localhost:8104/api/v1/orders/$ORDER_ID/attachments?kind=DOCUMENT" \
  -H "Authorization: Bearer $TOKEN" -F "file=@guia.pdf;type=application/pdf"
curl -s -X POST "localhost:8104/api/v1/orders/$ORDER_ID/attachments?kind=IMAGE" \
  -H "Authorization: Bearer $TOKEN" -F "file=@foto.jpg;type=image/jpeg"

# 4. Un PDF subido como IMAGE → 400 INVALID_FILE
curl -s -X POST "localhost:8104/api/v1/orders/$ORDER_ID/attachments?kind=IMAGE" \
  -H "Authorization: Bearer $TOKEN" -F "file=@guia.pdf;type=application/pdf"

# 5. Listar y descargar (guarda el archivo con su nombre original)
curl -s localhost:8104/api/v1/orders/$ORDER_ID/attachments -H "Authorization: Bearer $TOKEN"
curl -s -OJ localhost:8104/api/v1/orders/$ORDER_ID/attachments/<attachmentId>/download \
  -H "Authorization: Bearer $TOKEN"
```

## Imagen Docker

```bash
./mvnw package                                 # genera target/attachment-service-*.jar
docker build -t attachment-service .
docker run -p 8104:8104 -v attachments-files:/app/uploads \
  -e DB_URL=jdbc:postgresql://host:5432/attach_db -e DB_USER=... -e DB_PASSWORD=... \
  -e JWT_SECRET=... -e ORDER_SERVICE_URL=http://order-service:8103 \
  attachment-service
```

La imagen corre como usuario sin privilegios, guarda los archivos en `/app/uploads` (declarada como volumen) y tiene
`HEALTHCHECK` sobre `/actuator/health/liveness`.

## Tests

```bash
./mvnw verify
```

Necesita Docker en marcha (Testcontainers levanta un PostgreSQL 16 real). Incluye el flujo completo como test de
integración (`AttachmentFlowIntegrationTest`) con un Tomcat real, para probar también el límite de 5 MB, y
order-service simulado. `verify` exige al menos un 80 % de cobertura de líneas (JaCoCo); el informe queda en
`target/site/jacoco/index.html`.

## Migraciones

En `src/main/resources/db/migration` (Flyway). Nunca se edita una migración ya aplicada: siempre una nueva
`V<n>__...sql`.
