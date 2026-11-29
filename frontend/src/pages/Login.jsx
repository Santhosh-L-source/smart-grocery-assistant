import { useState } from 'react';
import { useNavigate } from 'react-router-dom';
import { useAuth } from '../context/AuthContext';
import { useLanguage } from '../context/LanguageContext';
import api, { getApiBaseUrl } from '../services/api';

export default function Login() {
  const [employeeId, setEmployeeId] = useState('');
  const [loading, setLoading] = useState(false);
  const [error, setError] = useState('');
  const { login } = useAuth();
  const { lang, setLang, tr } = useLanguage();
  const navigate = useNavigate();

  const handleSubmit = async (e) => {
    e.preventDefault();
    const id = employeeId.trim();
    if (!id) {
      setError(tr('Please enter your Employee or Admin ID', 'உங்கள் பணியாளர் அல்லது நிர்வாகி ஐடியை உள்ளிடவும்'));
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
        <div className="flex justify-end mb-2">
          <div className="inline-flex items-center bg-slate-100 rounded-lg p-0.5 border border-slate-200">
            <button
              type="button"
              onClick={() => setLang('en')}
              className={`px-2.5 py-1 text-xs font-semibold rounded-md transition-colors ${
                lang === 'en' ? 'bg-emerald-600 text-white' : 'text-slate-600 hover:text-slate-900'
              }`}
            >
              English
            </button>
            <button
              type="button"
              onClick={() => setLang('ta')}
              className={`px-2.5 py-1 text-xs font-semibold rounded-md transition-colors ${
                lang === 'ta' ? 'bg-emerald-600 text-white' : 'text-slate-600 hover:text-slate-900'
              }`}
            >
              தமிழ்
            </button>
          </div>
        </div>
        <div className="text-center mb-6">
          <div className="inline-flex items-center justify-center w-14 h-14 bg-emerald-50 text-emerald-700 rounded-2xl mb-3 text-2xl font-bold border border-emerald-100">
            🛒
          </div>
          <h1 className="text-2xl font-bold text-slate-900">{tr('Smart Store', 'ஸ்மார்ட் ஸ்டோர்')}</h1>
          <p className="text-slate-500 text-sm mt-0.5">{tr('Employee & Admin Portal', 'பணியாளர் & நிர்வாகி தளம்')}</p>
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
              {tr('Employee or Admin ID', 'பணியாளர் அல்லது நிர்வாகி ஐடி')}
            </label>
            <input
              type="text"
              value={employeeId}
              onChange={(e) => setEmployeeId(e.target.value.trim())}
              placeholder={tr('e.g. 5780 or Admin@5780', 'எ.கா. 5780 அல்லது Admin@5780')}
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
            {loading ? tr('Signing In...', 'உள்நுழைகிறது...') : tr('Sign In', 'உள்நுழையவும்')}
          </button>
        </form>

        <div className="mt-6 pt-4 border-t border-slate-100 text-center">
          <p className="text-[11px] text-slate-400">
            {tr('Internal Store Access Only • Fixed Employee & Admin Accounts', 'கடை பணியாளர் அணுகல் மட்டும் • பணியாளர் & நிர்வாகி கணக்குகள்')}
          </p>
        </div>
      </div>
    </div>
  );
}
