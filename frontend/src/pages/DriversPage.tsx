import { useCallback, useEffect, useState, type FormEvent } from 'react';
import { driverApi } from '../api/endpoints';
import type { Driver, Page } from '../api/types';
import { ActiveBadge, Card, Empty, Pagination, ProblemAlert, SuccessAlert } from '../components/ui';

const LICENSE_PATTERN = '^[A-Za-z0-9\\-]{5,30}$';

export function DriversPage() {
  const [page, setPage] = useState<Page<Driver> | null>(null);
  const [pageIndex, setPageIndex] = useState(0);
  const [error, setError] = useState<unknown>(null);
  const [notice, setNotice] = useState<string | null>(null);

  const [name, setName] = useState('');
  const [license, setLicense] = useState('');
  const [busy, setBusy] = useState(false);

  // driver-service solo lista activos; los que se desactivan en esta sesión se guardan aquí para poder reactivarlos.
  const [deactivated, setDeactivated] = useState<Driver[]>([]);
  const [lookupId, setLookupId] = useState('');

  const load = useCallback(async () => {
    try {
      setPage(await driverApi.listActive(pageIndex, 10));
    } catch (e) {
      setError(e);
    }
  }, [pageIndex]);

  useEffect(() => {
    load();
  }, [load]);

  async function create(event: FormEvent) {
    event.preventDefault();
    setBusy(true);
    setError(null);
    setNotice(null);
    try {
      const driver = await driverApi.create(name, license);
      setNotice(`Conductor ${driver.name} creado con licencia ${driver.licenseNumber}.`);
      setName('');
      setLicense('');
      await load();
    } catch (e) {
      setError(e);
    } finally {
      setBusy(false);
    }
  }

  async function setActive(driver: Driver, active: boolean) {
    setError(null);
    setNotice(null);
    try {
      const updated = await driverApi.update(driver.id, { active });
      setDeactivated((list) =>
        active ? list.filter((d) => d.id !== updated.id) : [updated, ...list.filter((d) => d.id !== updated.id)],
      );
      setNotice(`${updated.name} ahora está ${updated.active ? 'activo' : 'inactivo'}.`);
      await load();
    } catch (e) {
      setError(e);
    }
  }

  async function rename(driver: Driver) {
    const next = window.prompt('Nuevo nombre del conductor', driver.name);
    if (next === null || next.trim() === driver.name) return;
    setError(null);
    try {
      const updated = await driverApi.update(driver.id, { name: next });
      setNotice(`Nombre actualizado: ${updated.name}.`);
      await load();
    } catch (e) {
      setError(e);
    }
  }

  async function lookup(event: FormEvent) {
    event.preventDefault();
    setError(null);
    try {
      const driver = await driverApi.get(lookupId.trim());
      if (!driver.active) {
        setDeactivated((list) => [driver, ...list.filter((d) => d.id !== driver.id)]);
      }
      setNotice(`${driver.name} (${driver.licenseNumber}) está ${driver.active ? 'activo' : 'inactivo'}.`);
      setLookupId('');
    } catch (e) {
      setError(e);
    }
  }

  return (
    <div className="stack">
      <div className="page-head">
        <h1>Conductores</h1>
      </div>

      {notice && <SuccessAlert onClose={() => setNotice(null)}>{notice}</SuccessAlert>}
      <ProblemAlert error={error} onClose={() => setError(null)} />

      <div className="grid-2">
        <Card title="Nuevo conductor">
          <form className="form" onSubmit={create}>
            <label>
              Nombre
              <input required maxLength={150} value={name} onChange={(e) => setName(e.target.value)} />
            </label>
            <label>
              Número de licencia
              <input
                required
                pattern={LICENSE_PATTERN}
                title="De 5 a 30 caracteres: letras, dígitos o guiones"
                value={license}
                onChange={(e) => setLicense(e.target.value)}
                placeholder="LIC-123456"
              />
              <span className="hint">Única. Se guarda en mayúsculas: «lic-1» y «LIC-1» son la misma.</span>
            </label>
            <button className="btn btn-primary" disabled={busy}>
              {busy ? 'Guardando…' : 'Crear conductor'}
            </button>
          </form>
        </Card>

        <Card title="Buscar por id">
          <form className="form" onSubmit={lookup}>
            <label>
              Id del conductor (UUID)
              <input required value={lookupId} onChange={(e) => setLookupId(e.target.value)} />
              <span className="hint">Encuentra también conductores inactivos, que no salen en el listado.</span>
            </label>
            <button className="btn">Buscar</button>
          </form>
        </Card>
      </div>

      <Card title="Conductores activos">
        {!page ? null : page.content.length === 0 ? (
          <Empty>No hay conductores activos.</Empty>
        ) : (
          <>
            <table className="table">
              <thead>
                <tr>
                  <th>Nombre</th>
                  <th>Licencia</th>
                  <th>Estado</th>
                  <th>Id</th>
                  <th />
                </tr>
              </thead>
              <tbody>
                {page.content.map((d) => (
                  <tr key={d.id}>
                    <td>{d.name}</td>
                    <td>
                      <code>{d.licenseNumber}</code>
                    </td>
                    <td>
                      <ActiveBadge active={d.active} />
                    </td>
                    <td>
                      <CopyId id={d.id} />
                    </td>
                    <td className="right nowrap">
                      <button className="btn btn-ghost" onClick={() => rename(d)}>
                        Renombrar
                      </button>
                      <button className="btn btn-ghost danger" onClick={() => setActive(d, false)}>
                        Desactivar
                      </button>
                    </td>
                  </tr>
                ))}
              </tbody>
            </table>
            <Pagination page={page} onChange={setPageIndex} />
          </>
        )}
      </Card>

      {deactivated.length > 0 && (
        <Card title="Inactivos (vistos en esta sesión)">
          <table className="table">
            <tbody>
              {deactivated.map((d) => (
                <tr key={d.id}>
                  <td>{d.name}</td>
                  <td>
                    <code>{d.licenseNumber}</code>
                  </td>
                  <td>
                    <ActiveBadge active={false} />
                  </td>
                  <td className="right">
                    <button className="btn btn-ghost" onClick={() => setActive(d, true)}>
                      Reactivar
                    </button>
                  </td>
                </tr>
              ))}
            </tbody>
          </table>
          <p className="muted small">
            driver-service no tiene un endpoint para listar inactivos; aquí solo aparecen los que desactivaste o buscaste.
          </p>
        </Card>
      )}
    </div>
  );
}

function CopyId({ id }: { id: string }) {
  const [copied, setCopied] = useState(false);
  return (
    <button
      className="link mono small"
      title="Copiar id"
      onClick={async () => {
        await navigator.clipboard?.writeText(id);
        setCopied(true);
        window.setTimeout(() => setCopied(false), 1200);
      }}
    >
      {copied ? 'copiado' : id.slice(0, 8) + '…'}
    </button>
  );
}
