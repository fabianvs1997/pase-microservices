import { useCallback, useEffect, useState, type FormEvent } from 'react';
import { Link, useNavigate, useSearchParams } from 'react-router-dom';
import { orderApi } from '../api/endpoints';
import type { Order, OrderFilter, OrderStatus, Page } from '../api/types';
import { Card, Empty, Pagination, ProblemAlert, StatusBadge } from '../components/ui';
import { formatDate, localInputToIso, shortId } from '../lib/format';
import { ALL_STATUSES, STATUS_LABEL } from '../lib/orderStatus';

const PAGE_SIZE = 10;

export function OrdersPage() {
  const navigate = useNavigate();
  const [params, setParams] = useSearchParams();
  const [page, setPage] = useState<Page<Order> | null>(null);
  const [error, setError] = useState<unknown>(null);
  const [loading, setLoading] = useState(false);

  // Los filtros viven en la URL: se pueden compartir y el botón Atrás los conserva.
  const filter: OrderFilter = {
    status: (params.get('status') as OrderStatus | null) ?? '',
    origin: params.get('origin') ?? '',
    destination: params.get('destination') ?? '',
    from: params.get('from') ?? '',
    to: params.get('to') ?? '',
  };
  const pageIndex = Number(params.get('page') ?? 0);
  const filterKey = params.toString();

  const [draft, setDraft] = useState({ ...filter, fromLocal: '', toLocal: '' });
  const [showCreate, setShowCreate] = useState(params.get('nueva') === '1');

  const load = useCallback(async () => {
    setLoading(true);
    try {
      setPage(await orderApi.search(filter, pageIndex, PAGE_SIZE));
      setError(null);
    } catch (e) {
      setError(e);
    } finally {
      setLoading(false);
    }
    // filterKey resume todos los filtros de la URL: es la única dependencia real.
  }, [filterKey]);

  useEffect(() => {
    load();
  }, [load]);

  function applyFilters(event: FormEvent) {
    event.preventDefault();
    const next = new URLSearchParams();
    if (draft.status) next.set('status', draft.status);
    if (draft.origin?.trim()) next.set('origin', draft.origin.trim());
    if (draft.destination?.trim()) next.set('destination', draft.destination.trim());
    const from = localInputToIso(draft.fromLocal);
    const to = localInputToIso(draft.toLocal);
    if (from) next.set('from', from);
    if (to) next.set('to', to);
    setParams(next);
  }

  function clearFilters() {
    setDraft({ status: '', origin: '', destination: '', from: '', to: '', fromLocal: '', toLocal: '' });
    setParams(new URLSearchParams());
  }

  function goToPage(index: number) {
    const next = new URLSearchParams(params);
    next.set('page', String(index));
    setParams(next);
  }

  return (
    <div className="stack">
      <div className="page-head">
        <h1>Órdenes</h1>
        <button className="btn btn-primary" onClick={() => setShowCreate((v) => !v)}>
          {showCreate ? 'Cerrar' : '+ Nueva orden'}
        </button>
      </div>

      {showCreate && <CreateOrder onCreated={(order) => navigate(`/ordenes/${order.id}`)} />}

      <Card title="Filtros">
        <form className="filters" onSubmit={applyFilters}>
          <label>
            Estado
            <select value={draft.status} onChange={(e) => setDraft({ ...draft, status: e.target.value as OrderStatus })}>
              <option value="">Todos</option>
              {ALL_STATUSES.map((s) => (
                <option key={s} value={s}>
                  {STATUS_LABEL[s]}
                </option>
              ))}
            </select>
          </label>
          <label>
            Origen contiene
            <input value={draft.origin} onChange={(e) => setDraft({ ...draft, origin: e.target.value })} />
          </label>
          <label>
            Destino contiene
            <input value={draft.destination} onChange={(e) => setDraft({ ...draft, destination: e.target.value })} />
          </label>
          <label>
            Creada desde
            <input
              type="datetime-local"
              value={draft.fromLocal}
              onChange={(e) => setDraft({ ...draft, fromLocal: e.target.value })}
            />
          </label>
          <label>
            Creada hasta
            <input
              type="datetime-local"
              value={draft.toLocal}
              onChange={(e) => setDraft({ ...draft, toLocal: e.target.value })}
            />
          </label>
          <div className="filters-actions">
            <button className="btn btn-primary">Buscar</button>
            <button type="button" className="btn btn-ghost" onClick={clearFilters}>
              Limpiar
            </button>
          </div>
        </form>
        {filterKey && (
          <p className="muted small">
            Consulta enviada: <code>GET /api/v1/orders?{filterKey}</code>
          </p>
        )}
      </Card>

      <ProblemAlert error={error} onClose={() => setError(null)} />

      <Card title={loading ? 'Resultados…' : 'Resultados'}>
        {!page ? null : page.content.length === 0 ? (
          <Empty>No hay órdenes con estos filtros.</Empty>
        ) : (
          <>
            <table className="table">
              <thead>
                <tr>
                  <th>Id</th>
                  <th>Origen</th>
                  <th>Destino</th>
                  <th>Estado</th>
                  <th>Conductor</th>
                  <th>Creada</th>
                </tr>
              </thead>
              <tbody>
                {page.content.map((o) => (
                  <tr key={o.id} className="clickable" onClick={() => navigate(`/ordenes/${o.id}`)}>
                    <td>
                      <Link to={`/ordenes/${o.id}`} className="mono">
                        {shortId(o.id)}
                      </Link>
                    </td>
                    <td>{o.origin}</td>
                    <td>{o.destination}</td>
                    <td>
                      <StatusBadge status={o.status} />
                    </td>
                    <td>{o.driverName ?? <span className="muted">Sin asignar</span>}</td>
                    <td className="muted nowrap">{formatDate(o.createdAt)}</td>
                  </tr>
                ))}
              </tbody>
            </table>
            <Pagination page={page} onChange={goToPage} />
          </>
        )}
      </Card>
    </div>
  );
}

function CreateOrder({ onCreated }: { onCreated: (order: Order) => void }) {
  const [origin, setOrigin] = useState('');
  const [destination, setDestination] = useState('');
  const [error, setError] = useState<unknown>(null);
  const [busy, setBusy] = useState(false);

  async function submit(event: FormEvent) {
    event.preventDefault();
    setBusy(true);
    setError(null);
    try {
      onCreated(await orderApi.create(origin, destination));
    } catch (e) {
      setError(e);
    } finally {
      setBusy(false);
    }
  }

  return (
    <Card title="Nueva orden">
      <form className="form-inline" onSubmit={submit}>
        <label>
          Origen
          <input required maxLength={200} value={origin} onChange={(e) => setOrigin(e.target.value)} placeholder="Av. Reforma 222, CDMX" />
        </label>
        <label>
          Destino
          <input
            required
            maxLength={200}
            value={destination}
            onChange={(e) => setDestination(e.target.value)}
            placeholder="Blvd. 5 de Mayo 10, Puebla"
          />
        </label>
        <button className="btn btn-primary" disabled={busy}>
          {busy ? 'Creando…' : 'Crear orden'}
        </button>
      </form>
      <ProblemAlert error={error} />
      <p className="muted small">La orden nace en estado Creada y sin conductor.</p>
    </Card>
  );
}
