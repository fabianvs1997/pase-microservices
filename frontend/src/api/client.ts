import type { Problem } from './types';

/**
 * Error de una llamada a la API. Conserva el estado HTTP y, si el servicio respondió con
 * application/problem+json, el problema completo (code, detail, traceId, errors[]).
 */
export class ApiError extends Error {
  readonly status: number;
  readonly problem: Problem;

  constructor(status: number, problem: Problem) {
    super(problem.detail ?? problem.title ?? `HTTP ${status}`);
    this.name = 'ApiError';
    this.status = status;
    this.problem = problem;
  }

  /** Código de negocio (ORDER_NOT_ASSIGNABLE…) o, si no hay, el estado HTTP. */
  get code(): string {
    return this.problem.code ?? `HTTP_${this.status}`;
  }
}

/** Respuesta cruda de la API, para la pantalla de pruebas, que necesita el estado aunque sea un error. */
export interface RawResponse<T = unknown> {
  status: number;
  ok: boolean;
  body: T | Problem | null;
  durationMs: number;
  requestId: string | null;
}

type TokenProvider = () => string | null;
type UnauthorizedHandler = () => void;

let tokenProvider: TokenProvider = () => null;
let onUnauthorized: UnauthorizedHandler = () => {};

/** Lo llama AuthContext: así el cliente siempre usa el token vigente y avisa si caduca. */
export function configureClient(provider: TokenProvider, unauthorized: UnauthorizedHandler): void {
  tokenProvider = provider;
  onUnauthorized = unauthorized;
}

export interface RequestOptions {
  method?: string;
  body?: unknown;
  form?: FormData;
  /** Token explícito; `null` envía la petición sin Authorization. Por defecto, el de la sesión. */
  token?: string | null;
  query?: Record<string, string | number | undefined | null>;
}

export function buildUrl(path: string, query?: RequestOptions['query']): string {
  const params = new URLSearchParams();
  for (const [key, value] of Object.entries(query ?? {})) {
    if (value !== undefined && value !== null && value !== '') {
      params.append(key, String(value));
    }
  }
  const qs = params.toString();
  return qs ? `${path}?${qs}` : path;
}

/**
 * Convierte cualquier cuerpo de error en un Problem. Si un servicio está caído, nginx (o Vite) responde con
 * HTML en lugar de problem+json: se traduce a un mensaje entendible.
 */
export function toProblem(status: number, text: string, contentType: string | null): Problem {
  if (text && contentType?.includes('json')) {
    try {
      return JSON.parse(text) as Problem;
    } catch {
      // cae al mensaje genérico
    }
  }
  if (status === 502 || status === 503 || status === 504) {
    return {
      status,
      title: 'Servicio no disponible',
      code: 'GATEWAY_UNAVAILABLE',
      detail: 'El microservicio no responde. Comprueba que su contenedor esté arriba (docker compose ps).',
    };
  }
  return { status, title: `HTTP ${status}`, detail: text ? text.slice(0, 300) : undefined };
}

async function send(path: string, options: RequestOptions): Promise<Response> {
  const headers: Record<string, string> = {};
  const token = options.token === undefined ? tokenProvider() : options.token;
  if (token) {
    headers.Authorization = `Bearer ${token}`;
  }
  let body: BodyInit | undefined;
  if (options.form) {
    body = options.form;
  } else if (options.body !== undefined) {
    headers['Content-Type'] = 'application/json';
    body = JSON.stringify(options.body);
  }
  try {
    return await fetch(buildUrl(path, options.query), { method: options.method ?? 'GET', headers, body });
  } catch {
    throw new ApiError(0, {
      status: 0,
      title: 'Sin conexión',
      code: 'NETWORK_ERROR',
      detail: 'No se pudo contactar con el servidor del frontend.',
    });
  }
}

async function readError(response: Response): Promise<ApiError> {
  const text = await response.text();
  return new ApiError(response.status, toProblem(response.status, text, response.headers.get('Content-Type')));
}

/** Petición JSON. Lanza ApiError si la respuesta no es 2xx. */
export async function api<T>(path: string, options: RequestOptions = {}): Promise<T> {
  const response = await send(path, options);
  if (!response.ok) {
    const error = await readError(response);
    if (response.status === 401 && options.token === undefined) {
      onUnauthorized();
    }
    throw error;
  }
  if (response.status === 204) {
    return undefined as T;
  }
  const text = await response.text();
  return (text ? JSON.parse(text) : undefined) as T;
}

/** Descarga binaria (adjuntos). Lanza ApiError si la respuesta no es 2xx. */
export async function apiBlob(path: string): Promise<Blob> {
  const response = await send(path, {});
  if (!response.ok) {
    throw await readError(response);
  }
  return response.blob();
}

/** Petición que nunca lanza por estado HTTP: la usan los escenarios de prueba. */
export async function apiRaw<T = unknown>(path: string, options: RequestOptions = {}): Promise<RawResponse<T>> {
  const start = performance.now();
  let response: Response;
  try {
    response = await send(path, options);
  } catch (e) {
    const problem = e instanceof ApiError ? e.problem : { detail: String(e) };
    return { status: 0, ok: false, body: problem, durationMs: performance.now() - start, requestId: null };
  }
  const contentType = response.headers.get('Content-Type');
  let body: T | Problem | null = null;
  if (contentType?.includes('json')) {
    const text = await response.text();
    body = text ? (JSON.parse(text) as T) : null;
  } else if (!response.ok) {
    body = toProblem(response.status, await response.text(), contentType);
  } else {
    body = (await response.arrayBuffer()) as unknown as T;
  }
  return {
    status: response.status,
    ok: response.ok,
    body,
    durationMs: performance.now() - start,
    requestId: response.headers.get('X-Request-Id'),
  };
}
