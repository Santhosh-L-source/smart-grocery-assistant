import { useState } from 'react';
import { NavLink } from 'react-router-dom';
import { useAuth } from '../context/AuthContext';

export default function Sidebar() {
  const { logout, user } = useAuth();
  const isAdmin = user?.role === 'ADMIN';
  const [mobileMenuOpen, setMobileMenuOpen] = useState(false);

  const navItems = isAdmin
    ? [
        { path: '/admin', label: 'Admin Panel', icon: '⚙️', adminOnly: true },
        { path: '/dashboard', label: 'Dashboard', icon: '📊', adminOnly: true },
        { path: '/scan', label: 'Scan & Bill', icon: '📸', adminOnly: false },
        { path: '/billing', label: 'Billing', icon: '🧾', adminOnly: false },
        { path: '/products', label: 'Products & Prices', icon: '📦', adminOnly: false },
        { path: '/sales', label: 'Sales History', icon: '💰', adminOnly: true },
        { path: '/price-history', label: 'Price History', icon: '📈', adminOnly: true },
        { path: '/inventory', label: 'Inventory', icon: '🏪', adminOnly: true },
        { path: '/voice', label: 'Voice Assistant', icon: '🎤', adminOnly: true },
      ]
    : [
        { path: '/scan', label: 'Scan & Bill', icon: '📸', adminOnly: false },
        { path: '/billing', label: 'Billing', icon: '🧾', adminOnly: false },
        { path: '/sales', label: 'Sales History', icon: '💰', adminOnly: false },
        { path: '/dashboard', label: 'Dashboard', icon: '📊', adminOnly: false },
        { path: '/products', label: 'Products & Prices', icon: '📦', adminOnly: false },
      ];

  const displayName = user?.name || user?.employeeId || 'User';
  const displayRole = user?.role || 'STAFF';

  return (
    <>
      {/* Mobile Top App Bar (Phones / Tablets) */}
      <header className="md:hidden fixed top-0 left-0 right-0 bg-slate-900 text-white z-40 px-4 pb-3 pt-[max(env(safe-area-inset-top,0px),48px)] flex items-center justify-between border-b border-slate-800 shadow-md">
        <div className="flex items-center gap-2">
          <span className="text-xl">🛒</span>
          <span className="font-bold text-base tracking-tight text-white">Smart Store</span>
        </div>
        <div className="flex items-center gap-2">
          <span
            className={`text-[11px] font-semibold px-2.5 py-0.5 rounded-full ${
              isAdmin
                ? 'bg-amber-500/20 text-amber-300 border border-amber-500/30'
                : 'bg-emerald-500/20 text-emerald-300 border border-emerald-500/30'
            }`}
          >
            {displayName} ({displayRole})
          </span>
          <button
            onClick={() => setMobileMenuOpen(!mobileMenuOpen)}
            className="p-1.5 rounded-lg bg-slate-800 text-slate-300 hover:text-white"
            aria-label="Toggle Navigation"
          >
            {mobileMenuOpen ? '✕' : '☰'}
          </button>
        </div>
      </header>

      {/* Mobile Drawer Overlay */}
      {mobileMenuOpen && (
        <div className="md:hidden fixed inset-0 z-50 flex">
          <div
            className="fixed inset-0 bg-black/60 backdrop-blur-sm"
            onClick={() => setMobileMenuOpen(false)}
          />
          <div className="relative w-72 max-w-[80vw] bg-slate-900 text-white h-full flex flex-col p-5 pt-[max(env(safe-area-inset-top,0px),48px)] shadow-2xl z-10">
            <div className="flex items-center justify-between pb-4 border-b border-slate-800">
              <div className="flex items-center gap-2">
                <span className="text-2xl">🛒</span>
                <div>
                  <h2 className="font-bold text-base text-white">Smart Store</h2>
                  <p className="text-xs text-slate-400">{displayName} ({displayRole})</p>
                </div>
              </div>
              <button
                onClick={() => setMobileMenuOpen(false)}
                className="text-slate-400 hover:text-white font-bold text-lg p-1"
              >
                ✕
              </button>
            </div>

            <nav className="flex-1 py-4 overflow-y-auto space-y-1">
              {navItems.map((item) => (
                <NavLink
                  key={item.path}
                  to={item.path}
                  end={item.path === '/'}
                  onClick={() => setMobileMenuOpen(false)}
                  className={({ isActive }) =>
                    `flex items-center px-4 py-2.5 text-sm font-medium rounded-lg transition-colors ${
                      isActive
                        ? 'bg-emerald-600 text-white shadow-sm'
                        : 'text-slate-300 hover:bg-slate-800 hover:text-white'
                    }`
                  }
                >
                  <span className="mr-3 text-lg">{item.icon}</span>
                  {item.label}
                </NavLink>
              ))}
            </nav>

            <div className="pt-4 border-t border-slate-800">
              <button
                onClick={() => {
                  setMobileMenuOpen(false);
                  logout();
                }}
                className="w-full flex items-center justify-center gap-2 px-4 py-2.5 text-sm font-medium text-red-400 hover:bg-red-950/40 rounded-lg transition-colors border border-red-900/40"
              >
                <span>🚪</span>
                Logout
              </button>
            </div>
          </div>
        </div>
      )}

      {/* Mobile Bottom Navigation Bar */}
      <nav className="md:hidden fixed bottom-0 left-0 right-0 bg-slate-900 border-t border-slate-800 z-40 flex items-center justify-around px-2 py-1 pb-[max(env(safe-area-inset-bottom,0px),8px)] shadow-lg">
        <NavLink
          to="/scan"
          className={({ isActive }) =>
            `flex flex-col items-center justify-center text-[11px] font-medium transition-colors py-1 ${
              isActive ? 'text-emerald-400 font-semibold' : 'text-slate-400 hover:text-slate-200'
            }`
          }
        >
          <span className="text-xl leading-none mb-1">📸</span>
          Scan
        </NavLink>

        <NavLink
          to="/billing"
          className={({ isActive }) =>
            `flex flex-col items-center justify-center text-[11px] font-medium transition-colors py-1 ${
              isActive ? 'text-emerald-400 font-semibold' : 'text-slate-400 hover:text-slate-200'
            }`
          }
        >
          <span className="text-xl leading-none mb-1">🧾</span>
          Billing
        </NavLink>

        <NavLink
          to="/products"
          className={({ isActive }) =>
            `flex flex-col items-center justify-center text-[11px] font-medium transition-colors py-1 ${
              isActive ? 'text-emerald-400 font-semibold' : 'text-slate-400 hover:text-slate-200'
            }`
          }
        >
          <span className="text-xl leading-none mb-1">📦</span>
          Products
        </NavLink>

        {isAdmin ? (
          <NavLink
            to="/admin"
            className={({ isActive }) =>
              `flex flex-col items-center justify-center text-[11px] font-medium transition-colors py-1 ${
                isActive ? 'text-amber-400 font-semibold' : 'text-slate-400 hover:text-slate-200'
              }`
            }
          >
            <span className="text-xl leading-none mb-1">⚙️</span>
            Admin
          </NavLink>
        ) : (
          <button
            onClick={() => setMobileMenuOpen(true)}
            className="flex flex-col items-center justify-center text-[11px] font-medium text-slate-400 hover:text-slate-200 py-1"
          >
            <span className="text-xl leading-none mb-1">☰</span>
            Menu
          </button>
        )}
      </nav>

      {/* Desktop Persistent Sidebar */}
      <aside className="hidden md:flex fixed left-0 top-0 h-full w-64 bg-gray-900 text-white flex-col z-50">
        <div className="p-6 border-b border-gray-800">
          <h1 className="text-xl font-bold tracking-tight">Smart Store</h1>
          <p className="text-gray-400 text-xs mt-0.5">Management System</p>
          <div className="mt-4 pt-3 border-t border-gray-800/80">
            <div className="flex items-center justify-between">
              <span className="text-sm font-semibold text-white truncate">{displayName}</span>
              <span
                className={`text-[11px] font-bold px-2 py-0.5 rounded-full ${
                  isAdmin
                    ? 'bg-amber-500/20 text-amber-300 border border-amber-500/30'
                    : 'bg-indigo-500/20 text-indigo-300 border border-indigo-500/30'
                }`}
              >
                {displayRole}
              </span>
            </div>
            <p className="text-xs text-gray-400 mt-0.5 font-mono">
              {displayName} ({displayRole})
            </p>
          </div>
        </div>

        <nav className="flex-1 py-4 overflow-y-auto space-y-1 px-3">
          {navItems.map((item) => (
            <NavLink
              key={item.path}
              to={item.path}
              end={item.path === '/'}
              className={({ isActive }) =>
                `flex items-center px-4 py-2.5 text-sm font-medium rounded-lg transition-colors ${
                  isActive
                    ? 'bg-indigo-600 text-white shadow-sm'
                    : 'text-gray-300 hover:bg-gray-800 hover:text-white'
                }`
              }
            >
              <span className="mr-3 text-base">{item.icon}</span>
              {item.label}
            </NavLink>
          ))}
        </nav>

        <div className="p-4 border-t border-gray-800">
          <button
            onClick={logout}
            className="w-full flex items-center justify-center gap-2 px-4 py-2 text-sm font-medium text-gray-300 hover:bg-red-950/40 hover:text-red-400 rounded-lg transition-colors border border-transparent hover:border-red-900/40"
          >
            <span>🚪</span>
            Logout
          </button>
        </div>
      </aside>
    </>
  );
}
