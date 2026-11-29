import axios from 'axios';

export const isMobileApp = () => {
  if (typeof window === 'undefined') return false;
  if (window.Capacitor?.isNativePlatform?.() || window.Capacitor?.getPlatform?.() === 'android') {
    return true;
  }
  return (
    window.location.protocol === 'capacitor:' ||
    window.location.origin === 'http://localhost' ||
    window.location.origin === 'https://localhost' ||
    (window.location.hostname === 'localhost' &&
      (!window.location.port || window.location.port === '' || window.location.port === '80'))
  );
};

export const DEFAULT_CLOUD_API_URL = 'https://smart-store-app-wdrz.onrender.com/api';

export const getApiBaseUrl = () => {
  const savedUrl = localStorage.getItem('smart_store_api_url');
  if (savedUrl && savedUrl.trim()) {
    // Automatically clear legacy local USB/Wi-Fi IPs in favor of deployed Render cloud URL
    if (savedUrl.includes('10.13.29.221') || savedUrl.includes('127.0.0.1') || savedUrl.includes('localhost:8080')) {
      localStorage.removeItem('smart_store_api_url');
    } else {
      let url = savedUrl.trim().replace(/\/$/, '');
      if (!url.endsWith('/api')) {
        url += '/api';
      }
      return url;
    }
  }

  if (import.meta.env.VITE_API_BASE_URL && import.meta.env.VITE_API_BASE_URL !== '/api') {
    return import.meta.env.VITE_API_BASE_URL.replace(/\/$/, '');
  }

  if (isMobileApp() || (typeof window !== 'undefined' && window.location.hostname.endsWith('.vercel.app'))) {
    return DEFAULT_CLOUD_API_URL;
  }

  return '/api';
};

export const setApiBaseUrl = (newUrl) => {
  if (newUrl && newUrl.trim()) {
    let url = newUrl.trim().replace(/\/$/, '');
    localStorage.setItem('smart_store_api_url', url);
  } else {
    localStorage.removeItem('smart_store_api_url');
  }
};

const api = axios.create({
  headers: {
    'Content-Type': 'application/json',
  },
  timeout: 45000,
});

api.interceptors.request.use((config) => {
  if (config.url && (config.url.startsWith('http://') || config.url.startsWith('https://'))) {
    config.baseURL = '';
  } else {
    const base = getApiBaseUrl().replace(/\/$/, '');
    if (base.startsWith('http://') || base.startsWith('https://')) {
      let path = config.url || '';
      if (path.startsWith('/api/')) {
        path = path.substring(4);
      } else if (path === '/api') {
        path = '';
      }
      if (!path.startsWith('/') && path.length > 0) {
        path = '/' + path;
      }
      config.baseURL = '';
      config.url = base + path;
    } else {
      config.baseURL = base;
    }
  }

  const token = localStorage.getItem('token');
  if (token) {
    config.headers.Authorization = `Bearer ${token}`;
  }
  return config;
});

api.interceptors.response.use(
  (response) => response,
  (error) => {
    if (error.response?.status === 401) {
      const isAuthEndpoint = error.config?.url?.includes('/auth/login');
      if (!isAuthEndpoint) {
        localStorage.removeItem('token');
        window.location.href = '/login';
      }
    }
    return Promise.reject(error);
  }
);

export default api;
