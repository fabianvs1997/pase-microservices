// Pruebas de carga de los 4 microservicios con k6.
//
//   docker compose -f k6/docker-compose.yml run --rm --service-ports k6                  (PROFILE=load)
//   docker compose -f k6/docker-compose.yml run --rm --service-ports -e PROFILE=stress k6
//
// Cada iteración es un usuario despachando una orden de punta a punta: consulta conductores y órdenes, crea una
// orden, le asigna un conductor y la lleva a IN_TRANSIT y DELIVERED (o la cancela). Así la carga pasa por las
// llamadas entre servicios (order-service → driver-service), que es donde aparecen los cuellos de botella.

import http from 'k6/http';
import { check, group, sleep } from 'k6';
import { randomItem, uuidv4 } from 'https://jslib.k6.io/k6-utils/1.4.0/index.js';

const AUTH = __ENV.AUTH_URL || 'http://localhost:8101';
const DRIVER = __ENV.DRIVER_URL || 'http://localhost:8102';
const ORDER = __ENV.ORDER_URL || 'http://localhost:8103';
const PROFILE = __ENV.PROFILE || 'load';

// Perfiles: cuántos usuarios virtuales (VU) y durante cuánto tiempo.
const PROFILES = {
  // Comprobación rápida de que el script y el entorno funcionan.
  smoke: { stages: [{ duration: '30s', target: 2 }] },
  // Carga normal sostenida.
  load: {
    stages: [
      { duration: '30s', target: 20 },
      { duration: '2m', target: 20 },
      { duration: '30s', target: 0 },
    ],
  },
  // Subir por escalones hasta ver dónde empieza a degradarse.
  stress: {
    stages: [
      { duration: '1m', target: 50 },
      { duration: '1m', target: 100 },
      { duration: '1m', target: 150 },
      { duration: '1m', target: 200 },
      { duration: '1m', target: 0 },
    ],
  },
  // Pico repentino: de casi nada a mucho en segundos, y vuelta a la calma.
  spike: {
    stages: [
      { duration: '20s', target: 5 },
      { duration: '10s', target: 200 },
      { duration: '1m', target: 200 },
      { duration: '10s', target: 5 },
      { duration: '30s', target: 5 },
    ],
  },
};
if (!PROFILES[PROFILE]) throw new Error(`PROFILE desconocido: ${PROFILE} (smoke, load, stress, spike)`);

// En carga normal se exige más; en estrés y picos lo que interesa es ver la degradación, no que «apruebe».
const STRICT = PROFILE === 'smoke' || PROFILE === 'load';
export const options = {
  stages: PROFILES[PROFILE].stages,
  thresholds: {
    http_req_failed: [STRICT ? 'rate<0.01' : 'rate<0.05'],
    http_req_duration: [STRICT ? 'p(95)<500' : 'p(95)<2000'],
    checks: [STRICT ? 'rate>0.99' : 'rate>0.95'],
  },
  summaryTrendStats: ['avg', 'med', 'p(90)', 'p(95)', 'p(99)', 'max'],
};

const CITIES = ['CDMX', 'Puebla', 'Guadalajara', 'Monterrey', 'Querétaro', 'Toluca', 'León', 'Mérida', 'Veracruz'];

// Una sola vez antes de la prueba: el login cuesta un bcrypt, así que todos los VU comparten el token
// (dura 1 h; ningún perfil pasa de 6 min). También se asegura de que haya conductores a los que asignar.
export function setup() {
  const credentials = JSON.stringify({ email: 'k6@example.com', password: 'S3cure-Passw0rd' });
  const json = { headers: { 'Content-Type': 'application/json' } };
  // 409 si el usuario ya existe de otra ejecución: no cuenta como fallo.
  http.post(`${AUTH}/api/v1/auth/register`, credentials, {
    ...json,
    responseCallback: http.expectedStatuses(201, 409),
  });
  const login = http.post(`${AUTH}/api/v1/auth/login`, credentials, json);
  if (login.status !== 200) throw new Error(`login falló: ${login.status} ${login.body}`);
  const token = login.json('accessToken');

  const auth = { headers: { 'Content-Type': 'application/json', Authorization: `Bearer ${token}` } };
  let drivers = http.get(`${DRIVER}/api/v1/drivers?size=100`, auth).json('content') || [];
  for (let i = drivers.length; i < 10; i++) {
    const license = `K6-${Math.floor(Math.random() * 1e8)}`;
    http.post(`${DRIVER}/api/v1/drivers`, JSON.stringify({ name: `Conductor k6 ${i + 1}`, licenseNumber: license }), auth);
  }
  drivers = http.get(`${DRIVER}/api/v1/drivers?size=100`, auth).json('content');
  return { token, driverIds: drivers.map((d) => d.id) };
}

export default function ({ token, driverIds }) {
  // Un X-Request-Id por iteración: en Kibana, app.traceId : "k6-..." muestra todo lo que hizo esa iteración.
  const traceId = `k6-${uuidv4()}`;
  const params = (name) => ({
    headers: { 'Content-Type': 'application/json', Authorization: `Bearer ${token}`, 'X-Request-Id': traceId },
    tags: { name }, // agrupa las métricas por endpoint y no por URL (cada orden tiene su id)
  });

  group('consultas', () => {
    const drivers = http.get(`${DRIVER}/api/v1/drivers?size=20`, params('GET /drivers'));
    check(drivers, { 'listar conductores → 200': (r) => r.status === 200 });
    const orders = http.get(`${ORDER}/api/v1/orders?status=IN_TRANSIT&size=20`, params('GET /orders'));
    check(orders, { 'listar órdenes → 200': (r) => r.status === 200 });
  });

  group('despachar orden', () => {
    const [origin, destination] = [randomItem(CITIES), randomItem(CITIES)];
    const created = http.post(`${ORDER}/api/v1/orders`, JSON.stringify({ origin, destination }), params('POST /orders'));
    if (!check(created, { 'crear orden → 201': (r) => r.status === 201 })) return;
    const id = created.json('id');

    const assigned = http.post(`${ORDER}/api/v1/orders/${id}/assign`, JSON.stringify({ driverId: randomItem(driverIds) }), params('POST /orders/{id}/assign'));
    if (!check(assigned, { 'asignar conductor → 200': (r) => r.status === 200 })) return;

    // 1 de cada 10 se cancela; el resto se entrega.
    const path = Math.random() < 0.1 ? ['CANCELLED'] : ['IN_TRANSIT', 'DELIVERED'];
    for (const status of path) {
      const r = http.patch(`${ORDER}/api/v1/orders/${id}/status`, JSON.stringify({ status }), params('PATCH /orders/{id}/status'));
      // Si un paso falla, el siguiente daría un 409 INVALID_STATUS_TRANSITION que no es un fallo real.
      if (!check(r, { [`cambiar a ${status} → 200`]: (res) => res.status === 200 })) return;
    }

    const detail = http.get(`${ORDER}/api/v1/orders/${id}`, params('GET /orders/{id}'));
    check(detail, { 'consultar orden → 200': (r) => r.status === 200 });
  });

  sleep(Math.random() + 0.5); // un usuario real no encadena peticiones sin pausa
}
