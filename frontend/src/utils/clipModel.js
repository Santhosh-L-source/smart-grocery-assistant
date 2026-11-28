import { AutoProcessor, CLIPVisionModelWithProjection, RawImage, env } from '@huggingface/transformers';

export const CLIP_MODEL_NAME = 'Xenova/clip-vit-base-patch32';

// Allow browser cache for downloaded ONNX weights without local public folder requirement
env.allowLocalModels = false;
env.useBrowserCache = true;

let modelPromise = null;
let loadedProcessor = null;
let loadedVisionModel = null;

export function isClipModelLoaded() {
  return Boolean(loadedProcessor && loadedVisionModel);
}

export async function loadClipModel(onStatus) {
  if (loadedProcessor && loadedVisionModel) {
    return { processor: loadedProcessor, visionModel: loadedVisionModel };
  }
  if (!modelPromise) {
    if (onStatus) onStatus('Loading model...');
    modelPromise = (async () => {
      const [processor, visionModel] = await Promise.all([
        AutoProcessor.from_pretrained(CLIP_MODEL_NAME),
        CLIPVisionModelWithProjection.from_pretrained(CLIP_MODEL_NAME),
      ]);
      loadedProcessor = processor;
      loadedVisionModel = visionModel;
      return { processor, visionModel };
    })().catch((err) => {
      modelPromise = null;
      throw err;
    });
  }
  return modelPromise;
}

export function l2Normalize(vec) {
  let sumSq = 0;
  for (let i = 0; i < vec.length; i++) {
    sumSq += vec[i] * vec[i];
  }
  const norm = Math.sqrt(sumSq) || 1;
  const out = new Array(vec.length);
  for (let i = 0; i < vec.length; i++) {
    out[i] = vec[i] / norm;
  }
  return out;
}

export async function computeClipEmbeddingFromCanvas(canvas, onStatus) {
  const { processor, visionModel } = await loadClipModel(onStatus);
  const dataUrl = canvas.toDataURL('image/jpeg', 0.9);
  const rawImg = await RawImage.fromURL(dataUrl);
  const inputs = await processor(rawImg);
  const { image_embeds } = await visionModel(inputs);
  const rawArr = Array.from(image_embeds.data);
  return l2Normalize(rawArr);
}

/**
 * Render an ImageBitmap / HTMLImageElement / HTMLVideoElement onto an offscreen canvas.
 */
export function drawSourceToCanvas(source, maxDim = 384) {
  const srcW = source.videoWidth || source.naturalWidth || source.width || 384;
  const srcH = source.videoHeight || source.naturalHeight || source.height || 384;
  const scale = Math.min(1, maxDim / Math.max(srcW, srcH));
  const w = Math.max(1, Math.round(srcW * scale));
  const h = Math.max(1, Math.round(srcH * scale));

  const canvas = document.createElement('canvas');
  canvas.width = w;
  canvas.height = h;
  const ctx = canvas.getContext('2d');
  ctx.drawImage(source, 0, 0, w, h);
  return canvas;
}

/**
 * Create augmented canvas variants for enrollment robustness:
 * original, dark, blur, rotate, zoom
 */
export function generateAugmentedCanvases(baseCanvas) {
  const w = baseCanvas.width;
  const h = baseCanvas.height;

  // 1. original
  const original = document.createElement('canvas');
  original.width = w;
  original.height = h;
  original.getContext('2d').drawImage(baseCanvas, 0, 0);

  // 2. dark (brightness 55%)
  const dark = document.createElement('canvas');
  dark.width = w;
  dark.height = h;
  const dCtx = dark.getContext('2d');
  dCtx.filter = 'brightness(0.55) contrast(0.95)';
  dCtx.drawImage(baseCanvas, 0, 0);

  // 3. blur (slight motion/focus blur)
  const blur = document.createElement('canvas');
  blur.width = w;
  blur.height = h;
  const bCtx = blur.getContext('2d');
  bCtx.filter = 'blur(2px)';
  bCtx.drawImage(baseCanvas, 0, 0);

  // 4. rotate (12 degrees)
  const rotate = document.createElement('canvas');
  rotate.width = w;
  rotate.height = h;
  const rCtx = rotate.getContext('2d');
  rCtx.translate(w / 2, h / 2);
  rCtx.rotate((12 * Math.PI) / 180);
  rCtx.drawImage(baseCanvas, -w / 2, -h / 2);

  // 5. zoom (center 75% crop scaled up)
  const zoom = document.createElement('canvas');
  zoom.width = w;
  zoom.height = h;
  const zCtx = zoom.getContext('2d');
  const cropW = w * 0.75;
  const cropH = h * 0.75;
  zCtx.drawImage(baseCanvas, (w - cropW) / 2, (h - cropH) / 2, cropW, cropH, 0, 0, w, h);

  return [
    { variant: 'original', canvas: original },
    { variant: 'dark', canvas: dark },
    { variant: 'blur', canvas: blur },
    { variant: 'rotate', canvas: rotate },
    { variant: 'zoom', canvas: zoom },
  ];
}

/**
 * Compute mean luminance (0..255) and Laplacian variance (sharpness) on a small sampled canvas.
 */
export function analyzeFrameQuality(videoEl) {
  const sampleW = 160;
  const sampleH = 120;
  const canvas = document.createElement('canvas');
  canvas.width = sampleW;
  canvas.height = sampleH;
  const ctx = canvas.getContext('2d', { willReadFrequently: true });
  ctx.drawImage(videoEl, 0, 0, sampleW, sampleH);

  const imgData = ctx.getImageData(0, 0, sampleW, sampleH).data;
  const gray = new Float32Array(sampleW * sampleH);
  let lumSum = 0;

  for (let i = 0, p = 0; i < imgData.length; i += 4, p++) {
    const lum = 0.299 * imgData[i] + 0.587 * imgData[i + 1] + 0.114 * imgData[i + 2];
    gray[p] = lum;
    lumSum += lum;
  }

  const meanLuminance = lumSum / gray.length;

  // Laplacian 3x3 kernel: [0, 1, 0; 1, -4, 1; 0, 1, 0]
  let lapSum = 0;
  let lapSqSum = 0;
  let count = 0;

  for (let y = 1; y < sampleH - 1; y++) {
    for (let x = 1; x < sampleW - 1; x++) {
      const idx = y * sampleW + x;
      const lap =
        gray[idx - sampleW] +
        gray[idx - 1] -
        4 * gray[idx] +
        gray[idx + 1] +
        gray[idx + sampleW];
      lapSum += lap;
      lapSqSum += lap * lap;
      count++;
    }
  }

  const meanLap = count > 0 ? lapSum / count : 0;
  const laplacianVariance = count > 0 ? lapSqSum / count - meanLap * meanLap : 0;

  return { meanLuminance, laplacianVariance };
}

/**
 * Apply simple contrast stretching (auto-contrast) on a canvas for dark/dull frames.
 */
export function applyAutoContrast(sourceCanvas) {
  const w = sourceCanvas.width;
  const h = sourceCanvas.height;
  const out = document.createElement('canvas');
  out.width = w;
  out.height = h;
  const ctx = out.getContext('2d', { willReadFrequently: true });
  ctx.drawImage(sourceCanvas, 0, 0);

  const imageData = ctx.getImageData(0, 0, w, h);
  const data = imageData.data;

  let minLum = 255;
  let maxLum = 0;
  for (let i = 0; i < data.length; i += 4) {
    const lum = 0.299 * data[i] + 0.587 * data[i + 1] + 0.114 * data[i + 2];
    if (lum < minLum) minLum = lum;
    if (lum > maxLum) maxLum = lum;
  }

  const range = maxLum - minLum;
  if (range > 10 && range < 235) {
    const scale = 255 / range;
    for (let i = 0; i < data.length; i += 4) {
      data[i] = Math.min(255, Math.max(0, Math.round((data[i] - minLum) * scale)));
      data[i + 1] = Math.min(255, Math.max(0, Math.round((data[i + 1] - minLum) * scale)));
      data[i + 2] = Math.min(255, Math.max(0, Math.round((data[i + 2] - minLum) * scale)));
    }
    ctx.putImageData(imageData, 0, 0);
  }

  return out;
}
