import { useCallback, useEffect, useState } from 'react';
import { Link } from 'react-router-dom';
import { checkHealth, driverApi, orderApi, SERVICES, type HealthResult, type ServiceKey } from '../api/endpoints';
import type { Order, OrderStatus } from '../api/types';
import { Card, Empty, ProblemAlert, StatusBadge } from '../components/ui';
import { formatDate } from '../lib/format';
import { ALL_STATUSES, STATUS_LABEL } from '../lib/orderStatus';

const HEALTH_REFRESH_MS = 10_000;

export function DashboardPage() {
  const [health, setHealth] = useState<Partial<Record<ServiceKey, HealthResult>>>({});
  const [counts, setCounts] = useState<Partial<Record<OrderStatus, number>>>({});
  const [activeDrivers, setActiveDrivers] = useState<number | null>(null);
  const [recent, setRecent] = useState<Order[]>([]);
  const [error, setError] = useState<unknown>(null);

  const refreshHealth = useCallback(async () => {
    const results = await Promise.all(SERVICES.map(async (s) => [s.key, await checkHealth(s.key)] as const));
    setHealth(Object.fromEntries(results));
  }, []);

  useEffect(() => {
    refreshHealth();
    const timer = window.setInterval(refreshHealth, HEALTH_REFRESH_MS);
    return () => window.clearInterval(timer);
  }, [refreshHealth]);

  useEffect(() => {
    (async () => {
      try {
        // Un recuento por estado: se pide una página de tamaño 1 y se lee totalElements.
        const byStatus = await Promise.all(
          ALL_STATUSES.map(async (status) => [status, (await orderApi.search({ status }, 0, 1)).totalElements] as const),
        );
        setCounts(Object.fromEntries(byStatus));
        setRecent((await orderApi.search({}, 0, 5)).content);
      } catch (e) {
        setError(e);
      }
      try {
        setActiveDrivers((await driverApi.listActive(0, 1)).totalElements);
      } catch (e) {
        setError(e);
      }
    })();
  }, []);

  return (
    <div className="stack">
      <div className="page-head">
        <h1>Panel</h1>
        <div className="row">
          <Link className="btn btn-primary" to="/ordenes?nueva=1">
            + Nueva orden
          </Link>
          <Link className="btn" to="/pruebas">
            Ejecutar pruebas
          </Link>
        </div>
      </div>

      <Card
        title="Estado de los microservicios"
        actions={
          <button className="btn btn-ghost" onClick={refreshHealth}>
            Actualizar
          </button>
        }
      >
        <div className="grid-4">
          {SERVICES.map((s) => {
            const h = health[s.key];
            const state = !h ? 'pending' : h.up ? 'up' : 'down';
            return (
              <div key={s.key} className={`service service-${state}`}>
                <div className="service-head">
                  <span className={`dot dot-${state}`} />
                  <strong>{s.name}</strong>
                </div>
                <div className="muted small">
                  :{s.port} · {s.description}
                </div>
                <div className="small">
                  {h ? (
                    <>
                      {h.status} · {h.latencyMs} ms
                    </>
                  ) : (
                    'Comprobando…'
                  )}
                </div>
              </div>
            );
          })}
        </div>
        <p className="muted small">Se consulta /actuator/health de cada servicio cada 10 s.</p>
      </Card>

      <ProblemAlert error={error} onClose={() => setError(null)} />

      <div className="grid-5">
        {ALL_STATUSES.map((status) => (
          <Link key={status} to={`/ordenes?status=${status}`} className="stat">
            <span className="stat-value">{counts[status] ?? '—'}</span>
            <span className="stat-label">
              <StatusBadge status={status} />
            </span>
          </Link>
        ))}
        <Link to="/conductores" className="stat">
          <span className="stat-value">{activeDrivers ?? '—'}</span>
          <span className="stat-label muted">Conductores activos</span>
        </Link>
      </div>

      <Card title="Órdenes recientes" actions={<Link to="/ordenes">Ver todas →</Link>}>
        {recent.length === 0 ? (
          <Empty>Aún no hay órdenes. Crea una o ejecuta las pruebas para generar datos.</Empty>
        ) : (
          <table className="table">
            <thead>
              <tr>
                <th>Ruta</th>
                <th>Estado</th>
                <th>Conductor</th>
                <th>Creada</th>
              </tr>
            </thead>
            <tbody>
              {recent.map((o) => (
                <tr key={o.id}>
                  <td>
                    <Link to={`/ordenes/${o.id}`}>
                      {o.origin} → {o.destination}
                    </Link>
                  </td>
                  <td>
                    <StatusBadge status={o.status} />
                  </td>
                  <td>{o.driverName ?? <span className="muted">Sin asignar</span>}</td>
                  <td className="muted">{formatDate(o.createdAt)}</td>
                </tr>
              ))}
            </tbody>
          </table>
        )}
      </Card>
      <p className="muted small">
        Estados: {ALL_STATUSES.map((s) => STATUS_LABEL[s]).join(' · ')}. Entregada y Cancelada son terminales.
      </p>
    </div>
  );
}
