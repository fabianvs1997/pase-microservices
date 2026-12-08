import type { RawResponse } from '../api/client';
import type { Problem } from '../api/types';

/** Resultado de un paso: qué se pidió, qué se esperaba y qué respondió el backend. */
export interface StepResult {
  name: string;
  request: string;
  expected: string;
  status: number;
  code?: string;
  detail?: string;
  traceId?: string;
  durationMs: number;
  pass: boolean;
  failure?: string;
  body?: unknown;
}

export interface Expectation<T> {
  status: number | number[];
  /** Código de negocio esperado en el problem+json (ORDER_NOT_ASSIGNABLE…). */
  code?: string | string[];
  /** Comprobación adicional del cuerpo; devuelve un mensaje si falla. */
  check?: (body: T) => string | null | undefined;
}

/** Se lanza para cortar un escenario cuando falla un paso del que dependen los siguientes. */
export class StepAborted extends Error {}

export class ScenarioContext {
  readonly steps: StepResult[] = [];
  private readonly listener: (steps: StepResult[]) => void;

  constructor(listener: (steps: StepResult[]) => void = () => {}) {
    this.listener = listener;
  }

  /**
   * Ejecuta una petición y la compara con lo esperado. Devuelve el cuerpo tipado si el paso pasa; si falla y
   * `required` es true, corta el escenario (los pasos siguientes dependen de este).
   */
  async step<T>(
    name: string,
    request: string,
    call: () => Promise<RawResponse<T>>,
    expect: Expectation<T>,
    required = false,
  ): Promise<T> {
    const response = await call();
    const result = evaluate(name, request, response, expect);
    this.steps.push(result);
    this.listener([...this.steps]);
    if (!result.pass && required) {
      throw new StepAborted(`${name}: ${result.failure}`);
    }
    return response.body as T;
  }

  /** Registra una comprobación que no es una petición (por ejemplo, que dos descargas sean iguales). */
  assert(name: string, ok: boolean, failure: string): void {
    this.steps.push({
      name,
      request: '—',
      expected: 'true',
      status: ok ? 200 : 0,
      durationMs: 0,
      pass: ok,
      failure: ok ? undefined : failure,
    });
    this.listener([...this.steps]);
  }
}

export function evaluate<T>(name: string, request: string, response: RawResponse<T>, expect: Expectation<T>): StepResult {
  const statuses = Array.isArray(expect.status) ? expect.status : [expect.status];
  const codes = expect.code === undefined ? null : Array.isArray(expect.code) ? expect.code : [expect.code];
  const problem = !response.ok && response.body && typeof response.body === 'object' ? (response.body as Problem) : null;

  let failure: string | undefined;
  if (!statuses.includes(response.status)) {
    failure = `HTTP ${response.status || 'sin respuesta'}, se esperaba ${statuses.join(' o ')}`;
  } else if (codes && !codes.includes(problem?.code ?? '')) {
    failure = `code ${problem?.code ?? '(ninguno)'}, se esperaba ${codes.join(' o ')}`;
  } else if (expect.check && response.ok) {
    failure = expect.check(response.body as T) ?? undefined;
  }

  return {
    name,
    request,
    expected: statuses.join('/') + (codes ? ` ${codes.join('/')}` : ''),
    status: response.status,
    code: problem?.code,
    detail: problem?.detail,
    traceId: problem?.traceId ?? response.requestId ?? undefined,
    durationMs: Math.round(response.durationMs),
    pass: failure === undefined,
    failure,
    body: response.body instanceof ArrayBuffer ? `(${response.body.byteLength} bytes)` : response.body,
  };
}

export interface ScenarioReport {
  title: string;
  steps: StepResult[];
  error?: string;
}

/** Informe en Markdown, para pegar en un issue, en el README o en la defensa. */
export function toMarkdown(reports: ScenarioReport[], date = new Date()): string {
  const all = reports.flatMap((r) => r.steps);
  const passed = all.filter((s) => s.pass).length;
  const lines = [
    `# Pruebas de la API PASE`,
    '',
    `Fecha: ${date.toISOString()} · ${passed}/${all.length} pasos OK`,
    '',
  ];
  for (const report of reports) {
    const ok = report.steps.filter((s) => s.pass).length;
    lines.push(`## ${report.title} (${ok}/${report.steps.length})`, '');
    lines.push('| Resultado | Paso | Petición | Esperado | Obtenido |', '|---|---|---|---|---|');
    for (const s of report.steps) {
      const got = `${s.status}${s.code ? ' ' + s.code : ''}`;
      lines.push(`| ${s.pass ? 'OK' : 'FALLO'} | ${s.name} | \`${s.request}\` | ${s.expected} | ${got} |`);
    }
    if (report.error) lines.push('', `> Escenario interrumpido: ${report.error}`);
    lines.push('');
  }
  return lines.join('\n');
}
