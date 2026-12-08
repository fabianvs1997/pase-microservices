# frontend: interfaz web de PASE

Interfaz web para usar y probar los 4 microservicios sin `curl` ni Swagger. Está hecha con React 19, TypeScript y
Vite, y no usa librerías de componentes.

| Pantalla | Qué permite |
|---|---|
| **Login / registro** | Crear un usuario y obtener el JWT de auth-service. La sesión se cierra sola cuando caduca el token. |
| **Panel** | Estado (`/actuator/health`) de los 4 servicios cada 10 s, recuento de órdenes por estado, conductores activos y últimas órdenes. |
| **Órdenes** | Crear y buscar con todos los filtros de la API (estado, origen, destino, rango de fechas) y paginación. Los filtros quedan en la URL. |
| **Detalle de orden** | Asignar un conductor, cambiar el estado, subir PDF e imágenes, ver miniaturas, abrir y descargar adjuntos. |
| **Conductores** | Alta, renombrar, desactivar y reactivar, y búsqueda por id (incluidos los inactivos). |
| **Pruebas** | 8 escenarios de punta a punta (76 pasos) que se ejecutan con un clic y generan un informe en Markdown. |

## Cómo se conecta al backend

El navegador solo habla con el frontend: nginx (en Docker) o Vite (en desarrollo) reenvía cada ruta a su
microservicio. Así no hace falta configurar CORS en el backend y la URL de cada servicio no llega al navegador.

```
/api/v1/auth/**                   → auth-service:8101
/api/v1/drivers/**                → driver-service:8102
/api/v1/orders/{id}/attachments** → attachment-service:8104   (va antes que la siguiente)
/api/v1/orders/**                 → order-service:8103
/health/{auth|driver|order|attachment} → /actuator/health de cada servicio
```

nginx añade un `X-Request-Id` a cada petición, y los servicios lo adoptan como `traceId`: el id que ves en un error
de la interfaz es el mismo que aparece en los logs del servicio. Si un servicio está caído, nginx responde con
`problem+json` (`GATEWAY_UNAVAILABLE`) y la interfaz indica qué contenedor revisar.

## Ejecutar

**Con Docker** (recomendado; desde la raíz del repositorio):

```powershell
docker compose up -d --build frontend   # si el backend ya está arriba, solo construye y arranca la interfaz
```

Abre <http://localhost:8080>. Para usar otro puerto, define `FRONTEND_PORT` en `.env`.

**En desarrollo** (recarga en caliente, necesita Node 22):

```powershell
cd frontend
npm install
npm run dev        # http://localhost:5173, con proxy a localhost:8101-8104
```

Si los servicios están en otros puertos, copia `.env.example` a `.env` y cambia las URLs.

## Pruebas

### Desde la interfaz (pantalla «Pruebas»)

Cada escenario hace peticiones reales y compara el estado HTTP y el `code` de negocio con lo esperado. Cada
ejecución crea sus propios datos con un sufijo aleatorio, así que se puede repetir sin limpiar la base.

| Escenario | Qué comprueba |
|---|---|
| Salud de los servicios | Los 4 responden `UP`. |
| Autenticación y JWT | Registro, email duplicado (sin distinguir mayúsculas), validación, login correcto e incorrecto, `/me`, que el token de auth-service valga en order-service y que se rechacen las peticiones sin token o con token falsificado. |
| Conductores | Alta, licencia duplicada, validación, consulta, 404, paginación, PATCH vacío, desactivar y que desaparezca del listado. |
| Órdenes, filtros y validación | Alta, cuerpo inválido, UUID mal formado (`INVALID_PARAMETER`), 404 (`ORDER_NOT_FOUND`), filtros combinados, enum inválido y ordenación inválida (`INVALID_SORT`). |
| Asignación (order → driver) | Conductor inexistente (`DRIVER_NOT_FOUND`), inactivo (`DRIVER_NOT_AVAILABLE`), asignación correcta y orden no asignable (`ORDER_NOT_ASSIGNABLE`). |
| Máquina de estados | Todas las transiciones válidas e inválidas, incluidos los estados terminales (`INVALID_STATUS_TRANSITION`). |
| Adjuntos (attachment → order) | Orden sin conductor (`ORDER_NOT_ASSIGNED`), PDF y PNG válidos, texto disfrazado de PDF y PNG como documento (`INVALID_FILE`), `.txt`, sin token, listado, que la descarga sea idéntica byte a byte y que no se pueda descargar a través de otra orden (`ATTACHMENT_NOT_FOUND`). |
| Concurrencia | 5 cambios de estado simultáneos sobre la misma orden: exactamente uno gana y los demás reciben 409 (`CONCURRENT_MODIFICATION` o `INVALID_STATUS_TRANSITION`). |

Con **Copiar informe** o **Descargar .md** obtienes una tabla con el resultado de cada paso.

### Pruebas manuales guiadas

- En el detalle de una orden, **Modo prueba** muestra también las transiciones prohibidas (botones rayados) y
  quita el filtro de tipo del selector de archivos, para ver en vivo cómo responde el backend a las peticiones
  inválidas.
- Para probar la resiliencia, para driver-service (`docker compose stop driver-service`): el panel lo marca en rojo y
  asignar un conductor devuelve `503 DRIVER_SERVICE_UNAVAILABLE` en lugar de un 500. Luego `docker compose start
  driver-service`.

### Pruebas unitarias

```powershell
npm test           # Vitest: máquina de estados, cliente HTTP y evaluador de escenarios
npm run typecheck
```

## Estructura

```
src/
├── api/          cliente HTTP (problem+json → ApiError), endpoints y tipos de los DTO
├── auth/         sesión y JWT
├── components/   layout y piezas de interfaz
├── lib/          máquina de estados (copia de OrderStatus.java) y formato
├── pages/        una por pantalla
└── scenarios/    escenarios de prueba, evaluador y archivos de prueba
```

## Límites conocidos

- El JWT se guarda en `sessionStorage`. Es suficiente para una herramienta interna; en producción convendría una
  cookie `HttpOnly` emitida por un gateway.
- driver-service no tiene un endpoint para listar conductores inactivos. La interfaz muestra los que desactivaste o
  buscaste por id en la sesión.
- Como el backend no comprueba roles, cualquier usuario autenticado puede hacer cualquier operación desde la interfaz.
