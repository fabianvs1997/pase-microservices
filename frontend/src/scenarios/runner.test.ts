import { describe, expect, it } from 'vitest';
import type { RawResponse } from '../api/client';
import { evaluate, ScenarioContext, StepAborted, toMarkdown } from './runner';

const response = <T = unknown>(status: number, body: unknown): RawResponse<T> => ({
  status,
  ok: status >= 200 && status < 300,
  body: body as T,
  durationMs: 12.4,
  requestId: 'req-123',
});

describe('evaluate', () => {
  it('pasa si coinciden el estado y el code', () => {
    const r = evaluate('x', 'GET /x', response(409, { code: 'ORDER_NOT_ASSIGNABLE', traceId: 't1' }), {
      status: 409,
      code: 'ORDER_NOT_ASSIGNABLE',
    });
    expect(r).toMatchObject({ pass: true, code: 'ORDER_NOT_ASSIGNABLE', traceId: 't1', durationMs: 12 });
  });

  it('falla si el estado es otro', () => {
    const r = evaluate('x', 'GET /x', response(500, { code: 'INTERNAL_ERROR' }), { status: 409 });
    expect(r.pass).toBe(false);
    expect(r.failure).toContain('HTTP 500');
  });

  it('falla si el estado coincide pero el code no', () => {
    const r = evaluate('x', 'GET /x', response(409, { code: 'CONCURRENT_MODIFICATION' }), {
      status: 409,
      code: 'INVALID_STATUS_TRANSITION',
    });
    expect(r.pass).toBe(false);
    expect(r.failure).toContain('CONCURRENT_MODIFICATION');
  });

  it('aplica la comprobación del cuerpo solo en respuestas 2xx', () => {
    const r = evaluate('x', 'GET /x', response<{ status: string }>(200, { status: 'DOWN' }), {
      status: 200,
      check: (b: { status: string }) => (b.status === 'UP' ? null : `status ${b.status}`),
    });
    expect(r).toMatchObject({ pass: false, failure: 'status DOWN' });
  });

  it('acepta varios estados', () => {
    expect(evaluate('x', 'GET /x', response(422, {}), { status: [409, 422] }).pass).toBe(true);
  });
});

describe('ScenarioContext', () => {
  it('corta el escenario si falla un paso obligatorio', async () => {
    const ctx = new ScenarioContext();
    await expect(ctx.step('crear', 'POST /x', async () => response(500, {}), { status: 201 }, true)).rejects.toBeInstanceOf(
      StepAborted,
    );
    expect(ctx.steps).toHaveLength(1);
  });

  it('notifica cada paso al listener', async () => {
    const seen: number[] = [];
    const ctx = new ScenarioContext((steps) => seen.push(steps.length));
    await ctx.step('a', 'GET /a', async () => response(200, {}), { status: 200 });
    ctx.assert('b', false, 'no coincide');
    expect(seen).toEqual([1, 2]);
    expect(ctx.steps[1]).toMatchObject({ pass: false, failure: 'no coincide' });
  });
});

describe('toMarkdown', () => {
  it('resume los pasos en una tabla', () => {
    const md = toMarkdown(
      [
        {
          title: 'Estados',
          steps: [evaluate('salto', 'PATCH', response(409, { code: 'INVALID_STATUS_TRANSITION' }), { status: 409 })],
        },
      ],
      new Date('2026-12-08T00:00:00Z'),
    );
    expect(md).toContain('1/1 pasos OK');
    expect(md).toContain('| OK | salto | `PATCH` | 409 | 409 INVALID_STATUS_TRANSITION |');
  });
});
