/**
 * Image helper utilities for Smart Store:
 * 1. Image compression (converts file or video frame to lightweight JPEG data URL)
 * 2. Visual signature extraction (downscaled color profile)
 * 3. Client-side visual product matching
 */

// Compress an image File or Video/Canvas to a lightweight JPEG data URL
export const compressImage = (source, maxWidth = 360, maxHeight = 360, quality = 0.78) => {
  return new Promise((resolve, reject) => {
    if (source instanceof HTMLVideoElement || source instanceof HTMLCanvasElement) {
      const canvas = document.createElement('canvas');
      const width = source.videoWidth || source.width || 360;
      const height = source.videoHeight || source.height || 360;

      let targetW = width;
      let targetH = height;
      if (targetW > maxWidth || targetH > maxHeight) {
        if (targetW > targetH) {
          targetH = Math.round((targetH * maxWidth) / targetW);
          targetW = maxWidth;
        } else {
          targetW = Math.round((targetW * maxHeight) / targetH);
          targetH = maxHeight;
        }
      }

      canvas.width = targetW;
      canvas.height = targetH;
      const ctx = canvas.getContext('2d');
      ctx.drawImage(source, 0, 0, targetW, targetH);
      resolve(canvas.toDataURL('image/jpeg', quality));
      return;
    }

    if (source instanceof File || source instanceof Blob) {
      const reader = new FileReader();
      reader.onload = (e) => {
        const img = new Image();
        img.onload = () => {
          let width = img.width;
          let height = img.height;
          if (width > maxWidth || height > maxHeight) {
            if (width > height) {
              height = Math.round((height * maxWidth) / width);
              width = maxWidth;
            } else {
              width = Math.round((width * maxHeight) / height);
              height = maxHeight;
            }
          }
          const canvas = document.createElement('canvas');
          canvas.width = width;
          canvas.height = height;
          const ctx = canvas.getContext('2d');
          ctx.drawImage(img, 0, 0, width, height);
          resolve(canvas.toDataURL('image/jpeg', quality));
        };
        img.onerror = reject;
        img.src = e.target.result;
      };
      reader.onerror = reject;
      reader.readAsDataURL(source);
      return;
    }

    // Already a string URL or data URL
    resolve(source);
  });
};

// Compute a 16x16 RGB color & luminance fingerprint for an image
export const getImageFingerprint = (imageSrc) => {
  return new Promise((resolve) => {
    if (!imageSrc) {
      resolve(null);
      return;
    }
    const img = new Image();
    img.crossOrigin = 'Anonymous';
    img.onload = () => {
      try {
        const canvas = document.createElement('canvas');
        canvas.width = 16;
        canvas.height = 16;
        const ctx = canvas.getContext('2d');
        ctx.drawImage(img, 0, 0, 16, 16);
        const data = ctx.getImageData(0, 0, 16, 16).data;
        const fingerprint = new Float32Array(16 * 16 * 3);
        let j = 0;
        for (let i = 0; i < data.length; i += 4) {
          fingerprint[j++] = data[i];     // R
          fingerprint[j++] = data[i + 1]; // G
          fingerprint[j++] = data[i + 2]; // B
        }
        resolve(fingerprint);
      } catch {
        resolve(null);
      }
    };
    img.onerror = () => resolve(null);
    img.src = imageSrc;
  });
};

// Compare two fingerprints and return a similarity score between 0.0 and 1.0 (1.0 = identical)
export const compareFingerprints = (fpA, fpB) => {
  if (!fpA || !fpB || fpA.length !== fpB.length) return 0;
  let diffSum = 0;
  const maxPossibleDiff = fpA.length * 255;
  for (let i = 0; i < fpA.length; i++) {
    diffSum += Math.abs(fpA[i] - fpB[i]);
  }
  const similarity = 1.0 - (diffSum / maxPossibleDiff);
  return Math.max(0, Math.min(1, similarity));
};

// Match a captured frame against a list of products that have images
export const findBestImageMatch = async (capturedDataUrl, products) => {
  if (!capturedDataUrl || !products || products.length === 0) return null;
  const capturedFp = await getImageFingerprint(capturedDataUrl);
  if (!capturedFp) return null;

  const productsWithImages = products.filter(p => p.imageUrl && p.active !== false);
  if (productsWithImages.length === 0) return null;

  let bestProduct = null;
  let bestScore = -1;

  for (const product of productsWithImages) {
    const prodFp = await getImageFingerprint(product.imageUrl);
    if (prodFp) {
      const score = compareFingerprints(capturedFp, prodFp);
      if (score > bestScore) {
        bestScore = score;
        bestProduct = product;
      }
    }
  }

  return {
    product: bestProduct,
    score: bestScore,
    confidencePercent: Math.round(bestScore * 100),
  };
};
