import { NavLink, Outlet } from 'react-router-dom';
import { useAuth } from '../auth/AuthContext';

const LINKS = [
  { to: '/', label: 'Panel', end: true },
  { to: '/ordenes', label: 'Órdenes' },
  { to: '/conductores', label: 'Conductores' },
  { to: '/pruebas', label: 'Pruebas' },
];

export function Layout() {
  const { session, logout } = useAuth();
  return (
    <div className="shell">
      <header className="topbar">
        <div className="brand">
          <span className="brand-mark" aria-hidden>
            ▣
          </span>
          PASE <span className="muted">· Órdenes de transporte</span>
        </div>
        <nav className="nav">
          {LINKS.map((link) => (
            <NavLink key={link.to} to={link.to} end={link.end} className={({ isActive }) => (isActive ? 'active' : '')}>
              {link.label}
            </NavLink>
          ))}
        </nav>
        <div className="user">
          <span className="muted small" title={`Rol: ${session?.role}`}>
            {session?.email}
          </span>
          <button className="btn btn-ghost" onClick={() => logout()}>
            Salir
          </button>
        </div>
      </header>
      <main className="content">
        <Outlet />
      </main>
    </div>
  );
}
