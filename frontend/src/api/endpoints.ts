import { api, apiBlob } from './client';
import type {
  Attachment,
  AttachmentKind,
  AuthResponse,
  Driver,
  Order,
  OrderFilter,
  OrderStatus,
  Page,
  UserResponse,
} from './types';

// ---------------------------------------------------------------- auth-service (8101)
export const authApi = {
  register: (email: string, password: string) =>
    api<UserResponse>('/api/v1/auth/register', { method: 'POST', body: { email, password }, token: null }),
  login: (email: string, password: string) =>
    api<AuthResponse>('/api/v1/auth/login', { method: 'POST', body: { email, password }, token: null }),
  me: () => api<UserResponse>('/api/v1/auth/me'),
};

// ---------------------------------------------------------------- driver-service (8102)
export const driverApi = {
  listActive: (page = 0, size = 20) => api<Page<Driver>>('/api/v1/drivers', { query: { page, size } }),
  get: (id: string) => api<Driver>(`/api/v1/drivers/${id}`),
  create: (name: string, licenseNumber: string, active = true) =>
    api<Driver>('/api/v1/drivers', { method: 'POST', body: { name, licenseNumber, active } }),
  update: (id: string, changes: { name?: string; active?: boolean }) =>
    api<Driver>(`/api/v1/drivers/${id}`, { method: 'PATCH', body: changes }),
};

// ---------------------------------------------------------------- order-service (8103)
export const orderApi = {
  search: (filter: OrderFilter, page = 0, size = 10) =>
    api<Page<Order>>('/api/v1/orders', {
      query: {
        status: filter.status,
        origin: filter.origin?.trim(),
        destination: filter.destination?.trim(),
        from: filter.from,
        to: filter.to,
        page,
        size,
        sort: 'createdAt,desc',
      },
    }),
  get: (id: string) => api<Order>(`/api/v1/orders/${id}`),
  create: (origin: string, destination: string) =>
    api<Order>('/api/v1/orders', { method: 'POST', body: { origin, destination } }),
  changeStatus: (id: string, status: OrderStatus) =>
    api<Order>(`/api/v1/orders/${id}/status`, { method: 'PATCH', body: { status } }),
  assign: (id: string, driverId: string) =>
    api<Order>(`/api/v1/orders/${id}/assign`, { method: 'POST', body: { driverId } }),
};

// ---------------------------------------------------------------- attachment-service (8104)
export const attachmentApi = {
  list: (orderId: string) => api<Attachment[]>(`/api/v1/orders/${orderId}/attachments`),
  upload: (orderId: string, kind: AttachmentKind, file: File | Blob, fileName?: string) => {
    const form = new FormData();
    form.append('file', file, fileName ?? (file instanceof File ? file.name : 'archivo'));
    return api<Attachment>(`/api/v1/orders/${orderId}/attachments`, { method: 'POST', form, query: { kind } });
  },
  download: (orderId: string, attachmentId: string) =>
    apiBlob(`/api/v1/orders/${orderId}/attachments/${attachmentId}/download`),
};

// ---------------------------------------------------------------- health (actuator, vía proxy)
export type ServiceKey = 'auth' | 'driver' | 'order' | 'attachment';

export const SERVICES: { key: ServiceKey; name: string; port: number; description: string }[] = [
  { key: 'auth', name: 'auth-service', port: 8101, description: 'Registro, login y JWT' },
  { key: 'driver', name: 'driver-service', port: 8102, description: 'Conductores' },
  { key: 'order', name: 'order-service', port: 8103, description: 'Órdenes, estados y asignación' },
  { key: 'attachment', name: 'attachment-service', port: 8104, description: 'PDF e imágenes' },
];

export interface HealthResult {
  up: boolean;
  status: string;
  latencyMs: number;
}

export async function checkHealth(service: ServiceKey): Promise<HealthResult> {
  const start = performance.now();
  try {
    const response = await fetch(`/health/${service}`);
    const latencyMs = Math.round(performance.now() - start);
    const body = response.headers.get('Content-Type')?.includes('json') ? await response.json() : null;
    const up = response.ok && body?.status === 'UP';
    const status = up ? 'UP' : typeof body?.status === 'string' ? body.status : `CAÍDO (HTTP ${response.status})`;
    return { up, status, latencyMs };
  } catch {
    return { up: false, status: 'SIN RESPUESTA', latencyMs: Math.round(performance.now() - start) };
  }
}
