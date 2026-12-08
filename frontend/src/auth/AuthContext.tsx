import { createContext, useCallback, useContext, useEffect, useMemo, useRef, useState, type ReactNode } from 'react';
import { configureClient } from '../api/client';
import { authApi } from '../api/endpoints';
import { decodeJwt } from '../lib/format';

const STORAGE_KEY = 'pase.session';

interface Session {
  token: string;
  email: string;
  role: string;
  expiresAt: number; // epoch ms
}

interface AuthState {
  session: Session | null;
  login: (email: string, password: string) => Promise<void>;
  logout: (reason?: string) => void;
  /** Motivo del último cierre de sesión forzado (token caducado), para mostrarlo en el login. */
  logoutReason: string | null;
}

const AuthContext = createContext<AuthState | null>(null);

function loadSession(): Session | null {
  try {
    const raw = sessionStorage.getItem(STORAGE_KEY);
    if (!raw) return null;
    const session = JSON.parse(raw) as Session;
    return session.expiresAt > Date.now() ? session : null;
  } catch {
    return null;
  }
}

/**
 * Guarda el JWT en sessionStorage (se borra al cerrar la pestaña). Es suficiente para una herramienta interna
 * de pruebas; para producción convendría una cookie HttpOnly emitida por un gateway.
 */
export function AuthProvider({ children }: { children: ReactNode }) {
  const [session, setSession] = useState<Session | null>(loadSession);
  const [logoutReason, setLogoutReason] = useState<string | null>(null);

  const logout = useCallback((reason?: string) => {
    sessionStorage.removeItem(STORAGE_KEY);
    setSession(null);
    setLogoutReason(reason ?? null);
  }, []);

  // El cliente HTTP lee el token en cada petición y cierra la sesión si un servicio responde 401. Se actualiza
  // durante el render (no en un efecto) porque los efectos de los hijos, que hacen las primeras peticiones,
  // se ejecutan antes que los del padre.
  const tokenRef = useRef<string | null>(null);
  tokenRef.current = session?.token ?? null;
  useState(() =>
    configureClient(
      () => tokenRef.current,
      () => logout('Tu sesión caducó o el token ya no es válido. Vuelve a iniciar sesión.'),
    ),
  );

  // Cierre automático al caducar el token (1 h por defecto en auth-service).
  useEffect(() => {
    if (!session) return;
    const timer = window.setTimeout(
      () => logout('Tu sesión caducó. Vuelve a iniciar sesión.'),
      Math.max(0, session.expiresAt - Date.now()),
    );
    return () => window.clearTimeout(timer);
  }, [session, logout]);

  const login = useCallback(async (email: string, password: string) => {
    const response = await authApi.login(email, password);
    const claims = decodeJwt(response.accessToken);
    const next: Session = {
      token: response.accessToken,
      email: claims?.sub ?? email.trim().toLowerCase(),
      role: claims?.role ?? 'USER',
      expiresAt: claims?.exp ? claims.exp * 1000 : Date.now() + response.expiresIn * 1000,
    };
    sessionStorage.setItem(STORAGE_KEY, JSON.stringify(next));
    setLogoutReason(null);
    setSession(next);
  }, []);

  const value = useMemo(() => ({ session, login, logout, logoutReason }), [session, login, logout, logoutReason]);
  return <AuthContext.Provider value={value}>{children}</AuthContext.Provider>;
}

export function useAuth(): AuthState {
  const context = useContext(AuthContext);
  if (!context) throw new Error('useAuth debe usarse dentro de AuthProvider');
  return context;
}
