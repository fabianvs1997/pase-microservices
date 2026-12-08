import { apiRaw, type RequestOptions } from '../api/client';
import type { Attachment, AuthResponse, Driver, Order, Page, UserResponse } from '../api/types';
import { fixtures, sameBytes, uniqueSuffix } from './fixtures';
import type { ScenarioContext } from './runner';

/**
 * Escenarios de prueba de punta a punta contra los 4 microservicios, desde el navegador. Cubren lo mismo que
 * test-microservices.ps1 y algunos casos más (concurrencia, firma real de archivos, filtros). Cada escenario
 * crea sus propios datos con un sufijo aleatorio, así que se pueden repetir sin limpiar la base.
 */
export interface Scenario {
  id: string;
  title: string;
  description: string;
  services: string[];
  run: (ctx: ScenarioContext) => Promise<void>;
}

const NIL_UUID = '00000000-0000-0000-0000-000000000000';
const FAKE_TOKEN = 'eyJhbGciOiJIUzI1NiJ9.eyJzdWIiOiJ4In0.firma-falsa';

const get = <T>(path: string, options: RequestOptions = {}) => () => apiRaw<T>(path, options);
const post = <T>(path: string, body?: unknown, options: RequestOptions = {}) => () =>
  apiRaw<T>(path, { ...options, method: 'POST', body });
const patch = <T>(path: string, body: unknown) => () => apiRaw<T>(path, { method: 'PATCH', body });
const upload = (orderId: string, kind: string, file: File, options: RequestOptions = {}) => () => {
  const form = new FormData();
  form.append('file', file, file.name);
  return apiRaw<Attachment>(`/api/v1/orders/${orderId}/attachments`, { ...options, method: 'POST', form, query: { kind } });
};

// ---------------------------------------------------------------- helpers de preparación

async function createDriver(ctx: ScenarioContext, label = 'Crear conductor de prueba'): Promise<Driver> {
  const license = `T-${uniqueSuffix()}`;
  return ctx.step<Driver>(label, 'POST /api/v1/drivers', post('/api/v1/drivers', { name: `Conductor ${license}`, licenseNumber: license }), {
    status: 201,
    check: (d) => (d.active ? null : 'el conductor debería nacer activo'),
  }, true);
}

async function createOrder(ctx: ScenarioContext, label = 'Crear orden de prueba', origin = 'CDMX'): Promise<Order> {
  return ctx.step<Order>(label, 'POST /api/v1/orders', post('/api/v1/orders', { origin, destination: 'Puebla' }), {
    status: 201,
    check: (o) => (o.status === 'CREATED' ? null : `estado inicial ${o.status}, se esperaba CREATED`),
  }, true);
}

async function assign(ctx: ScenarioContext, order: Order, driver: Driver): Promise<Order> {
  return ctx.step<Order>('Asignar el conductor', `POST /orders/{id}/assign`, post(`/api/v1/orders/${order.id}/assign`, { driverId: driver.id }), {
    status: 200,
    check: (o) => (o.driverId === driver.id && o.driverName === driver.name ? null : 'la orden no guardó el conductor'),
  }, true);
}

// ---------------------------------------------------------------- escenarios

export const SCENARIOS: Scenario[] = [
  {
    id: 'health',
    title: 'Salud de los servicios',
    description: 'Los 4 microservicios responden /actuator/health con UP.',
    services: ['auth', 'driver', 'order', 'attachment'],
    async run(ctx) {
      for (const service of ['auth', 'driver', 'order', 'attachment']) {
        await ctx.step<{ status: string }>(`${service}-service está UP`, `GET /health/${service}`, get(`/health/${service}`, { token: null }), {
          status: 200,
          check: (b) => (b?.status === 'UP' ? null : `status ${b?.status}`),
        });
      }
    },
  },
  {
    id: 'auth',
    title: 'Autenticación y JWT',
    description: 'Registro, duplicados, validación, login, /me y rechazo de peticiones sin token o con token falso.',
    services: ['auth', 'driver', 'order'],
    async run(ctx) {
      const email = `qa-${uniqueSuffix().toLowerCase()}@example.com`;
      const password = 'S3cure-Passw0rd';
      const noAuth = { token: null };
      await ctx.step<UserResponse>('Registrar usuario', 'POST /auth/register', post('/api/v1/auth/register', { email, password }, noAuth), {
        status: 201,
        check: (u) => (u.email === email && u.role === 'USER' ? null : 'email o rol inesperados'),
      }, true);
      await ctx.step('Registrar el mismo email en mayúsculas', 'POST /auth/register', post('/api/v1/auth/register', { email: email.toUpperCase(), password }, noAuth), { status: 409 });
      await ctx.step('Registrar con email inválido y contraseña corta', 'POST /auth/register', post('/api/v1/auth/register', { email: 'no-es-email', password: '123' }, noAuth), {
        status: 400,
        check: () => null,
      });
      await ctx.step('Login con contraseña incorrecta', 'POST /auth/login', post('/api/v1/auth/login', { email, password: 'otra-cosa' }, noAuth), { status: 401 });
      const auth = await ctx.step<AuthResponse>('Login correcto', 'POST /auth/login', post('/api/v1/auth/login', { email, password }, noAuth), {
        status: 200,
        check: (a) => (a.tokenType === 'Bearer' && a.accessToken.split('.').length === 3 ? null : 'token mal formado'),
      }, true);
      await ctx.step<UserResponse>('GET /me con el token nuevo', 'GET /auth/me', get('/api/v1/auth/me', { token: auth.accessToken }), {
        status: 200,
        check: (u) => (u.email === email ? null : `devolvió ${u.email}`),
      });
      await ctx.step('El token de auth-service vale en order-service', 'GET /orders', get('/api/v1/orders', { token: auth.accessToken, query: { size: 1 } }), { status: 200 });
      await ctx.step('GET /me sin token', 'GET /auth/me', get('/api/v1/auth/me', noAuth), { status: 401 });
      await ctx.step('driver-service sin token', 'GET /drivers', get('/api/v1/drivers', noAuth), { status: 401 });
      await ctx.step('order-service con token falsificado', 'GET /orders', get('/api/v1/orders', { token: FAKE_TOKEN }), { status: 401 });
    },
  },
  {
    id: 'drivers',
    title: 'Conductores',
    description: 'Alta, licencia única sin distinguir mayúsculas, validación, consulta, listado y actualización parcial.',
    services: ['driver'],
    async run(ctx) {
      const driver = await createDriver(ctx, 'Crear conductor');
      await ctx.step('Crear otro con la misma licencia en minúsculas', 'POST /drivers', post('/api/v1/drivers', { name: 'Duplicado', licenseNumber: driver.licenseNumber.toLowerCase() }), { status: 409 });
      await ctx.step('Crear con datos inválidos', 'POST /drivers', post('/api/v1/drivers', { name: '', licenseNumber: 'x' }), {
        status: 400,
      });
      await ctx.step<Driver>('Consultar por id', 'GET /drivers/{id}', get(`/api/v1/drivers/${driver.id}`), {
        status: 200,
        check: (d) => (d.licenseNumber === driver.licenseNumber ? null : 'licencia distinta'),
      });
      await ctx.step('Consultar un id inexistente', 'GET /drivers/{id}', get(`/api/v1/drivers/${NIL_UUID}`), { status: 404 });
      await ctx.step<Page<Driver>>('Listar activos paginado', 'GET /drivers?size=5', get('/api/v1/drivers', { query: { size: 5 } }), {
        status: 200,
        check: (p) => (p.size === 5 && p.content.every((d) => d.active) ? null : 'la página incluye inactivos o el tamaño no es 5'),
      });
      await ctx.step('PATCH sin campos', 'PATCH /drivers/{id}', patch(`/api/v1/drivers/${driver.id}`, {}), { status: 400 });
      await ctx.step<Driver>('Desactivar', 'PATCH /drivers/{id}', patch(`/api/v1/drivers/${driver.id}`, { active: false }), {
        status: 200,
        check: (d) => (d.active ? 'sigue activo' : null),
      });
      await ctx.step<Page<Driver>>('Ya no aparece entre los activos', 'GET /drivers?size=100', get('/api/v1/drivers', { query: { size: 100 } }), {
        status: 200,
        check: (p) => (p.content.some((d) => d.id === driver.id) ? 'aparece en el listado de activos' : null),
      });
    },
  },
  {
    id: 'orders',
    title: 'Órdenes, filtros y validación',
    description: 'Alta, errores de entrada (cuerpo, UUID, enum, ordenación), 404 y búsqueda combinada.',
    services: ['order'],
    async run(ctx) {
      const tag = `QA-${uniqueSuffix()}`;
      const order = await createOrder(ctx, 'Crear orden', `Almacén ${tag}`);
      await ctx.step('Crear orden sin origen ni destino', 'POST /orders', post('/api/v1/orders', { origin: '', destination: '' }), {
        status: 400,
      });
      await ctx.step('Crear orden con un cuerpo que no es un objeto JSON', 'POST /orders', post('/api/v1/orders', '{roto'), {
        status: 400,
      });
      await ctx.step<Order>('Consultar por id', 'GET /orders/{id}', get(`/api/v1/orders/${order.id}`), {
        status: 200,
        check: (o) => (o.origin === order.origin ? null : 'origen distinto'),
      });
      await ctx.step('UUID mal formado', 'GET /orders/no-es-uuid', get('/api/v1/orders/no-es-uuid'), { status: 400, code: 'INVALID_PARAMETER' });
      await ctx.step('Orden inexistente', 'GET /orders/{id}', get(`/api/v1/orders/${NIL_UUID}`), { status: 404, code: 'ORDER_NOT_FOUND' });
      await ctx.step<Page<Order>>(
        'Filtrar por estado + origen (contiene, sin mayúsculas) + fecha',
        `GET /orders?status=CREATED&origin=${tag.toLowerCase()}&from=…`,
        get('/api/v1/orders', {
          query: { status: 'CREATED', origin: tag.toLowerCase(), from: new Date(Date.now() - 3_600_000).toISOString() },
        }),
        { status: 200, check: (p) => (p.totalElements === 1 && p.content[0].id === order.id ? null : `encontró ${p.totalElements}, se esperaba 1`) },
      );
      await ctx.step<Page<Order>>('Filtro que no debe encontrarla', `GET /orders?status=DELIVERED&origin=${tag}`, get('/api/v1/orders', { query: { status: 'DELIVERED', origin: tag } }), {
        status: 200,
        check: (p) => (p.totalElements === 0 ? null : `encontró ${p.totalElements}`),
      });
      await ctx.step('Estado inexistente en el filtro', 'GET /orders?status=LOST', get('/api/v1/orders', { query: { status: 'LOST' } }), { status: 400 });
      await ctx.step('Ordenar por una propiedad que no existe', 'GET /orders?sort=foo', get('/api/v1/orders', { query: { sort: 'foo' } }), {
        status: 400,
        code: 'INVALID_SORT',
      });
    },
  },
  {
    id: 'assign',
    title: 'Asignación de conductor (order → driver)',
    description: 'order-service consulta a driver-service: conductor inexistente, inactivo, correcto y orden no asignable.',
    services: ['order', 'driver'],
    async run(ctx) {
      const order = await createOrder(ctx);
      const driver = await createDriver(ctx);
      const inactive = await createDriver(ctx, 'Crear un segundo conductor');
      await ctx.step('Desactivar el segundo conductor', 'PATCH /drivers/{id}', patch(`/api/v1/drivers/${inactive.id}`, { active: false }), { status: 200 }, true);
      await ctx.step('Asignar un conductor inexistente', 'POST /orders/{id}/assign', post(`/api/v1/orders/${order.id}/assign`, { driverId: NIL_UUID }), {
        status: 404,
        code: 'DRIVER_NOT_FOUND',
      });
      await ctx.step('Asignar un conductor inactivo', 'POST /orders/{id}/assign', post(`/api/v1/orders/${order.id}/assign`, { driverId: inactive.id }), {
        status: 409,
        code: 'DRIVER_NOT_AVAILABLE',
      });
      await ctx.step('Asignar sin driverId', 'POST /orders/{id}/assign', post(`/api/v1/orders/${order.id}/assign`, {}), { status: 400 });
      await assign(ctx, order, driver);
      await ctx.step('Asignar a una orden inexistente', 'POST /orders/{id}/assign', post(`/api/v1/orders/${NIL_UUID}/assign`, { driverId: driver.id }), {
        status: 404,
        code: 'ORDER_NOT_FOUND',
      });
      await ctx.step('Poner la orden en tránsito', 'PATCH /orders/{id}/status', patch(`/api/v1/orders/${order.id}/status`, { status: 'IN_TRANSIT' }), { status: 200 }, true);
      await ctx.step('Asignar a una orden que ya salió', 'POST /orders/{id}/assign', post(`/api/v1/orders/${order.id}/assign`, { driverId: driver.id }), {
        status: 409,
        code: 'ORDER_NOT_ASSIGNABLE',
      });
    },
  },
  {
    id: 'states',
    title: 'Máquina de estados',
    description: 'CREATED → IN_TRANSIT → DELIVERED; los saltos y los estados terminales se rechazan con 409.',
    services: ['order'],
    async run(ctx) {
      const order = await createOrder(ctx);
      const status = (to: string) => patch<Order>(`/api/v1/orders/${order.id}/status`, { status: to });
      await ctx.step('CREATED → DELIVERED (salto)', 'PATCH status DELIVERED', status('DELIVERED'), { status: 409, code: 'INVALID_STATUS_TRANSITION' });
      await ctx.step('CREATED → CREATED (mismo estado)', 'PATCH status CREATED', status('CREATED'), { status: 409, code: 'INVALID_STATUS_TRANSITION' });
      await ctx.step<Order>('CREATED → IN_TRANSIT', 'PATCH status IN_TRANSIT', status('IN_TRANSIT'), {
        status: 200,
        check: (o) => (o.status === 'IN_TRANSIT' ? null : o.status),
      }, true);
      await ctx.step('IN_TRANSIT → CREATED (retroceso)', 'PATCH status CREATED', status('CREATED'), { status: 409, code: 'INVALID_STATUS_TRANSITION' });
      await ctx.step<Order>('IN_TRANSIT → DELIVERED', 'PATCH status DELIVERED', status('DELIVERED'), {
        status: 200,
        check: (o) => (o.status === 'DELIVERED' ? null : o.status),
      }, true);
      await ctx.step('DELIVERED → CANCELLED (terminal)', 'PATCH status CANCELLED', status('CANCELLED'), { status: 409, code: 'INVALID_STATUS_TRANSITION' });
      await ctx.step('Estado con valor no válido', 'PATCH status LOST', status('LOST'), { status: 400 });

      const other = await createOrder(ctx, 'Crear otra orden');
      await ctx.step('CREATED → CANCELLED', 'PATCH status CANCELLED', patch(`/api/v1/orders/${other.id}/status`, { status: 'CANCELLED' }), { status: 200 });
      await ctx.step('CANCELLED → IN_TRANSIT (terminal)', 'PATCH status IN_TRANSIT', patch(`/api/v1/orders/${other.id}/status`, { status: 'IN_TRANSIT' }), {
        status: 409,
        code: 'INVALID_STATUS_TRANSITION',
      });
    },
  },
  {
    id: 'attachments',
    title: 'Adjuntos (attachment → order)',
    description: 'Orden sin conductor, PDF y PNG válidos, archivos disfrazados, listado, descarga íntegra y aislamiento entre órdenes.',
    services: ['attachment', 'order', 'driver'],
    async run(ctx) {
      const order = await createOrder(ctx);
      await ctx.step('Subir a una orden sin conductor', 'POST attachments?kind=DOCUMENT', upload(order.id, 'DOCUMENT', fixtures.pdf()), {
        status: 409,
        code: 'ORDER_NOT_ASSIGNED',
      });
      const driver = await createDriver(ctx);
      await assign(ctx, order, driver);
      const pdf = await ctx.step<Attachment>('Subir un PDF', 'POST attachments?kind=DOCUMENT', upload(order.id, 'DOCUMENT', fixtures.pdf()), {
        status: 201,
        check: (a) => (a.contentType === 'application/pdf' && a.kind === 'DOCUMENT' ? null : `${a.kind} ${a.contentType}`),
      }, true);
      await ctx.step<Attachment>('Subir una imagen PNG', 'POST attachments?kind=IMAGE', upload(order.id, 'IMAGE', fixtures.png()), {
        status: 201,
        check: (a) => (a.contentType === 'image/png' ? null : a.contentType),
      });
      await ctx.step('Texto disfrazado de PDF (extensión y tipo correctos)', 'POST attachments?kind=DOCUMENT', upload(order.id, 'DOCUMENT', fixtures.fakePdf()), {
        status: 400,
        code: 'INVALID_FILE',
      });
      await ctx.step('PNG subido como DOCUMENT', 'POST attachments?kind=DOCUMENT', upload(order.id, 'DOCUMENT', fixtures.png()), { status: 400, code: 'INVALID_FILE' });
      await ctx.step('Archivo .txt', 'POST attachments?kind=IMAGE', upload(order.id, 'IMAGE', fixtures.txt()), { status: 400, code: 'INVALID_FILE' });
      await ctx.step('Tipo de adjunto inexistente', 'POST attachments?kind=VIDEO', upload(order.id, 'VIDEO', fixtures.pdf()), { status: 400 });
      await ctx.step('Subir a una orden inexistente', 'POST attachments', upload(NIL_UUID, 'DOCUMENT', fixtures.pdf()), { status: 404, code: 'ORDER_NOT_FOUND' });
      await ctx.step('Subir sin token', 'POST attachments', upload(order.id, 'DOCUMENT', fixtures.pdf(), { token: null }), { status: 401 });
      await ctx.step<Attachment[]>('Listar los adjuntos de la orden', 'GET attachments', get(`/api/v1/orders/${order.id}/attachments`), {
        status: 200,
        check: (list) => (list.length === 2 ? null : `hay ${list.length}, se esperaban 2`),
      });
      const bytes = await ctx.step<ArrayBuffer>('Descargar el PDF', 'GET attachments/{id}/download', get(`/api/v1/orders/${order.id}/attachments/${pdf.id}/download`), {
        status: 200,
      });
      ctx.assert('El PDF descargado es idéntico al subido', bytes instanceof ArrayBuffer && sameBytes(bytes, fixtures.pdfBytes()), 'los bytes no coinciden');
      const other = await createOrder(ctx, 'Crear otra orden');
      await ctx.step('Descargar el PDF a través de otra orden', 'GET otherOrder/attachments/{id}/download', get(`/api/v1/orders/${other.id}/attachments/${pdf.id}/download`), {
        status: 404,
        code: 'ATTACHMENT_NOT_FOUND',
      });
    },
  },
  {
    id: 'concurrency',
    title: 'Concurrencia (bloqueo optimista)',
    description:
      'Cinco peticiones simultáneas intentan el mismo cambio de estado sobre una orden: solo una puede ganar y las demás reciben 409.',
    services: ['order'],
    async run(ctx) {
      const order = await createOrder(ctx);
      // Todas piden CREATED → IN_TRANSIT. Si el backend las serializa, las perdedoras ven IN_TRANSIT → IN_TRANSIT
      // (INVALID_STATUS_TRANSITION); si se cruzan de verdad, @Version las rechaza (CONCURRENT_MODIFICATION).
      // Sin bloqueo optimista, varias responderían 200.
      const responses = await Promise.all(
        Array.from({ length: 5 }, () =>
          apiRaw<Order>(`/api/v1/orders/${order.id}/status`, { method: 'PATCH', body: { status: 'IN_TRANSIT' } }),
        ),
      );
      const statuses = responses.map((r) => r.status);
      const winners = statuses.filter((s) => s === 200).length;
      ctx.assert(`5 PATCH simultáneos → ${statuses.join(', ')}`, winners === 1, `${winners} respuestas 200, se esperaba exactamente 1`);
      const codes = responses
        .filter((r) => r.status !== 200)
        .map((r) => (r.body as { code?: string } | null)?.code ?? `HTTP ${r.status}`);
      const allowed = ['CONCURRENT_MODIFICATION', 'INVALID_STATUS_TRANSITION'];
      ctx.assert(
        `Las perdedoras reciben 409: ${[...new Set(codes)].join(', ')}`,
        codes.length === 4 && codes.every((c) => allowed.includes(c)),
        'se esperaba 409 CONCURRENT_MODIFICATION o INVALID_STATUS_TRANSITION',
      );
      await ctx.step<Order>('La orden quedó en IN_TRANSIT', 'GET /orders/{id}', get(`/api/v1/orders/${order.id}`), {
        status: 200,
        check: (o) => (o.status === 'IN_TRANSIT' ? null : `quedó en ${o.status}`),
      });
    },
  },
];
