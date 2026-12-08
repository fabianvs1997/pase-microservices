# API de gestión de órdenes de transporte: microservicios

Solución al examen técnico de Desarrollador Backend (Java / Spring Boot), proyecto PASE.

La API gestiona **órdenes de transporte**, **conductores**, la **asignación** de un conductor a una orden y los
**archivos adjuntos** (PDF e imágenes) de esa asignación. Está dividida en 4 microservicios, cada uno con su
propia base de datos PostgreSQL, y se levanta completa con Docker Compose.

**Stack:** Java 21 · Spring Boot 4.2 · Spring Security + JWT (HS256) · Spring Data JPA · PostgreSQL 16 · Flyway ·
MapStruct · springdoc-openapi (Swagger) · Resilience4j · JUnit 5 + Mockito + Testcontainers · Docker.

---

## Arquitectura

```
                         Cliente (Authorization: Bearer <JWT>)
          ┌──────────────────┬───────────┴────────┬─────────────────────┐
          ▼                  ▼                    ▼                     ▼
   ┌─────────────┐   ┌───────────────┐    ┌───────────────┐    ┌────────────────────┐
   │ auth-service│   │ driver-service│◄───│ order-service │◄───│ attachment-service │
   │    :8101    │   │     :8102     │HTTP│     :8103     │HTTP│       :8104        │
   └──────┬──────┘   └───────┬───────┘    └───────┬───────┘    └─────────┬──────────┘
          ▼                  ▼                    ▼                      ▼
      auth_db            drivers_db           orders_db              attach_db
```

| Servicio | Puerto | Responsabilidad | Base de datos (puerto en el host) |
|---|---|---|---|
| [auth-service](auth-service) | 8101 | Registro, login y emisión de JWT | `auth_db` (5432) |
| [driver-service](driver-service) | 8102 | Alta, consulta y listado de conductores activos | `drivers_db` (5434) |
| [order-service](order-service) | 8103 | Órdenes, máquina de estados, filtros y asignación de conductor | `orders_db` (5435) |
| [attachment-service](attachment-service) | 8104 | Subida, listado y descarga de PDF e imágenes de una asignación | `attach_db` (5436) |

Cada carpeta tiene su propio README con el detalle del servicio.

### Decisiones de diseño

- **Una base de datos por servicio** (*database per service*). Ningún servicio lee las tablas de otro: si necesita
  datos ajenos, los pide por HTTP. Así cada servicio puede cambiar su esquema, desplegarse y escalar por separado.
- **JWT compartido.** auth-service firma el token con un secreto HS256. Los otros tres lo validan con el mismo
  secreto, sin llamar a auth-service en cada petición. Cuando un servicio llama a otro, reenvía el mismo
  `Authorization`.
- **Comunicación síncrona y resiliente.** order-service consulta a driver-service y attachment-service consulta a
  order-service. Cada llamada tiene un timeout de 2 s, un reintento ante fallos transitorios y un *circuit
  breaker*. Si el otro servicio no responde, la API devuelve **503** y nunca un 500.
- **Sin claves foráneas entre servicios.** La orden guarda `driverId` y una copia de `driverName` en el momento
  de la asignación, para poder consultarse sin llamar a driver-service.
- **Concurrencia.** `Order` y `Driver` usan bloqueo optimista (`@Version`). Si dos peticiones modifican la misma
  fila a la vez, la segunda recibe **409 `CONCURRENT_MODIFICATION`** en lugar de sobrescribir a la primera.
- **Errores homogéneos.** Cada servicio tiene un `@RestControllerAdvice` que responde en formato
  `application/problem+json` (RFC 9457), con un `code` de negocio y el `traceId` de la petición.
- **Logging estructurado.** Logs en JSON (configurados en `logback-spring.xml`) con el `traceId` de la petición;
  con `LOG_FORMAT=PLAIN` (por defecto en el perfil `dev`) se escriben en texto legible.

---

## Cómo ejecutarlo

### Requisitos

- Docker Desktop (o Docker Engine con el plugin Compose). No hace falta tener Java ni Maven instalados: cada
  imagen compila su servicio.
- JDK 21, solo si quieres correr las pruebas o un servicio fuera de Docker.

### 1. Configurar las variables

```powershell
Copy-Item .env.example .env
```

Edita `.env` y rellena:

- `DB_PASSWORD`: contraseña de las 4 bases PostgreSQL.
- `JWT_SECRET`: secreto compartido para firmar los tokens; **mínimo 32 caracteres**.

### 2. Levantar todo

```powershell
docker compose up -d --build
```

Cada Dockerfile es *multi-stage*: una etapa con Maven compila el jar y otra, solo con el JRE, lo ejecuta.
Las dependencias de Maven se guardan en una caché de BuildKit compartida por los 4 servicios, así que solo la
primera construcción las descarga: tarda unos 10 minutos, y las siguientes, unos segundos por servicio.
`docker compose build --no-cache` vacía también esa caché y vuelve a descargarlo todo.

Compose arranca primero las 4 bases y espera a que estén sanas; después arranca los servicios en orden de
dependencia: auth y driver primero, luego order y por último attachment. Comprueba el estado con
`docker compose ps`.

### Prueba de humo automática (opcional)

[test-microservices.ps1](test-microservices.ps1) recorre el flujo completo y los casos de error contra los
contenedores y al final imprime un resumen:

```powershell
.\test-microservices.ps1            # con los contenedores ya levantados
.\test-microservices.ps1 -Up        # compila, levanta todo y prueba
.\test-microservices.ps1 -Up -Down  # igual, y al final baja los contenedores
```

### Detener

```powershell
docker compose down       # conserva los datos
docker compose down -v    # borra también los volúmenes (bases y archivos subidos)
```

---

## Logs centralizados (Kibana)

`elk/` levanta Elasticsearch, Kibana y Vector. Vector lee, por la API de Docker, la salida de todos los
contenedores del entorno (servicios, bases y, si existe, la interfaz web) y la guarda en Elasticsearch: no hay que
cambiar nada en los servicios ni reiniciarlos. Recoge lo que se escribe desde que Vector arranca, no el historial
anterior.

```powershell
docker compose -f elk/docker-compose.yml up -d    # la primera vez descarga ~1,5 GB y tarda 1-2 min en arrancar
```

Abre http://localhost:5601 → *Discover* → data view **Microservicios**. Campos útiles para filtrar:

| Campo           | Ejemplo                                    |
|-----------------|--------------------------------------------|
| `service.name`  | `order-service`, `orders-db`, `frontend`   |
| `app.level`     | `ERROR`, `WARN`, `INFO`                    |
| `app.traceId`   | el `X-Request-Id` de una petición: sigue su recorrido por todos los servicios |
| `app.logger_name` | `http.access` (una línea por petición HTTP) |

Por ejemplo, `app.level : "ERROR"` o `app.traceId : "<id>"` en la barra de búsqueda.

Los servicios escriben JSON (`LOG_FORMAT=JSON`, el valor por defecto del `docker-compose.yml`); con
`LOG_FORMAT=PLAIN` los eventos llegan igual, pero solo como texto en `message`. Si el repositorio está en una
carpeta con otro nombre, indica el proyecto de compose con `WATCH_PROJECT=<carpeta>`.

```powershell
docker compose -f elk/docker-compose.yml down       # conserva los eventos
docker compose -f elk/docker-compose.yml down -v    # los borra
```

---

## Pruebas de carga (k6)

`k6/test.js` simula usuarios despachando órdenes de punta a punta: consultan conductores y órdenes, crean una
orden, le asignan un conductor y la llevan a `IN_TRANSIT` y `DELIVERED` (1 de cada 10 se cancela). Así la carga
pasa también por la llamada de order-service a driver-service. Con el entorno levantado:

```powershell
docker compose -f k6/docker-compose.yml run --rm --service-ports k6                    # perfil load
docker compose -f k6/docker-compose.yml run --rm --service-ports -e PROFILE=stress k6
```

| Perfil   | Usuarios virtuales                   | Duración | Umbrales                          |
|----------|--------------------------------------|----------|-----------------------------------|
| `smoke`  | 2                                    | 30 s     | p95 < 500 ms, errores < 1 %       |
| `load`   | 20 sostenidos                        | 3 min    | p95 < 500 ms, errores < 1 %       |
| `stress` | 50 → 100 → 150 → 200, por escalones | 5 min    | p95 < 2 s, errores < 5 %          |
| `spike`  | de 5 a 200 en 10 s                   | ~2 min   | p95 < 2 s, errores < 5 %          |

Si no se cumple un umbral, k6 termina con código distinto de 0. Mientras corre, el panel en vivo está en
http://localhost:5665; al terminar, el informe queda en `k6/results/report.html` (no se versiona).

Cada iteración envía su propio `X-Request-Id` (`k6-<uuid>`): si se levantan los logs centralizados, en Kibana
`app.traceId.keyword : k6-*` muestra lo que hizo cada usuario virtual, y `app.level : "ERROR"` los fallos bajo carga.

Todo corre en la misma máquina (servicios, bases y k6), así que los números sirven para comparar antes y después
de un cambio y para encontrar cuellos de botella, no como capacidad de producción.

---

## Documentación de la API (Swagger)

| Servicio | Swagger UI |
|---|---|
| auth-service | <http://localhost:8101/swagger-ui.html> |
| driver-service | <http://localhost:8102/swagger-ui.html> |
| order-service | <http://localhost:8103/swagger-ui.html> |
| attachment-service | <http://localhost:8104/swagger-ui.html> |

Para probar desde Swagger, obtén un token en auth-service y pégalo en el botón **Authorize** de cada servicio.

---

## Interfaz web

[frontend](frontend) es una interfaz en React + TypeScript servida por nginx en <http://localhost:8080>. Se levanta con el
resto (`docker compose up -d --build`) o, si el backend ya está arriba, sola con `docker compose up -d --build frontend`.

- **Panel** con el estado de los 4 servicios, órdenes por estado y últimas órdenes.
- **Órdenes**: alta, filtros, asignación de conductor, cambio de estado y adjuntos con vista previa.
- **Conductores**: alta, renombrar, desactivar y reactivar.
- **Pruebas**: 8 escenarios de punta a punta (76 pasos) que se ejecutan con un clic y generan un informe en Markdown.

nginx hace de proxy hacia los servicios, así que el backend no necesita CORS. Detalles en
[frontend/README.md](frontend/README.md).

---

## Flujo de uso

```
Login (JWT) ─► Crear conductor ─► Crear orden (CREATED) ─► Asignar conductor ─► Adjuntar PDF / imagen ─► Cambiar estado
```

Ejemplos con `curl` (PowerShell: usa `curl.exe`).

**1. Registrarse y obtener el token**

```bash
curl -X POST http://localhost:8101/api/v1/auth/register -H "Content-Type: application/json" \
  -d '{"email":"dispatcher@example.com","password":"S3cure-Passw0rd"}'

curl -X POST http://localhost:8101/api/v1/auth/login -H "Content-Type: application/json" \
  -d '{"email":"dispatcher@example.com","password":"S3cure-Passw0rd"}'
# → { "accessToken": "eyJ...", "tokenType": "Bearer", "expiresIn": ... }
```

En los siguientes ejemplos, `$TOKEN` es el `accessToken` recibido.

**2. Crear un conductor y listar los activos**

```bash
curl -X POST http://localhost:8102/api/v1/drivers -H "Authorization: Bearer $TOKEN" \
  -H "Content-Type: application/json" -d '{"name":"Carlos Gómez","licenseNumber":"LIC-123456"}'

curl http://localhost:8102/api/v1/drivers -H "Authorization: Bearer $TOKEN"
```

**3. Crear una orden, consultarla y listar con filtros**

```bash
curl -X POST http://localhost:8103/api/v1/orders -H "Authorization: Bearer $TOKEN" \
  -H "Content-Type: application/json" -d '{"origin":"CDMX","destination":"Puebla"}'

curl http://localhost:8103/api/v1/orders/{orderId} -H "Authorization: Bearer $TOKEN"

curl "http://localhost:8103/api/v1/orders?status=CREATED&origin=cdmx&from=2026-12-01T00:00:00Z" \
  -H "Authorization: Bearer $TOKEN"
```

Filtros: `status` (exacto), `origin` y `destination` (contiene, sin distinguir mayúsculas), `from` y `to` (rango
de `createdAt` en ISO-8601). Resultado paginado con `page` y `size`.

**4. Asignar el conductor**

```bash
curl -X POST http://localhost:8103/api/v1/orders/{orderId}/assign -H "Authorization: Bearer $TOKEN" \
  -H "Content-Type: application/json" -d '{"driverId":"{driverId}"}'
```

Solo se asigna si la orden está en `CREATED` y el conductor está activo.

**5. Adjuntar un PDF y una imagen**

```bash
curl -X POST "http://localhost:8104/api/v1/orders/{orderId}/attachments?kind=DOCUMENT" \
  -H "Authorization: Bearer $TOKEN" -F "file=@guia.pdf"

curl -X POST "http://localhost:8104/api/v1/orders/{orderId}/attachments?kind=IMAGE" \
  -H "Authorization: Bearer $TOKEN" -F "file=@evidencia.jpg"
```

`kind=DOCUMENT` admite PDF y `kind=IMAGE` admite PNG o JPEG, hasta 5 MB. Se comprueba el contenido real del
archivo (*magic bytes*), no solo su extensión. La orden debe tener un conductor asignado.

**6. Cambiar el estado**

```bash
curl -X PATCH http://localhost:8103/api/v1/orders/{orderId}/status -H "Authorization: Bearer $TOKEN" \
  -H "Content-Type: application/json" -d '{"status":"IN_TRANSIT"}'
```

### Máquina de estados de la orden

```
CREATED ──► IN_TRANSIT ──► DELIVERED
   │             │
   └──► CANCELLED ◄┘
```

`DELIVERED` y `CANCELLED` son terminales. Cualquier otra transición responde **409 `INVALID_STATUS_TRANSITION`**.

### Reglas de negocio y errores

| Operación | Regla | Error si no se cumple |
|---|---|---|
| Cualquier endpoint de negocio | Token válido | 401 |
| Crear orden o conductor | Campos válidos (`@Valid`) | 400 con el detalle por campo |
| Asignar conductor | La orden existe y está en `CREATED` | 404 `ORDER_NOT_FOUND` / 409 `ORDER_NOT_ASSIGNABLE` |
| Asignar conductor | El conductor existe y está activo | 404 `DRIVER_NOT_FOUND` / 409 `DRIVER_NOT_AVAILABLE` |
| Asignar conductor | driver-service responde | 503 `DRIVER_SERVICE_UNAVAILABLE` |
| Adjuntar archivo | La orden tiene conductor | 409 `ORDER_NOT_ASSIGNED` |
| Adjuntar archivo | Tipo y contenido válidos, máximo 5 MB | 400 `INVALID_FILE` |
| Cambiar estado | Transición permitida | 409 `INVALID_STATUS_TRANSITION` |

---

## Pruebas

Cada servicio tiene pruebas unitarias (JUnit 5 + Mockito) de servicios, mappers, controladores (`@WebMvcTest`),
seguridad y clientes HTTP, además de pruebas de integración con PostgreSQL real mediante Testcontainers.

```powershell
cd order-service; .\mvnw.cmd test
```

Las pruebas de integración necesitan Docker en ejecución.

### Colección de Postman

`postman/` contiene una colección con todos los endpoints y sus casos de error (110 peticiones con tests):
salud y OpenAPI, registro/login/JWT, conductores, órdenes con su máquina de estados, y adjuntos
(tipos permitidos, firma real del archivo, límite de 5 MB, nombres con `../`, descarga desde otra orden...).

1. Importa `postman/pase-microservices.postman_collection.json` y `postman/local.postman_environment.json`.
2. En *Settings → General → Working directory* elige la carpeta `postman/` (las subidas de PNG y JPEG usan
   `postman/files/`).
3. Selecciona el entorno *PASE local* y ejecuta la colección completa con el *Runner*, en orden: cada carpeta usa
   el token y los ids que guarda la anterior. Cada ejecución crea sus propios datos, así que se puede repetir.

Desde la terminal, con Newman:

```powershell
npx newman run postman/pase-microservices.postman_collection.json -e postman/local.postman_environment.json --working-dir postman
```

La carpeta *05 · Resiliencia* (respuestas 503 con un servicio caído) se omite salvo que pongas
`runResilience=true` en el entorno y pares antes el servicio que indica cada petición.

### Análisis con SonarQube

Cada servicio se analiza como un proyecto propio (`pase-auth-service`, `pase-driver-service`, ...), con la
cobertura del informe de JaCoCo.

1. Levanta SonarQube (la primera vez tarda ~1 min): `docker compose -f sonarqube/docker-compose.yml up -d`
2. Entra en http://localhost:9000 (`admin` / `admin`, te pedirá cambiarla) y crea un token en
   *My Account → Security → Generate Token* (tipo *Global Analysis Token*).
3. Lanza el análisis de los 4 servicios:

```powershell
$env:SONAR_TOKEN = "sqa_..."; .\sonar-scan.ps1
```

Para un solo servicio: `cd order-service; .\mvnw.cmd verify sonar:sonar` (con `SONAR_TOKEN` definido).
Contra otro servidor (p. ej. SonarCloud o uno corporativo) usa `-HostUrl` o `-Dsonar.host.url=...`.

---

## Estructura del repositorio

```
.
├── auth-service/          # registro, login y JWT
├── driver-service/        # conductores
├── order-service/         # órdenes, estados y asignación
├── attachment-service/    # PDF e imágenes de la asignación
├── frontend/              # interfaz web (React + nginx) y pruebas de punta a punta
├── docker-compose.yml     # entorno completo: 4 bases + 4 servicios + interfaz
├── .env.example           # plantilla de variables (copiar a .env)
├── test-microservices.ps1 # prueba de humo end-to-end
├── sonar-scan.ps1         # análisis SonarQube de los 4 servicios
├── postman/               # colección y entorno de Postman
├── sonarqube/             # servidor SonarQube local (docker compose)
├── elk/                   # logs centralizados: Elasticsearch + Kibana + Vector
└── k6/                    # pruebas de carga (k6)
```

Cada servicio sigue la misma estructura por capas: `controller` → `service` → `repository`, más `dto`, `entity`,
`mapper`, `exception`, `security` y `config`.

