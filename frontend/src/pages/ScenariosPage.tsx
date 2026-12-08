import { useState } from 'react';
import { Card } from '../components/ui';
import { ScenarioContext, StepAborted, toMarkdown, type ScenarioReport, type StepResult } from '../scenarios/runner';
import { SCENARIOS, type Scenario } from '../scenarios/scenarios';

type RunState = 'idle' | 'running' | 'done';

interface ScenarioRun {
  state: RunState;
  steps: StepResult[];
  error?: string;
  durationMs?: number;
}

export function ScenariosPage() {
  const [runs, setRuns] = useState<Record<string, ScenarioRun>>({});
  const [running, setRunning] = useState(false);
  const [copied, setCopied] = useState(false);
  const [onlyFailures, setOnlyFailures] = useState(false);

  function update(id: string, patch: Partial<ScenarioRun>) {
    setRuns((r) => ({ ...r, [id]: { ...(r[id] ?? { state: 'idle', steps: [] }), ...patch } }));
  }

  async function runOne(scenario: Scenario) {
    update(scenario.id, { state: 'running', steps: [], error: undefined });
    const start = performance.now();
    const ctx = new ScenarioContext((steps) => update(scenario.id, { steps }));
    let error: string | undefined;
    try {
      await scenario.run(ctx);
    } catch (e) {
      error = e instanceof StepAborted ? `paso obligatorio falló → ${e.message}` : String(e);
    }
    update(scenario.id, { state: 'done', steps: ctx.steps, error, durationMs: Math.round(performance.now() - start) });
  }

  async function runAll() {
    setRunning(true);
    setRuns({});
    for (const scenario of SCENARIOS) {
      await runOne(scenario);
    }
    setRunning(false);
  }

  async function runSingle(scenario: Scenario) {
    setRunning(true);
    await runOne(scenario);
    setRunning(false);
  }

  const reports: ScenarioReport[] = SCENARIOS.filter((s) => runs[s.id]?.state === 'done').map((s) => ({
    title: s.title,
    steps: runs[s.id].steps,
    error: runs[s.id].error,
  }));
  const allSteps = Object.values(runs).flatMap((r) => r.steps);
  const passed = allSteps.filter((s) => s.pass).length;
  const failed = allSteps.length - passed;

  async function copyReport() {
    await navigator.clipboard?.writeText(toMarkdown(reports));
    setCopied(true);
    window.setTimeout(() => setCopied(false), 1500);
  }

  function downloadReport() {
    const blob = new Blob([toMarkdown(reports)], { type: 'text/markdown' });
    const url = URL.createObjectURL(blob);
    const link = document.createElement('a');
    link.href = url;
    link.download = `pruebas-pase-${new Date().toISOString().slice(0, 19).replace(/:/g, '')}.md`;
    link.click();
    URL.revokeObjectURL(url);
  }

  return (
    <div className="stack">
      <div className="page-head">
        <div>
          <h1>Pruebas de punta a punta</h1>
          <p className="muted">
            Ejecutan peticiones reales contra los 4 microservicios y comparan el código HTTP y el <code>code</code> de
            negocio con lo esperado. Cada ejecución crea sus propios datos, así que se pueden repetir.
          </p>
        </div>
        <div className="row">
          <button className="btn btn-primary" disabled={running} onClick={runAll}>
            {running ? 'Ejecutando…' : '▶ Ejecutar todas'}
          </button>
        </div>
      </div>

      {allSteps.length > 0 && (
        <div className={`summary ${failed ? 'summary-fail' : running ? '' : 'summary-ok'}`}>
          <div>
            <strong className="summary-num">{passed}</strong> OK
            <strong className="summary-num fail">{failed}</strong> fallos
            <span className="muted"> de {allSteps.length} pasos</span>
          </div>
          <div className="row">
            <label className="toggle small">
              <input type="checkbox" checked={onlyFailures} onChange={(e) => setOnlyFailures(e.target.checked)} /> Solo fallos
            </label>
            <button className="btn btn-ghost" disabled={reports.length === 0} onClick={copyReport}>
              {copied ? 'Copiado' : 'Copiar informe (Markdown)'}
            </button>
            <button className="btn btn-ghost" disabled={reports.length === 0} onClick={downloadReport}>
              Descargar .md
            </button>
          </div>
        </div>
      )}

      {SCENARIOS.map((scenario) => {
        const run = runs[scenario.id];
        const ok = run?.steps.filter((s) => s.pass).length ?? 0;
        const total = run?.steps.length ?? 0;
        const state = !run ? 'idle' : run.state === 'running' ? 'running' : run.error || ok < total ? 'fail' : 'ok';
        const steps = onlyFailures ? run?.steps.filter((s) => !s.pass) ?? [] : run?.steps ?? [];
        return (
          <Card
            key={scenario.id}
            title={
              <span className="scenario-title">
                <span className={`dot dot-${state === 'ok' ? 'up' : state === 'fail' ? 'down' : 'pending'} ${state === 'running' ? 'pulse' : ''}`} />
                {scenario.title}
                {run && (
                  <span className="muted small">
                    {ok}/{total}
                    {run.durationMs !== undefined && ` · ${run.durationMs} ms`}
                  </span>
                )}
              </span>
            }
            actions={
              <button className="btn btn-ghost" disabled={running} onClick={() => runSingle(scenario)}>
                Ejecutar
              </button>
            }
          >
            <p className="muted small">
              {scenario.description} <span className="tags">{scenario.services.map((s) => <span key={s} className="tag">{s}</span>)}</span>
            </p>
            {run?.error && <div className="alert alert-error small">Interrumpido: {run.error}</div>}
            {steps.length > 0 && (
              <table className="table steps">
                <thead>
                  <tr>
                    <th />
                    <th>Paso</th>
                    <th>Petición</th>
                    <th>Esperado</th>
                    <th>Obtenido</th>
                    <th className="right">ms</th>
                  </tr>
                </thead>
                <tbody>
                  {steps.map((s, i) => (
                    <StepRow key={i} step={s} />
                  ))}
                </tbody>
              </table>
            )}
          </Card>
        );
      })}
    </div>
  );
}

function StepRow({ step }: { step: StepResult }) {
  const [open, setOpen] = useState(false);
  // Comprobaciones sin petición propia (bytes iguales, resultado de peticiones concurrentes).
  const isAssertion = step.request === '—';
  return (
    <>
      <tr className={`clickable ${step.pass ? '' : 'row-fail'}`} onClick={() => setOpen((v) => !v)} title="Ver respuesta">
        <td>{step.pass ? <span className="ok">✔</span> : <span className="fail">✘</span>}</td>
        <td>{step.name}</td>
        <td className="mono small">{step.request}</td>
        <td className="mono small">{isAssertion ? 'se cumple' : step.expected}</td>
        <td className="mono small">
          {isAssertion ? (step.pass ? 'se cumple' : 'no se cumple') : `${step.status}${step.code ? ` ${step.code}` : ''}`}
        </td>
        <td className="right muted small">{isAssertion ? '' : step.durationMs}</td>
      </tr>
      {open && (
        <tr className="step-detail">
          <td />
          <td colSpan={5}>
            {step.failure && (
              <div className="fail small">
                <strong>Fallo:</strong> {step.failure}
              </div>
            )}
            {step.detail && <div className="small">detail: {step.detail}</div>}
            {step.traceId && (
              <div className="small muted">
                traceId: <code>{step.traceId}</code>
              </div>
            )}
            {step.body !== undefined && step.body !== null && (
              <pre className="json">{typeof step.body === 'string' ? step.body : JSON.stringify(step.body, null, 2)}</pre>
            )}
          </td>
        </tr>
      )}
    </>
  );
}
