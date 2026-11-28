import { useState } from 'react';
import { useNavigate } from 'react-router-dom';
import { useAuth } from '../context/AuthContext';
import api, { getApiBaseUrl, setApiBaseUrl } from '../services/api';

export default function Login() {
  const [employeeId, setEmployeeId] = useState('');
  const [loading, setLoading] = useState(false);
  const [error, setError] = useState('');
  const [showServerConfig, setShowServerConfig] = useState(false);
  const [currentBase, setCurrentBase] = useState(getApiBaseUrl());
  const [serverUrl, setServerUrl] = useState(getApiBaseUrl().replace(/\/api$/, ''));
  const { login } = useAuth();
  const navigate = useNavigate();

  const handleSaveServer = (e) => {
    e.preventDefault();
    setApiBaseUrl(serverUrl);
    setCurrentBase(getApiBaseUrl());
    setShowServerConfig(false);
    setError('');
  };

  const handleResetServer = () => {
    setApiBaseUrl('');
    const base = getApiBaseUrl();
    setCurrentBase(base);
    setServerUrl(base.replace(/\/api$/, ''));
    setShowServerConfig(false);
    setError('');
  };

  const handleSubmit = async (e) => {
    e.preventDefault();
    const id = employeeId.trim();
    if (!id) {
      setError('Please enter your Employee or Admin ID');
      return;
    }

    setLoading(true);
    setError('');

    try {
      const res = await api.post('/auth/login', { employeeId: id });
      login(res.data.data);
      if (res.data.data.role === 'ADMIN') {
        navigate('/admin');
      } else {
        navigate('/scan');
      }
    } catch (err) {
      if (!err.response) {
        setError(`Unable to connect to server at ${getApiBaseUrl()}. Please check your internet connection.`);
      } else {
        const data = err.response?.data;
        let msg = data?.message || 'Authentication failed. Please check your ID.';
        if (data?.data && typeof data.data === 'object') {
          const details = Object.values(data.data).filter(Boolean);
          if (details.length > 0) {
            msg = details.join('. ');
          }
        }
        setError(msg);
      }
    } finally {
      setLoading(false);
    }
  };

  return (
    <div className="min-h-screen bg-slate-50 flex items-center justify-center p-4">
      <div className="bg-white rounded-xl shadow-md p-6 sm:p-8 w-full max-w-md border border-slate-200">
        <div className="text-center mb-6">
          <div className="inline-flex items-center justify-center w-14 h-14 bg-emerald-50 text-emerald-700 rounded-2xl mb-3 text-2xl font-bold border border-emerald-100">
            🛒
          </div>
          <h1 className="text-2xl font-bold text-slate-900">Smart Store</h1>
          <p className="text-slate-500 text-sm mt-0.5">Employee &amp; Admin Portal</p>
        </div>

        {error && (
          <div className="mb-5 p-3.5 bg-red-50 border border-red-200 text-red-700 rounded-lg text-xs leading-relaxed">
            <div className="flex items-start gap-2">
              <span className="text-base leading-none">⚠️</span>
              <span>{error}</span>
            </div>
          </div>
        )}

        <form onSubmit={handleSubmit} className="space-y-4">
          <div>
            <label className="block text-xs font-bold text-slate-700 uppercase tracking-wider mb-1.5">
              Employee or Admin ID
            </label>
            <input
              type="text"
              value={employeeId}
              onChange={(e) => setEmployeeId(e.target.value.trim())}
              placeholder="e.g. 5780 or Admin@5780"
              className="w-full px-3.5 py-2.5 border border-slate-300 rounded-lg text-base text-center font-mono outline-none focus:ring-2 focus:ring-emerald-500 focus:border-emerald-500 transition-all"
              required
              autoFocus
            />
          </div>

          <button
            type="submit"
            disabled={loading}
            className="w-full bg-emerald-600 hover:bg-emerald-700 text-white py-2.5 rounded-lg transition-colors text-sm font-semibold shadow-sm disabled:opacity-50 mt-2"
          >
            {loading ? 'Signing In...' : 'Sign In'}
          </button>
        </form>

        <div className="mt-6 pt-4 border-t border-slate-100 text-center space-y-2">
          <p className="text-[11px] text-slate-400">
            Internal Store Access Only &bull; Fixed Employee &amp; Admin Accounts
          </p>

          <div>
            <button
              type="button"
              onClick={() => setShowServerConfig(!showServerConfig)}
              className="text-[11px] text-slate-400 hover:text-slate-600 underline font-mono"
            >
              ⚙️ Server Endpoint: {currentBase}
            </button>
          </div>

          {showServerConfig && (
            <div className="p-3 bg-slate-50 border border-slate-200 rounded-lg text-left mt-2 space-y-2">
              <label className="block text-xs font-semibold text-slate-700">
                Backend URL:
              </label>
              <input
                type="text"
                value={serverUrl}
                onChange={(e) => setServerUrl(e.target.value)}
                placeholder="https://smart-store-app-wdrz.onrender.com"
                className="w-full px-2.5 py-1.5 border border-slate-300 rounded text-xs font-mono outline-none focus:ring-1 focus:ring-emerald-500"
              />
              <div className="flex gap-2">
                <button
                  type="button"
                  onClick={handleSaveServer}
                  className="bg-emerald-600 hover:bg-emerald-700 text-white px-3 py-1 rounded text-xs font-semibold"
                >
                  Save URL
                </button>
                <button
                  type="button"
                  onClick={handleResetServer}
                  className="border border-slate-300 text-slate-600 px-3 py-1 rounded text-xs"
                >
                  Reset Default
                </button>
              </div>
            </div>
          )}
        </div>
      </div>
    </div>
  );
}
