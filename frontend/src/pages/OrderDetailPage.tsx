import { useCallback, useEffect, useRef, useState, type FormEvent } from 'react';
import { Link, useParams } from 'react-router-dom';
import { attachmentApi, driverApi, orderApi } from '../api/endpoints';
import type { Attachment, AttachmentKind, Driver, Order, OrderStatus } from '../api/types';
import { Card, Empty, ProblemAlert, StatusBadge, SuccessAlert } from '../components/ui';
import { formatBytes, formatDate } from '../lib/format';
import { ALL_STATUSES, allowedTransitions, canTransition, isTerminal, TRANSITION_LABEL } from '../lib/orderStatus';

const MAX_BYTES = 5 * 1024 * 1024;

export function OrderDetailPage() {
  const { id = '' } = useParams();
  const [order, setOrder] = useState<Order | null>(null);
  const [error, setError] = useState<unknown>(null);
  const [notice, setNotice] = useState<string | null>(null);
  // Muestra también las transiciones prohibidas, para comprobar que el backend responde 409.
  const [testMode, setTestMode] = useState(false);

  const load = useCallback(async () => {
    try {
      setOrder(await orderApi.get(id));
    } catch (e) {
      setError(e);
    }
  }, [id]);

  useEffect(() => {
    load();
  }, [load]);

  async function changeStatus(target: OrderStatus) {
    setError(null);
    setNotice(null);
    try {
      const updated = await orderApi.changeStatus(id, target);
      setOrder(updated);
      setNotice(`Estado cambiado a ${target}.`);
    } catch (e) {
      setError(e);
      await load();
    }
  }

  if (!order) {
    return (
      <div className="stack">
        <Link to="/ordenes">← Órdenes</Link>
        <ProblemAlert error={error} />
      </div>
    );
  }

  const buttons = testMode ? ALL_STATUSES.filter((s) => s !== order.status) : allowedTransitions(order.status);

  return (
    <div className="stack">
      <Link to="/ordenes">← Órdenes</Link>
      <div className="page-head">
        <div>
          <h1>
            {order.origin} → {order.destination}
          </h1>
          <div className="muted small mono">{order.id}</div>
        </div>
        <StatusBadge status={order.status} />
      </div>

      {notice && <SuccessAlert onClose={() => setNotice(null)}>{notice}</SuccessAlert>}
      <ProblemAlert error={error} onClose={() => setError(null)} />

      <div className="grid-2">
        <Card title="Datos">
          <dl className="dl">
            <dt>Estado</dt>
            <dd>
              <StatusBadge status={order.status} />
            </dd>
            <dt>Conductor</dt>
            <dd>
              {order.driverName ? (
                <>
                  {order.driverName} <span className="muted mono small">{order.driverId?.slice(0, 8)}</span>
                </>
              ) : (
                <span className="muted">Sin asignar</span>
              )}
            </dd>
            <dt>Creada</dt>
            <dd>{formatDate(order.createdAt)}</dd>
            <dt>Actualizada</dt>
            <dd>{formatDate(order.updatedAt)}</dd>
          </dl>
          <StatusTrack status={order.status} />
        </Card>

        <Card
          title="Cambiar estado"
          actions={
            <label className="toggle small">
              <input type="checkbox" checked={testMode} onChange={(e) => setTestMode(e.target.checked)} /> Modo prueba
            </label>
          }
        >
          {buttons.length === 0 ? (
            <Empty>Estado terminal: no admite más cambios. Activa «Modo prueba» para comprobar que el backend lo rechaza.</Empty>
          ) : (
            <div className="row wrap">
              {buttons.map((target) => {
                const allowed = canTransition(order.status, target);
                return (
                  <button
                    key={target}
                    className={`btn ${allowed ? (target === 'CANCELLED' ? 'btn-danger' : 'btn-primary') : 'btn-invalid'}`}
                    title={allowed ? '' : 'Transición no permitida: el backend debe responder 409'}
                    onClick={() => changeStatus(target)}
                  >
                    {TRANSITION_LABEL[target]}
                    {!allowed && ' (409)'}
                  </button>
                );
              })}
            </div>
          )}
          <p className="muted small">
            {testMode
              ? 'Los botones rayados son transiciones prohibidas: sirven para ver el error INVALID_STATUS_TRANSITION.'
              : 'Solo se muestran las transiciones permitidas por la máquina de estados.'}
          </p>
        </Card>
      </div>

      <AssignDriver order={order} testMode={testMode} onAssigned={(o) => { setOrder(o); setNotice(`Conductor ${o.driverName} asignado.`); }} />
      <Attachments order={order} testMode={testMode} />
    </div>
  );
}

function StatusTrack({ status }: { status: OrderStatus }) {
  const steps: OrderStatus[] = status === 'CANCELLED' ? ['CREATED', 'CANCELLED'] : ['CREATED', 'IN_TRANSIT', 'DELIVERED'];
  const current = steps.indexOf(status);
  return (
    <ol className="track">
      {steps.map((s, i) => (
        <li key={s} className={i < current ? 'done' : i === current ? `current ${isTerminal(s) ? 'terminal' : ''}` : ''}>
          <StatusBadge status={s} />
        </li>
      ))}
    </ol>
  );
}

function AssignDriver({ order, testMode, onAssigned }: { order: Order; testMode: boolean; onAssigned: (o: Order) => void }) {
  const [drivers, setDrivers] = useState<Driver[]>([]);
  const [driverId, setDriverId] = useState('');
  const [error, setError] = useState<unknown>(null);
  const [busy, setBusy] = useState(false);
  const assignable = order.status === 'CREATED';

  useEffect(() => {
    driverApi
      .listActive(0, 100)
      .then((p) => setDrivers(p.content))
      .catch(setError);
  }, []);

  async function submit(event: FormEvent) {
    event.preventDefault();
    setBusy(true);
    setError(null);
    try {
      onAssigned(await orderApi.assign(order.id, driverId.trim()));
      setDriverId('');
    } catch (e) {
      setError(e);
    } finally {
      setBusy(false);
    }
  }

  return (
    <Card title={order.driverId ? 'Reasignar conductor' : 'Asignar conductor'}>
      {!assignable && !testMode ? (
        <p className="muted">Solo se asigna conductor a órdenes en estado Creada. Esta está en {order.status}.</p>
      ) : (
        <form className="form-inline" onSubmit={submit}>
          <label>
            Conductor activo
            <select value={drivers.some((d) => d.id === driverId) ? driverId : ''} onChange={(e) => setDriverId(e.target.value)}>
              <option value="">Elige uno…</option>
              {drivers.map((d) => (
                <option key={d.id} value={d.id}>
                  {d.name} · {d.licenseNumber}
                </option>
              ))}
            </select>
          </label>
          <label>
            …o pega un id
            <input value={driverId} onChange={(e) => setDriverId(e.target.value)} placeholder="UUID del conductor" />
          </label>
          <button className="btn btn-primary" disabled={busy || !driverId.trim()}>
            {busy ? 'Asignando…' : 'Asignar'}
          </button>
        </form>
      )}
      <ProblemAlert error={error} onClose={() => setError(null)} />
      <p className="muted small">
        order-service consulta a driver-service: si el conductor no existe → 404, si está inactivo → 409, si
        driver-service no responde → 503. Pega el id de un conductor inactivo o inventado para verlo.
      </p>
    </Card>
  );
}

function Attachments({ order, testMode }: { order: Order; testMode: boolean }) {
  const [items, setItems] = useState<Attachment[]>([]);
  const [kind, setKind] = useState<AttachmentKind>('DOCUMENT');
  const [file, setFile] = useState<File | null>(null);
  const [error, setError] = useState<unknown>(null);
  const [notice, setNotice] = useState<string | null>(null);
  const [busy, setBusy] = useState(false);
  const [previews, setPreviews] = useState<Record<string, string>>({});
  const inputRef = useRef<HTMLInputElement>(null);

  const load = useCallback(async () => {
    try {
      setItems(await attachmentApi.list(order.id));
    } catch (e) {
      setError(e);
    }
  }, [order.id]);

  useEffect(() => {
    load();
  }, [load]);

  // Las miniaturas se descargan con el token (un <img src> no envía Authorization). loaded evita repetir descargas.
  const loaded = useRef(new Set<string>());
  useEffect(() => {
    for (const a of items) {
      if (a.kind !== 'IMAGE' || loaded.current.has(a.id)) continue;
      loaded.current.add(a.id);
      attachmentApi
        .download(order.id, a.id)
        .then((blob) => setPreviews((p) => ({ ...p, [a.id]: URL.createObjectURL(blob) })))
        .catch(() => loaded.current.delete(a.id));
    }
  }, [items, order.id]);

  async function upload(event: FormEvent) {
    event.preventDefault();
    if (!file) return;
    setBusy(true);
    setError(null);
    setNotice(null);
    try {
      const saved = await attachmentApi.upload(order.id, kind, file);
      setNotice(`${saved.fileName} subido (${saved.contentType}, ${formatBytes(saved.size)}).`);
      setFile(null);
      if (inputRef.current) inputRef.current.value = '';
      await load();
    } catch (e) {
      setError(e);
    } finally {
      setBusy(false);
    }
  }

  async function download(a: Attachment) {
    setError(null);
    try {
      const blob = await attachmentApi.download(order.id, a.id);
      const url = URL.createObjectURL(blob);
      const link = document.createElement('a');
      link.href = url;
      link.download = a.fileName;
      link.click();
      window.setTimeout(() => URL.revokeObjectURL(url), 10_000);
    } catch (e) {
      setError(e);
    }
  }

  async function open(a: Attachment) {
    setError(null);
    try {
      const url = URL.createObjectURL(await attachmentApi.download(order.id, a.id));
      window.open(url, '_blank', 'noopener');
    } catch (e) {
      setError(e);
    }
  }

  const accept = kind === 'DOCUMENT' ? '.pdf,application/pdf' : '.png,.jpg,.jpeg,image/png,image/jpeg';
  const tooBig = file !== null && file.size > MAX_BYTES;
  const blocked = !order.driverId && !testMode;

  return (
    <Card title={`Adjuntos (${items.length})`}>
      {blocked ? (
        <p className="muted">Asigna un conductor para poder adjuntar archivos (si no, el backend responde 409 ORDER_NOT_ASSIGNED).</p>
      ) : (
        <form className="form-inline" onSubmit={upload}>
          <label>
            Tipo
            <select value={kind} onChange={(e) => setKind(e.target.value as AttachmentKind)}>
              <option value="DOCUMENT">Documento (PDF)</option>
              <option value="IMAGE">Imagen (PNG / JPEG)</option>
            </select>
          </label>
          <label className="grow">
            Archivo (máx. 5 MB)
            <input
              ref={inputRef}
              type="file"
              accept={testMode ? undefined : accept}
              onChange={(e) => setFile(e.target.files?.[0] ?? null)}
            />
          </label>
          <button className="btn btn-primary" disabled={busy || !file}>
            {busy ? 'Subiendo…' : 'Subir'}
          </button>
        </form>
      )}
      {tooBig && <div className="alert alert-warn">El archivo pesa {formatBytes(file!.size)}: el servidor lo rechazará.</div>}
      {notice && <SuccessAlert onClose={() => setNotice(null)}>{notice}</SuccessAlert>}
      <ProblemAlert error={error} onClose={() => setError(null)} />
      {testMode && (
        <p className="muted small">
          Modo prueba: el selector acepta cualquier archivo. Prueba con un .txt renombrado a .pdf: el servidor mira el
          contenido real y responde 400 INVALID_FILE.
        </p>
      )}

      {items.length === 0 ? (
        <Empty>Sin adjuntos.</Empty>
      ) : (
        <div className="attachments">
          {items.map((a) => (
            <div key={a.id} className="attachment">
              <div className="thumb">
                {previews[a.id] ? <img src={previews[a.id]} alt={a.fileName} /> : <span className="file-icon">{a.kind === 'DOCUMENT' ? 'PDF' : 'IMG'}</span>}
              </div>
              <div className="attachment-body">
                <strong title={a.fileName}>{a.fileName}</strong>
                <span className="muted small">
                  {a.contentType} · {formatBytes(a.size)} · {formatDate(a.uploadedAt)}
                </span>
                <div className="row">
                  <button className="btn btn-ghost" onClick={() => open(a)}>
                    Ver
                  </button>
                  <button className="btn btn-ghost" onClick={() => download(a)}>
                    Descargar
                  </button>
                </div>
              </div>
            </div>
          ))}
        </div>
      )}
    </Card>
  );
}
