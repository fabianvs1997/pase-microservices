import type { ReactNode } from 'react';
import { ApiError } from '../api/client';
import type { OrderStatus, Page } from '../api/types';
import { STATUS_LABEL } from '../lib/orderStatus';

/** Muestra un error de la API tal como lo devuelve el backend: code, detalle, errores por campo y traceId. */
export function ProblemAlert({ error, onClose }: { error: unknown; onClose?: () => void }) {
  if (!error) return null;
  const apiError = error instanceof ApiError ? error : null;
  const problem = apiError?.problem;
  return (
    <div className="alert alert-error" role="alert">
      <div className="alert-head">
        <strong>
          {apiError ? `${apiError.status || 'Red'} · ${apiError.code}` : 'Error'}
        </strong>
        {onClose && (
          <button className="link" onClick={onClose} aria-label="Cerrar">
            ✕
          </button>
        )}
      </div>
      <div>{apiError ? apiError.message : String(error)}</div>
      {problem?.errors && problem.errors.length > 0 && (
        <ul className="field-errors">
          {problem.errors.map((e) => (
            <li key={e.field + e.message}>
              <code>{e.field}</code>: {e.message}
            </li>
          ))}
        </ul>
      )}
      {problem?.traceId && (
        <div className="muted small">
          traceId: <code>{problem.traceId}</code>
        </div>
      )}
    </div>
  );
}

export function SuccessAlert({ children, onClose }: { children: ReactNode; onClose?: () => void }) {
  return (
    <div className="alert alert-ok" role="status">
      <div className="alert-head">
        <span>{children}</span>
        {onClose && (
          <button className="link" onClick={onClose} aria-label="Cerrar">
            ✕
          </button>
        )}
      </div>
    </div>
  );
}

export function StatusBadge({ status }: { status: OrderStatus }) {
  return <span className={`badge badge-${status.toLowerCase()}`}>{STATUS_LABEL[status]}</span>;
}

export function ActiveBadge({ active }: { active: boolean }) {
  return <span className={`badge ${active ? 'badge-delivered' : 'badge-cancelled'}`}>{active ? 'Activo' : 'Inactivo'}</span>;
}

export function Pagination<T>({ page, onChange }: { page: Page<T>; onChange: (page: number) => void }) {
  if (page.totalPages <= 1) {
    return <div className="muted small">{page.totalElements} resultado(s)</div>;
  }
  return (
    <div className="pagination">
      <button className="btn btn-ghost" disabled={page.page === 0} onClick={() => onChange(page.page - 1)}>
        ← Anterior
      </button>
      <span className="muted small">
        Página {page.page + 1} de {page.totalPages} · {page.totalElements} resultado(s)
      </span>
      <button
        className="btn btn-ghost"
        disabled={page.page + 1 >= page.totalPages}
        onClick={() => onChange(page.page + 1)}
      >
        Siguiente →
      </button>
    </div>
  );
}

export function Card({ title, actions, children }: { title?: ReactNode; actions?: ReactNode; children: ReactNode }) {
  return (
    <section className="card">
      {(title || actions) && (
        <header className="card-head">
          {title && <h2>{title}</h2>}
          {actions && <div className="card-actions">{actions}</div>}
        </header>
      )}
      {children}
    </section>
  );
}

export function Empty({ children }: { children: ReactNode }) {
  return <div className="empty">{children}</div>;
}

export function Spinner() {
  return <span className="spinner" aria-label="Cargando" />;
}
