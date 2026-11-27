import { useState } from 'react';
import { useNavigate } from 'react-router-dom';
import { useAuth } from '../context/AuthContext';
import api, { getApiBaseUrl, setApiBaseUrl, switchToUsbMode, switchToWifiMode } from '../services/api';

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
  };

  const handleSelectUsb = () => {
    switchToUsbMode();
    setCurrentBase(getApiBaseUrl());
    setServerUrl('http://localhost:8080');
    setError('');
  };

  const handleSelectWifi = () => {
    switchToWifiMode();
    setCurrentBase(getApiBaseUrl());
    setServerUrl('http://10.13.29.221:8080');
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
        navigate('/billing');
      }
    } catch (err) {
      if (!err.response) {
        setError(`Unable to connect to server at ${getApiBaseUrl()}. Please select USB Cable or Wi-Fi mode below.`);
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

  const isUsbActive = currentBase.includes('localhost') || currentBase.includes('127.0.0.1');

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

        {/* Quick Connection Switcher */}
        <div className="mb-5 bg-slate-100/80 p-1.5 rounded-lg flex gap-1.5 border border-slate-200/60">
          <button
            type="button"
            onClick={handleSelectUsb}
            className={`flex-1 py-1.5 px-2 rounded-md text-xs font-semibold flex items-center justify-center gap-1.5 transition-all ${
              isUsbActive
                ? 'bg-white text-emerald-700 shadow-sm border border-emerald-200'
                : 'text-slate-600 hover:text-slate-900'
            }`}
          >
            <span>🔌</span>
            <span>USB Cable</span>
          </button>
          <button
            type="button"
            onClick={handleSelectWifi}
            className={`flex-1 py-1.5 px-2 rounded-md text-xs font-semibold flex items-center justify-center gap-1.5 transition-all ${
              !isUsbActive
                ? 'bg-white text-emerald-700 shadow-sm border border-emerald-200'
                : 'text-slate-600 hover:text-slate-900'
            }`}
          >
            <span>📶</span>
            <span>Wi-Fi (LAN)</span>
          </button>
        </div>

        {error && (
          <div className="mb-5 p-3.5 bg-red-50 border border-red-200 text-red-700 rounded-lg text-xs leading-relaxed space-y-2">
            <div className="flex items-start gap-2">
              <span className="text-base leading-none">⚠️</span>
              <span>{error}</span>
            </div>
            <div className="flex gap-2 pt-1 border-t border-red-200/60">
              <button
                type="button"
                onClick={handleSelectUsb}
                className="flex-1 py-1 px-2 bg-red-100 hover:bg-red-200 text-red-800 rounded text-[11px] font-bold text-center"
              >
                Switch to USB Mode
              </button>
              <button
                type="button"
                onClick={handleSelectWifi}
                className="flex-1 py-1 px-2 bg-red-100 hover:bg-red-200 text-red-800 rounded text-[11px] font-bold text-center"
              >
                Switch to Wi-Fi Mode
              </button>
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
              placeholder="e.g. 5780 or admin"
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
                Custom Backend URL:
              </label>
              <input
                type="text"
                value={serverUrl}
                onChange={(e) => setServerUrl(e.target.value)}
                placeholder="http://10.13.29.221:8080"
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
                  onClick={() => {
                    handleSelectUsb();
                    setShowServerConfig(false);
                  }}
                  className="border border-slate-300 text-slate-600 px-3 py-1 rounded text-xs"
                >
                  Reset (USB)
                </button>
              </div>
            </div>
          )}
        </div>
      </div>
    </div>
  );
}
