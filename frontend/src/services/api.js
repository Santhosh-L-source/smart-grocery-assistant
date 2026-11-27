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

export const USB_API_URL = 'http://127.0.0.1:8080/api';
export const WIFI_API_URL = 'http://10.13.29.221:8080/api';

export const getApiBaseUrl = () => {
  const savedUrl = localStorage.getItem('smart_store_api_url');
  if (savedUrl && savedUrl.trim()) {
    let url = savedUrl.trim().replace(/\/$/, '');
    if (!url.endsWith('/api')) {
      url += '/api';
    }
    return url;
  }

  // In mobile Android APK, default to USB / localhost:8080
  if (isMobileApp()) {
    return USB_API_URL;
  }

  if (import.meta.env.VITE_API_BASE_URL && import.meta.env.VITE_API_BASE_URL !== '/api') {
    return import.meta.env.VITE_API_BASE_URL.replace(/\/$/, '');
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

export const switchToUsbMode = () => {
  setApiBaseUrl('http://127.0.0.1:8080');
  return USB_API_URL;
};

export const switchToWifiMode = () => {
  setApiBaseUrl('http://10.13.29.221:8080');
  return WIFI_API_URL;
};

const api = axios.create({
  headers: {
    'Content-Type': 'application/json',
  },
  timeout: 20000,
});

api.interceptors.request.use((config) => {
  // If URL is already absolute (e.g. from auto-retry), do not prepend base again!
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
  async (error) => {
    if (error.response?.status === 401) {
      const isAuthEndpoint = error.config?.url?.includes('/auth/login');
      if (!isAuthEndpoint) {
        localStorage.removeItem('token');
        window.location.href = '/login';
      }
      return Promise.reject(error);
    }

    // Auto-failover on connection timeout or unreachable host in mobile app
    const originalConfig = error.config;
    if (!error.response && originalConfig && !originalConfig._retry && isMobileApp()) {
      originalConfig._retry = true;
      const currentUrl = getApiBaseUrl();

      let targetHost = null;
      if (currentUrl.includes('10.13.29.221')) {
        targetHost = 'http://127.0.0.1:8080';
      } else if (currentUrl.includes('127.0.0.1') || currentUrl.includes('localhost')) {
        targetHost = 'http://10.13.29.221:8080';
      }

      if (targetHost) {
        try {
          setApiBaseUrl(targetHost);
          // Correctly rewrite the absolute URL
          let url = originalConfig.url || '';
          if (url.startsWith('http://') || url.startsWith('https://')) {
            url = url.replace(/^https?:\/\/[^/]+/, targetHost);
          } else {
            url = targetHost + (url.startsWith('/') ? url : '/' + url);
          }
          originalConfig.url = url;
          originalConfig.baseURL = '';
          return await api(originalConfig);
        } catch (retryErr) {
          return Promise.reject(retryErr);
        }
      }
    }

    return Promise.reject(error);
  }
);

export default api;
