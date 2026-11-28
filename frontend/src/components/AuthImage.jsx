import { useState, useEffect } from 'react';
import api from '../services/api';

// In-memory cache of fetched image blobs keyed by cacheKey -> { objectUrl, refCount }
const imageBlobCache = new Map();
const inflightRequests = new Map();

async function fetchImageBlobUrl(endpoint, cacheKey) {
  if (imageBlobCache.has(cacheKey)) {
    return imageBlobCache.get(cacheKey);
  }
  if (inflightRequests.has(cacheKey)) {
    return inflightRequests.get(cacheKey);
  }

  const promise = api
    .get(endpoint, { responseType: 'blob' })
    .then((res) => {
      const url = URL.createObjectURL(res.data);
      imageBlobCache.set(cacheKey, url);
      inflightRequests.delete(cacheKey);
      return url;
    })
    .catch((err) => {
      inflightRequests.delete(cacheKey);
      throw err;
    });

  inflightRequests.set(cacheKey, promise);
  return promise;
}

export function clearAuthImageCache(imageId) {
  if (!imageId) return;
  for (const size of ['thumb', 'full']) {
    const key = `img:${imageId}:${size}`;
    const url = imageBlobCache.get(key);
    if (url) {
      URL.revokeObjectURL(url);
      imageBlobCache.delete(key);
    }
  }
}

export default function AuthImage({
  imageId,
  productId,
  fallbackUrl,
  size = 'thumb',
  alt = 'Product',
  className = 'w-12 h-12 object-cover rounded-lg border border-slate-200 bg-white',
  placeholderClassName,
}) {
  const [src, setSrc] = useState(null);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState(false);

  useEffect(() => {
    let active = true;
    let createdFallbackUrl = null;

    const load = async () => {
      setLoading(true);
      setError(false);

      // 1. Prefer authenticated stored BYTEA endpoint by imageId
      if (imageId) {
        const key = `img:${imageId}:${size}`;
        try {
          const url = await fetchImageBlobUrl(`/images/${imageId}?size=${size}`, key);
          if (active) {
            setSrc(url);
            setLoading(false);
          }
          return;
        } catch {
          // Fall through to productId or fallbackUrl
        }
      }

      // 2. Try product primary image endpoint if productId provided
      if (productId) {
        const key = `prod:${productId}:${size}`;
        try {
          const url = await fetchImageBlobUrl(`/products/${productId}/primary-image?size=${size}`, key);
          if (active) {
            setSrc(url);
            setLoading(false);
          }
          return;
        } catch {
          // Fall through to legacy fallbackUrl
        }
      }

      // 3. Support legacy products.image_url as fallback
      if (fallbackUrl && typeof fallbackUrl === 'string' && fallbackUrl.trim()) {
        if (fallbackUrl.startsWith('data:') || fallbackUrl.startsWith('blob:')) {
          if (active) {
            setSrc(fallbackUrl);
            setLoading(false);
          }
          return;
        }
        try {
          const cleanPath = fallbackUrl.startsWith('/api/')
            ? fallbackUrl.substring(4)
            : fallbackUrl;
          const res = await api.get(cleanPath, { responseType: 'blob' });
          createdFallbackUrl = URL.createObjectURL(res.data);
          if (active) {
            setSrc(createdFallbackUrl);
            setLoading(false);
          }
          return;
        } catch {
          // Unavailable
        }
      }

      if (active) {
        setError(true);
        setLoading(false);
      }
    };

    load();

    return () => {
      active = false;
      if (createdFallbackUrl) {
        URL.revokeObjectURL(createdFallbackUrl);
      }
    };
  }, [imageId, productId, fallbackUrl, size]);

  if (loading) {
    return (
      <div
        className={`${placeholderClassName || className} animate-pulse bg-slate-200 flex-shrink-0`}
        aria-label={`Loading ${alt}`}
      />
    );
  }

  if (error || !src) {
    const initial = (alt && alt !== 'Product') ? alt.charAt(0).toUpperCase() : '?';
    const hue = alt ? [...alt].reduce((h, c) => (h * 31 + c.charCodeAt(0)) % 360, 0) : 200;
    return (
      <div
        className={`${placeholderClassName || className} flex items-center justify-center text-white font-bold flex-shrink-0`}
        style={{ backgroundColor: `hsl(${hue}, 45%, 55%)` }}
        aria-label={alt}
      >
        {initial}
      </div>
    );
  }

  return (
    <img
      src={src}
      alt={alt}
      onError={() => setError(true)}
      className={className}
    />
  );
}
