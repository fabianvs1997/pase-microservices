import { loadEnv } from 'vite';
import { defineConfig } from 'vitest/config';
import react from '@vitejs/plugin-react';

/**
 * En desarrollo (`npm run dev`) Vite hace de proxy hacia los 4 microservicios, igual que nginx en Docker:
 * el navegador solo habla con un origen y no hace falta configurar CORS en el backend.
 * Las URLs se pueden cambiar con variables de entorno (ver .env.example).
 */
export default defineConfig(({ mode }) => {
  const env = loadEnv(mode, process.cwd(), '');
  const auth = env.AUTH_URL ?? 'http://localhost:8101';
  const driver = env.DRIVER_URL ?? 'http://localhost:8102';
  const order = env.ORDER_URL ?? 'http://localhost:8103';
  const attachment = env.ATTACHMENT_URL ?? 'http://localhost:8104';
  const health = (target: string) => ({
    target,
    rewrite: () => '/actuator/health',
  });

  return {
    plugins: [react()],
    server: {
      port: 5173,
      proxy: {
        // Va antes que /api/v1/orders: los adjuntos cuelgan de la ruta de la orden pero los sirve otro servicio.
        '^/api/v1/orders/[^/]+/attachments': attachment,
        '/api/v1/orders': order,
        '/api/v1/drivers': driver,
        '/api/v1/auth': auth,
        '/health/auth': health(auth),
        '/health/driver': health(driver),
        '/health/order': health(order),
        '/health/attachment': health(attachment),
      },
    },
    test: {
      environment: 'node',
    },
  };
});
