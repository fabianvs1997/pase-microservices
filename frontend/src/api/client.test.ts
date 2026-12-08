import { describe, expect, it } from 'vitest';
import { ApiError, buildUrl, toProblem } from './client';

describe('buildUrl', () => {
  it('omite los parámetros vacíos', () => {
    expect(buildUrl('/api/v1/orders', { status: 'CREATED', origin: '', from: undefined, page: 0 })).toBe(
      '/api/v1/orders?status=CREATED&page=0',
    );
  });

  it('codifica los valores', () => {
    expect(buildUrl('/x', { origin: 'Av. Reforma & 5' })).toBe('/x?origin=Av.+Reforma+%26+5');
  });

  it('sin parámetros devuelve la ruta tal cual', () => {
    expect(buildUrl('/x')).toBe('/x');
  });
});

describe('toProblem', () => {
  it('lee un problem+json', () => {
    const body = JSON.stringify({ status: 409, code: 'ORDER_NOT_ASSIGNABLE', traceId: 'abc' });
    expect(toProblem(409, body, 'application/problem+json')).toMatchObject({ code: 'ORDER_NOT_ASSIGNABLE', traceId: 'abc' });
  });

  it('traduce el HTML de un 502 del proxy a un mensaje entendible', () => {
    const problem = toProblem(502, '<html>Bad Gateway</html>', 'text/html');
    expect(problem.code).toBe('GATEWAY_UNAVAILABLE');
    expect(problem.detail).toContain('docker compose ps');
  });

  it('no falla con un JSON roto', () => {
    expect(toProblem(500, '{roto', 'application/json').title).toBe('HTTP 500');
  });
});

describe('ApiError', () => {
  it('usa el code de negocio o, si no hay, el estado', () => {
    expect(new ApiError(409, { code: 'INVALID_STATUS_TRANSITION' }).code).toBe('INVALID_STATUS_TRANSITION');
    expect(new ApiError(401, {}).code).toBe('HTTP_401');
  });
});
