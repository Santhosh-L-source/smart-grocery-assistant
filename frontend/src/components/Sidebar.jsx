import { useState } from 'react';
import { NavLink } from 'react-router-dom';
import { useAuth } from '../context/AuthContext';
import { useLanguage } from '../context/LanguageContext';

export default function Sidebar() {
  const { logout, user } = useAuth();
  const { lang, setLang, t } = useLanguage();
  const isAdmin = user?.role === 'ADMIN';
  const [mobileMenuOpen, setMobileMenuOpen] = useState(false);

  const navItems = isAdmin
    ? [
        { path: '/admin', label: t('adminPanel'), icon: '⚙️', adminOnly: true },
        { path: '/dashboard', label: t('dashboard'), icon: '📊', adminOnly: true },
        { path: '/scan', label: t('scanAndBill'), icon: '📸', adminOnly: false },
        { path: '/billing', label: t('billing'), icon: '🧾', adminOnly: false },
        { path: '/products', label: t('productsAndPrices'), icon: '📦', adminOnly: false },
        { path: '/sales', label: t('salesHistory'), icon: '💰', adminOnly: true },
        { path: '/price-history', label: t('priceHistory'), icon: '📈', adminOnly: true },
        { path: '/inventory', label: t('inventory'), icon: '🏪', adminOnly: true },
        { path: '/voice', label: t('voiceAssistant'), icon: '🎤', adminOnly: true },
      ]
    : [
        { path: '/scan', label: t('scanAndBill'), icon: '📸', adminOnly: false },
        { path: '/billing', label: t('billing'), icon: '🧾', adminOnly: false },
        { path: '/sales', label: t('salesHistory'), icon: '💰', adminOnly: false },
        { path: '/dashboard', label: t('dashboard'), icon: '📊', adminOnly: false },
        { path: '/products', label: t('productsAndPrices'), icon: '📦', adminOnly: false },
      ];

  const displayName = user?.name || user?.employeeId || 'User';
  const displayRole = user?.role || 'STAFF';

  return (
    <>
      {/* Mobile Top App Bar (Phones / Tablets) */}
      <header className="md:hidden fixed top-0 left-0 right-0 bg-slate-900/95 backdrop-blur-md text-white z-40 px-3.5 pb-3 pt-[max(env(safe-area-inset-top,0px),12px)] flex items-center justify-between gap-2 border-b border-slate-800 shadow-md">
        <div className="flex items-center gap-2 min-w-0">
          <span className="text-xl flex-shrink-0">🛒</span>
          <span className="font-bold text-sm sm:text-base tracking-tight text-white truncate leading-snug">
            {t('appName')}
          </span>
        </div>
        <div className="flex items-center gap-2 flex-shrink-0">
          <div className="flex items-center bg-slate-800 rounded-lg p-0.5 border border-slate-700" role="group" aria-label="Language Switch">
            <button
              type="button"
              onClick={() => setLang('en')}
              className={`px-2 py-1 text-[11px] font-bold rounded-md transition-colors whitespace-nowrap leading-none ${
                lang === 'en' ? 'bg-emerald-600 text-white shadow-xs' : 'text-slate-300 hover:text-white'
              }`}
            >
              EN
            </button>
            <button
              type="button"
              onClick={() => setLang('ta')}
              className={`px-2 py-1 text-[11px] font-bold rounded-md transition-colors whitespace-nowrap leading-none ${
                lang === 'ta' ? 'bg-emerald-600 text-white shadow-xs' : 'text-slate-300 hover:text-white'
              }`}
            >
              தமிழ்
            </button>
          </div>
          <span
            className={`hidden sm:inline-flex text-[11px] font-semibold px-2.5 py-1 rounded-full whitespace-nowrap ${
              isAdmin
                ? 'bg-amber-500/20 text-amber-300 border border-amber-500/30'
                : 'bg-emerald-500/20 text-emerald-300 border border-emerald-500/30'
            }`}
          >
            {displayName} ({displayRole})
          </span>
          <button
            onClick={() => setMobileMenuOpen(!mobileMenuOpen)}
            className="p-2 rounded-lg bg-slate-800 text-slate-200 hover:text-white border border-slate-700/80 leading-none"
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
      <nav className="md:hidden fixed bottom-0 left-0 right-0 bg-slate-900/95 backdrop-blur-md border-t border-slate-800 z-40 flex items-center justify-between gap-1 px-2 pt-1.5 pb-[max(env(safe-area-inset-bottom,0px),10px)] shadow-lg">
        <NavLink
          to="/scan"
          className={({ isActive }) =>
            `flex-1 min-w-0 flex flex-col items-center justify-center text-[10px] leading-tight font-medium transition-colors py-1 px-1 rounded-lg ${
              isActive ? 'text-emerald-400 font-semibold bg-emerald-500/10' : 'text-slate-400 hover:text-slate-200'
            }`
          }
        >
          <span className="text-lg leading-none mb-1">📸</span>
          <span className="truncate max-w-full">{t('scan')}</span>
        </NavLink>

        <NavLink
          to="/billing"
          className={({ isActive }) =>
            `flex-1 min-w-0 flex flex-col items-center justify-center text-[10px] leading-tight font-medium transition-colors py-1 px-1 rounded-lg ${
              isActive ? 'text-emerald-400 font-semibold bg-emerald-500/10' : 'text-slate-400 hover:text-slate-200'
            }`
          }
        >
          <span className="text-lg leading-none mb-1">🧾</span>
          <span className="truncate max-w-full">{t('billing')}</span>
        </NavLink>

        <NavLink
          to="/products"
          className={({ isActive }) =>
            `flex-1 min-w-0 flex flex-col items-center justify-center text-[10px] leading-tight font-medium transition-colors py-1 px-1 rounded-lg ${
              isActive ? 'text-emerald-400 font-semibold bg-emerald-500/10' : 'text-slate-400 hover:text-slate-200'
            }`
          }
        >
          <span className="text-lg leading-none mb-1">📦</span>
          <span className="truncate max-w-full">{t('products')}</span>
        </NavLink>

        {isAdmin ? (
          <NavLink
            to="/admin"
            className={({ isActive }) =>
              `flex-1 min-w-0 flex flex-col items-center justify-center text-[10px] leading-tight font-medium transition-colors py-1 px-1 rounded-lg ${
                isActive ? 'text-amber-400 font-semibold bg-amber-500/10' : 'text-slate-400 hover:text-slate-200'
              }`
            }
          >
            <span className="text-lg leading-none mb-1">⚙️</span>
            <span className="truncate max-w-full">{t('admin')}</span>
          </NavLink>
        ) : (
          <button
            onClick={() => setMobileMenuOpen(true)}
            className="flex-1 min-w-0 flex flex-col items-center justify-center text-[10px] leading-tight font-medium text-slate-400 hover:text-slate-200 py-1 px-1 rounded-lg"
          >
            <span className="text-lg leading-none mb-1">☰</span>
            <span className="truncate max-w-full">{t('menu')}</span>
          </button>
        )}
      </nav>

      {/* Desktop Persistent Sidebar */}
      <aside className="hidden md:flex fixed left-0 top-0 h-full w-64 bg-gray-900 text-white flex-col z-50">
        <div className="p-6 border-b border-gray-800">
          <h1 className="text-xl font-bold tracking-tight">{t('appName')}</h1>
          <p className="text-gray-400 text-xs mt-0.5">{t('managementSystem')}</p>
          <div className="mt-3 flex items-center bg-gray-800 rounded-lg p-1 border border-gray-700">
            <button
              type="button"
              onClick={() => setLang('en')}
              className={`flex-1 py-1 text-xs font-semibold rounded-md transition-colors ${
                lang === 'en' ? 'bg-indigo-600 text-white' : 'text-gray-300 hover:text-white'
              }`}
            >
              English
            </button>
            <button
              type="button"
              onClick={() => setLang('ta')}
              className={`flex-1 py-1 text-xs font-semibold rounded-md transition-colors ${
                lang === 'ta' ? 'bg-indigo-600 text-white' : 'text-gray-300 hover:text-white'
              }`}
            >
              தமிழ்
            </button>
          </div>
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
            {t('logout')}
          </button>
        </div>
      </aside>
    </>
  );
}
