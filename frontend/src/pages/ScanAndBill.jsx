import { useState, useEffect, useRef } from 'react';
import Tesseract from 'tesseract.js';
import api from '../services/api';
import AuthImage from '../components/AuthImage';
import VoiceProductFinder from '../components/VoiceProductFinder';
import { useLanguage } from '../context/LanguageContext';
import {
  CLIP_MODEL_NAME,
  loadClipModel,
  isClipModelLoaded,
  computeClipEmbeddingFromCanvas,
  drawSourceToCanvas,
  generateAugmentedCanvases,
  analyzeFrameQuality,
  applyAutoContrast,
} from '../utils/clipModel';

export default function ScanAndBill() {
  const { tr, productName, productSecondaryName } = useLanguage();
  // Camera & Live Quality Hints
  const [cameraActive, setCameraActive] = useState(false);
  const [cameraError, setCameraError] = useState('');
  const [torchSupported, setTorchSupported] = useState(false);
  const [torchOn, setTorchOn] = useState(false);
  const [liveHint, setLiveHint] = useState('');

  // CLIP Model State
  const [modelStatus, setModelStatus] = useState(isClipModelLoaded() ? 'Model ready' : 'Loading model...');
  const [scanning, setScanning] = useState(false);
  const [ocrStatus, setOcrStatus] = useState('');

  // Recognition Result & Correction State
  const [matchResponse, setMatchResponse] = useState(null);
  const [rejectedMode, setRejectedMode] = useState(false);
  const [lastBestCanvasUrl, setLastBestCanvasUrl] = useState(null);
  const [lastSelectedForCorrection, setLastSelectedForCorrection] = useState(null);
  const [correctionSaving, setCorrectionSaving] = useState(false);
  const [correctionMsg, setCorrectionMsg] = useState('');

  // Fallback Search & Voice (auto-expanded on camera denied/missing or NONE tier)
  const [showFallbacks, setShowFallbacks] = useState(false);
  const [showVoiceSearch, setShowVoiceSearch] = useState(false);
  const [searchQuery, setSearchQuery] = useState('');
  const [searchResults, setSearchResults] = useState([]);
  const [searching, setSearching] = useState(false);

  // Cart State
  const [cart, setCart] = useState([]);
  const [discount, setDiscount] = useState('');
  const [submittingSale, setSubmittingSale] = useState(false);
  const [completedSale, setCompletedSale] = useState(null);
  const [notification, setNotification] = useState('');
  const [error, setError] = useState('');

  const videoRef = useRef(null);
  const streamRef = useRef(null);
  const qualityTimerRef = useRef(null);
  const stableFramesRef = useRef(0);
  const ocrWorkerRef = useRef(null);

  // Load CLIP model & Tesseract OCR worker once on mount, and start camera automatically
  useEffect(() => {
    let mounted = true;
    loadClipModel((msg) => {
      if (mounted) setModelStatus(msg);
    })
      .then(() => {
        if (mounted) setModelStatus('Model ready');
      })
      .catch(() => {
        if (mounted) setModelStatus('Model load failed (check network)');
      });

    Tesseract.createWorker('eng')
      .then((worker) => {
        if (mounted) {
          ocrWorkerRef.current = worker;
        } else {
          worker.terminate();
        }
      })
      .catch(() => {});

    startCamera();

    return () => {
      mounted = false;
      stopCamera();
      if (ocrWorkerRef.current) {
        ocrWorkerRef.current.terminate().catch(() => {});
        ocrWorkerRef.current = null;
      }
    };
  }, []);

  const startCamera = async () => {
    setCameraError('');
    try {
      if (!navigator.mediaDevices || !navigator.mediaDevices.getUserMedia) {
        throw new Error('Camera API unavailable');
      }
      const stream = await navigator.mediaDevices.getUserMedia({
        video: {
          facingMode: 'environment',
          width: { ideal: 1280 },
          height: { ideal: 720 },
        },
      });
      streamRef.current = stream;
      setCameraActive(true);

      const track = stream.getVideoTracks()[0];
      if (track) {
        const caps = track.getCapabilities ? track.getCapabilities() : {};
        setTorchSupported(Boolean(caps.torch));
        // Try continuous focus where supported
        if (caps.focusMode && caps.focusMode.includes('continuous')) {
          try {
            await track.applyConstraints({ advanced: [{ focusMode: 'continuous' }] });
          } catch {}
        }
      }

      if (videoRef.current) {
        videoRef.current.srcObject = stream;
        await videoRef.current.play();
      }

      // Sample ~100ms for blur (Laplacian variance) & brightness (mean luminance)
      if (qualityTimerRef.current) clearInterval(qualityTimerRef.current);
      qualityTimerRef.current = setInterval(() => {
        if (!videoRef.current || videoRef.current.readyState < 2) return;
        try {
          const { meanLuminance, laplacianVariance } = analyzeFrameQuality(videoRef.current);
          if (meanLuminance < 45) {
            setLiveHint('Too dark - turn on torch');
            stableFramesRef.current = 0;
          } else if (laplacianVariance < 40) {
            setLiveHint('Hold steady');
            stableFramesRef.current = 0;
          } else if (laplacianVariance < 80) {
            setLiveHint('Move closer');
            stableFramesRef.current = 0;
          } else {
            setLiveHint('Ready to scan');
            stableFramesRef.current += 1;
          }
        } catch {}
      }, 100);
    } catch {
      setCameraActive(false);
      setCameraError('Camera access denied or missing. Use Search by name or Voice search below.');
      setShowFallbacks(true);
    }
  };

  const stopCamera = () => {
    if (qualityTimerRef.current) {
      clearInterval(qualityTimerRef.current);
      qualityTimerRef.current = null;
    }
    if (streamRef.current) {
      streamRef.current.getTracks().forEach((t) => t.stop());
      streamRef.current = null;
    }
    setCameraActive(false);
    setTorchOn(false);
  };

  const toggleTorch = async () => {
    const track = streamRef.current?.getVideoTracks()?.[0];
    if (!track) return;
    try {
      const next = !torchOn;
      await track.applyConstraints({ advanced: [{ torch: next }] });
      setTorchOn(next);
    } catch {}
  };

  const handleTapToFocus = async (e) => {
    const track = streamRef.current?.getVideoTracks()?.[0];
    if (!track || !track.getCapabilities) return;
    try {
      const caps = track.getCapabilities();
      const rect = e.currentTarget.getBoundingClientRect();
      const x = (e.clientX - rect.left) / rect.width;
      const y = (e.clientY - rect.top) / rect.height;
      if (caps.focusMode && caps.focusMode.includes('single-shot')) {
        await track.applyConstraints({
          advanced: [{ focusMode: 'single-shot', pointsOfInterest: [{ x, y }] }],
        });
      }
    } catch {}
  };

  const handleScan = async () => {
    if (!videoRef.current || videoRef.current.readyState < 2) {
      setError('Camera feed is not ready yet.');
      return;
    }

    setError('');
    setCorrectionMsg('');
    setRejectedMode(false);
    setLastSelectedForCorrection(null);
    setScanning(true);
    setMatchResponse(null);
    setOcrStatus('Scanning frames...');

    try {
      // 1. Collect ~12 frames over ~1 second
      const collected = [];
      for (let i = 0; i < 12; i++) {
        const { meanLuminance, laplacianVariance } = analyzeFrameQuality(videoRef.current);
        const canvas = drawSourceToCanvas(videoRef.current, 384);
        collected.push({ canvas, meanLuminance, laplacianVariance });
        if (i < 11) {
          await new Promise((r) => setTimeout(r, 85));
        }
      }

      // 2. Reject excessively dark (< 25) and blurry frames, keep best 3..5 frames
      const acceptable = collected
        .filter((f) => f.meanLuminance >= 25)
        .sort((a, b) => b.laplacianVariance - a.laplacianVariance);

      const selected = (acceptable.length >= 3 ? acceptable : collected.sort((a, b) => b.laplacianVariance - a.laplacianVariance)).slice(0, 5);
      const sharpest = selected[0];
      setLastBestCanvasUrl(sharpest.canvas.toDataURL('image/jpeg', 0.9));

      // 3. Apply auto-contrast & compute CLIP embeddings
      const frameVectors = [];
      for (const item of selected) {
        const enhanced = applyAutoContrast(item.canvas);
        const vec = await computeClipEmbeddingFromCanvas(enhanced, (msg) => setModelStatus(msg));
        frameVectors.push(vec);
      }

      // 4. Start Tesseract OCR on sharpest frame using preloaded worker (non-blocking)
      setOcrStatus('Reading label text (OCR)...');
      const ocrPromise = (ocrWorkerRef.current
        ? ocrWorkerRef.current.recognize(sharpest.canvas)
        : Tesseract.recognize(sharpest.canvas, 'eng')
      )
        .then((res) => res?.data?.text || '')
        .catch(() => '');

      const ocrText = await Promise.race([
        ocrPromise,
        new Promise((resolve) => setTimeout(() => resolve(''), 3500)),
      ]);
      setOcrStatus(ocrText ? `OCR: "${ocrText.trim().slice(0, 40)}"` : '');

      // 5. Send embeddings + OCR text to backend
      const res = await api.post('/recognition/match', {
        model: CLIP_MODEL_NAME,
        frames: frameVectors,
        ocrText: ocrText || null,
      });

      const result = res.data.data;
      setMatchResponse(result);

      if (result.tier === 'NONE') {
        setShowFallbacks(true);
      }
    } catch (err) {
      setError(err.response?.data?.message || err.message || 'Recognition failed.');
    } finally {
      setScanning(false);
    }
  };

  // Manual Search
  const handleManualSearch = async (e) => {
    e.preventDefault();
    const q = searchQuery.trim();
    if (!q) return;
    setSearching(true);
    setError('');
    try {
      const res = await api.get(`/products/search?q=${encodeURIComponent(q)}&page=0&size=10`);
      setSearchResults(res.data?.data?.content || []);
    } catch {
      setSearchResults([]);
    } finally {
      setSearching(false);
    }
  };

  // Explicit staff tap to add product to cart
  const addToCart = (product) => {
    const productId = product.id;
    const price = Number(product.price ?? product.sellingPrice ?? 0);
    const stock = Number(product.stock ?? product.stockQuantity ?? 0);
    const primaryImageId = product.primaryImageId ?? null;
    const imageUrl = product.imageUrl ?? null;

    setCart((prev) => {
      const existing = prev.find((item) => item.productId === productId);
      if (existing) {
        return prev.map((item) =>
          item.productId === productId ? { ...item, quantity: item.quantity + 1 } : item
        );
      }
      return [
        ...prev,
        {
          productId,
          name: product.name,
          nameTa: product.nameTa,
          unit: product.unit,
          price,
          stock,
          primaryImageId,
          imageUrl,
          quantity: 1,
        },
      ];
    });

    if (rejectedMode) {
      setLastSelectedForCorrection(product);
    }

    setNotification(`Added "${product.name}" to bill`);
    setTimeout(() => setNotification(''), 3000);
  };

  const handleSaveCorrection = async () => {
    if (!lastSelectedForCorrection || !lastBestCanvasUrl) return;
    setCorrectionSaving(true);
    setCorrectionMsg('');
    try {
      const img = new Image();
      img.src = lastBestCanvasUrl;
      await new Promise((res, rej) => {
        img.onload = res;
        img.onerror = rej;
      });
      const baseCanvas = drawSourceToCanvas(img, 384);
      const variants = generateAugmentedCanvases(baseCanvas);
      const embeddings = [];
      for (const v of variants) {
        const vec = await computeClipEmbeddingFromCanvas(v.canvas);
        embeddings.push({ variant: v.variant, vector: vec });
      }

      await api.post('/recognition/corrections', {
        productId: lastSelectedForCorrection.id,
        image: lastBestCanvasUrl,
        model: CLIP_MODEL_NAME,
        embeddings,
      });

      setCorrectionMsg(`Saved photo correction for "${lastSelectedForCorrection.name}" (pending Admin approval).`);
      setLastSelectedForCorrection(null);
      setRejectedMode(false);
    } catch (err) {
      setError(err.response?.data?.message || 'Failed to save photo correction.');
    } finally {
      setCorrectionSaving(false);
    }
  };

  const updateQty = (productId, delta) => {
    setCart((prev) =>
      prev.map((item) =>
        item.productId === productId
          ? { ...item, quantity: Math.max(1, item.quantity + delta) }
          : item
      )
    );
  };

  const removeFromCart = (productId) => {
    setCart((prev) => prev.filter((item) => item.productId !== productId));
  };

  const subtotal = cart.reduce((sum, item) => sum + item.price * item.quantity, 0);
  const discountVal = Number(discount) || 0;
  const total = Math.max(0, subtotal - discountVal);

  const handleCompleteSale = async () => {
    if (cart.length === 0) return;
    setSubmittingSale(true);
    setError('');
    try {
      const res = await api.post('/sales', {
        items: cart.map((i) => ({ productId: i.productId, quantity: i.quantity })),
        discount: discountVal > 0 ? discountVal : null,
      });
      setCompletedSale(res.data.data);
      setCart([]);
      setDiscount('');
    } catch (err) {
      setError(err.response?.data?.message || 'Failed to complete sale.');
    } finally {
      setSubmittingSale(false);
    }
  };

  if (completedSale) {
    return (
      <div className="max-w-xl mx-auto bg-white rounded-2xl shadow-sm border border-slate-200 p-6 space-y-4">
        <div className="text-center border-b pb-4">
          <div className="text-3xl mb-1">✅</div>
          <h1 className="text-xl font-bold text-slate-900">{tr('Sale Completed', 'விற்பனை முடிந்தது')}</h1>
          <p className="text-xs text-slate-500">{tr('Invoice:', 'ரசீது எண்:')} {completedSale.invoiceNumber}</p>
        </div>
        <div className="space-y-2 text-sm">
          {completedSale.items.map((item, idx) => (
            <div key={idx} className="flex justify-between py-1 border-b border-slate-100">
              <span>{item.productName} × {Number(item.quantity)}</span>
              <span className="font-semibold">₹{Number(item.subtotal).toFixed(2)}</span>
            </div>
          ))}
        </div>
        <div className="flex justify-between font-bold text-lg pt-2 border-t">
          <span>{tr('Final Total', 'மொத்தத் தொகை')}</span>
          <span className="text-emerald-700">₹{Number(completedSale.finalAmount).toFixed(2)}</span>
        </div>
        <div className="flex gap-2 pt-2">
          <button
            type="button"
            onClick={() => window.print()}
            className="flex-1 bg-indigo-600 text-white py-2.5 rounded-xl text-sm font-bold"
          >
            {tr('Print Bill', 'பில் அச்சிடு')}
          </button>
          <button
            type="button"
            onClick={() => setCompletedSale(null)}
            className="flex-1 border border-slate-300 py-2.5 rounded-xl text-sm font-bold text-slate-700"
          >
            {tr('Next Customer', 'அடுத்த வாடிக்கையாளர்')}
          </button>
        </div>
      </div>
    );
  }

  return (
    <div className="space-y-4">
      {/* Header */}
      <div className="flex flex-wrap items-center justify-between gap-2">
        <div>
          <h1 className="text-xl md:text-2xl font-bold text-slate-900">{tr('Scan & Bill', 'ஸ்கேன் & பில்')}</h1>
          <p className="text-xs text-slate-500">{tr('Point camera at product packaging and tap Scan.', 'பொருளின் மீது கேமராவை வைத்து ஸ்கேன் என்பதைத் தட்டவும்.')}</p>
        </div>
        <span
          className={`text-[11px] font-semibold px-2.5 py-1 rounded-full border ${
            modelStatus === 'Model ready'
              ? 'bg-emerald-50 text-emerald-700 border-emerald-200'
              : 'bg-amber-50 text-amber-700 border-amber-200'
          }`}
        >
          {modelStatus === 'Model ready' ? tr('Model ready', 'மாடல் தயார்') : tr('Loading model...', 'மாடல் ஏற்றப்படுகிறது...')}
        </span>
      </div>

      {notification && (
        <div className="p-3 bg-emerald-50 border border-emerald-200 text-emerald-800 rounded-xl text-xs font-semibold">
          ✓ {notification}
        </div>
      )}
      {correctionMsg && (
        <div className="p-3 bg-indigo-50 border border-indigo-200 text-indigo-800 rounded-xl text-xs font-semibold">
          📸 {correctionMsg}
        </div>
      )}
      {error && (
        <div className="p-3 bg-red-50 border border-red-200 text-red-700 rounded-xl text-xs">
          ⚠️ {error}
        </div>
      )}

      <div className="grid grid-cols-1 lg:grid-cols-3 gap-5">
        {/* Main Scanner Column (2/3 width on desktop, most prominent element) */}
        <div className="lg:col-span-2 space-y-4">
          <div className="bg-white rounded-2xl shadow-sm border border-slate-200 p-4 space-y-3">
            {/* Live Camera Viewport */}
            <div
              onClick={handleTapToFocus}
              className="relative bg-slate-950 rounded-xl overflow-hidden border border-slate-800 flex items-center justify-center min-h-[260px] max-h-[360px] cursor-crosshair"
            >
              {cameraActive ? (
                <video
                  ref={videoRef}
                  autoPlay
                  playsInline
                  muted
                  className="w-full max-h-[360px] object-cover"
                />
              ) : (
                <div className="p-6 text-center text-slate-300 space-y-2">
                  <div className="text-3xl">📷</div>
                  <p className="text-xs">{cameraError || 'Starting camera...'}</p>
                  <button
                    type="button"
                    onClick={startCamera}
                    className="px-3 py-1.5 bg-emerald-600 text-white rounded-lg text-xs font-bold"
                  >
                    Retry Camera
                  </button>
                </div>
              )}

              {/* Live Quality Hint Overlay */}
              {cameraActive && liveHint && (
                <div
                  className={`absolute top-3 left-3 px-2.5 py-1 rounded-full text-[11px] font-bold shadow ${
                    liveHint === 'Ready to scan'
                      ? 'bg-emerald-600/90 text-white'
                      : 'bg-amber-500/95 text-slate-950'
                  }`}
                >
                  {liveHint}
                </div>
              )}

              {/* Torch Toggle */}
              {cameraActive && torchSupported && (
                <button
                  type="button"
                  onClick={(e) => {
                    e.stopPropagation();
                    toggleTorch();
                  }}
                  className={`absolute top-3 right-3 px-2.5 py-1 rounded-full text-xs font-bold shadow ${
                    torchOn ? 'bg-yellow-400 text-slate-950' : 'bg-slate-800/80 text-white'
                  }`}
                >
                  {torchOn ? '🔦 Torch On' : '🔦 Torch'}
                </button>
              )}

              {scanning && (
                <div className="absolute inset-0 bg-black/60 backdrop-blur-xs flex flex-col items-center justify-center text-white space-y-2">
                  <div className="w-10 h-10 border-4 border-emerald-400 border-t-transparent rounded-full animate-spin" />
                  <p className="text-sm font-bold">{tr('Analyzing product frames...', 'பொருள் படங்களை ஆய்வு செய்கிறது...')}</p>
                  {ocrStatus && <p className="text-xs text-slate-300">{ocrStatus}</p>}
                </div>
              )}
            </div>

            {/* Primary Scan Button */}
            <button
              type="button"
              onClick={handleScan}
              disabled={!cameraActive || scanning}
              className="w-full bg-emerald-600 hover:bg-emerald-700 text-white py-3.5 rounded-xl font-bold text-base shadow-md disabled:opacity-50 transition-all"
            >
              {scanning ? tr('Scanning...', 'ஸ்கேன் செய்கிறது...') : tr('📸 Scan Product', '📸 பொருளை ஸ்கேன் செய்')}
            </button>

            {/* Recognition Match Display */}
            {matchResponse && (
              <div className="pt-2 space-y-3">
                {matchResponse.tier === 'HIGH' && !matchResponse.variantConflict && matchResponse.matches?.length > 0 && (
                  <div className="p-4 bg-emerald-50 border border-emerald-200 rounded-xl space-y-3">
                    <div className="flex items-center justify-between">
                      <span className="text-xs font-bold text-emerald-800 uppercase">
                        {tr('High Confidence Match', 'சரியான பொருத்தம்')} ({Math.round(matchResponse.matches[0].score * 100)}%)
                      </span>
                    </div>
                    <div className="flex items-center gap-3 bg-white p-3 rounded-xl border border-emerald-100">
                      <AuthImage
                        imageId={matchResponse.matches[0].primaryImageId}
                        productId={matchResponse.matches[0].id}
                        fallbackUrl={matchResponse.matches[0].imageUrl}
                        size="thumb"
                        alt={matchResponse.matches[0].name}
                        className="w-16 h-16 object-cover rounded-lg border border-slate-200 flex-shrink-0"
                      />
                      <div className="flex-1 min-w-0">
                        <div className="font-bold text-slate-900 text-base truncate">
                          {productName(matchResponse.matches[0])}
                        </div>
                        {productSecondaryName(matchResponse.matches[0]) && (
                          <div className="text-xs text-slate-500 truncate">
                            {productSecondaryName(matchResponse.matches[0])}
                          </div>
                        )}
                        <div className="text-sm font-extrabold text-emerald-700">
                          ₹{Number(matchResponse.matches[0].price).toFixed(2)}{' '}
                          <span className="text-xs font-normal text-slate-500">
                            / {matchResponse.matches[0].unit}
                          </span>
                        </div>
                        <div className="text-xs text-slate-500">
                          Stock: {Number(matchResponse.matches[0].stock)}
                        </div>
                      </div>
                    </div>
                    <div className="flex gap-2">
                      <button
                        type="button"
                        onClick={() => addToCart(matchResponse.matches[0])}
                        className="flex-1 bg-emerald-600 hover:bg-emerald-700 text-white py-2.5 rounded-lg font-bold text-sm"
                      >
                        {tr('+ Add to bill', '+ பில்லில் சேர்')}
                      </button>
                      <button
                        type="button"
                        onClick={() => {
                          setRejectedMode(true);
                          setShowFallbacks(true);
                        }}
                        className="px-4 py-2.5 bg-white border border-slate-300 text-slate-700 rounded-lg font-semibold text-xs hover:bg-slate-50"
                      >
                        {tr('Not this one', 'இது இல்லை')}
                      </button>
                    </div>
                  </div>
                )}

                {matchResponse.variantConflict && matchResponse.matches?.length > 0 && (
                  <div className="p-4 bg-orange-50 border border-orange-300 rounded-xl space-y-2.5">
                    <div className="flex items-center gap-2 pb-1">
                      <span className="text-base">⚠️</span>
                      <div>
                        <div className="text-sm font-bold text-orange-900">
                          Similar products detected — check the price on the pack
                        </div>
                        <div className="text-[11px] text-orange-700">
                          These products look alike. Tap the one matching the price printed on the packaging.
                        </div>
                      </div>
                    </div>
                    <div className="grid gap-2">
                      {matchResponse.matches.slice(0, 3).map((cand) => (
                        <button
                          type="button"
                          key={cand.id}
                          onClick={() => addToCart(cand)}
                          className="bg-white border-2 border-orange-200 hover:border-emerald-500 rounded-xl p-3 flex items-center justify-between gap-3 transition-colors text-left w-full"
                        >
                          <div className="flex items-center gap-3 min-w-0">
                            <AuthImage
                              imageId={cand.primaryImageId}
                              productId={cand.id}
                              fallbackUrl={cand.imageUrl}
                              size="thumb"
                              alt={cand.name}
                              className="w-14 h-14 object-cover rounded-lg border border-slate-200 flex-shrink-0"
                            />
                            <div className="min-w-0">
                              <div className="font-bold text-sm text-slate-900 truncate">{productName(cand)}</div>
                              {productSecondaryName(cand) && (
                                <div className="text-[11px] text-slate-500 truncate">{productSecondaryName(cand)}</div>
                              )}
                              <div className="text-[11px] text-slate-500">
                                Stock: {Number(cand.stock)} &bull; {Math.round(cand.score * 100)}% match
                              </div>
                            </div>
                          </div>
                          <div className="flex-shrink-0 text-right">
                            <div className="text-xl font-extrabold text-emerald-700">
                              ₹{Number(cand.price).toFixed(0)}
                            </div>
                            <div className="text-[10px] text-slate-500">/ {cand.unit}</div>
                          </div>
                        </button>
                      ))}
                    </div>
                  </div>
                )}

                {matchResponse.tier === 'MEDIUM' && !matchResponse.variantConflict && matchResponse.matches?.length > 0 && (
                  <div className="p-4 bg-amber-50 border border-amber-200 rounded-xl space-y-2.5">
                    <div className="text-xs font-bold text-amber-900">
                      {tr('Possible matches — tap the correct product to add to bill:', 'பொருந்தக்கூடிய பொருட்கள் — சரியானதைத் தட்டி பில்லில் சேர்க்கவும்:')}
                    </div>
                    <div className="space-y-2">
                      {matchResponse.matches.slice(0, 3).map((cand) => (
                        <div
                          key={cand.id}
                          className="bg-white border border-amber-200 rounded-xl p-2.5 flex items-center justify-between gap-3"
                        >
                          <div className="flex items-center gap-2.5 min-w-0">
                            <AuthImage
                              imageId={cand.primaryImageId}
                              productId={cand.id}
                              fallbackUrl={cand.imageUrl}
                              size="thumb"
                              alt={cand.name}
                              className="w-12 h-12 object-cover rounded-lg border border-slate-200 flex-shrink-0"
                            />
                            <div className="min-w-0">
                              <div className="font-bold text-sm text-slate-900 truncate">{productName(cand)}</div>
                              {productSecondaryName(cand) && (
                                <div className="text-[11px] text-slate-500 truncate">{productSecondaryName(cand)}</div>
                              )}
                              <div className="text-xs text-slate-500">
                                ₹{Number(cand.price).toFixed(2)} / {cand.unit} &bull;{' '}
                                {Math.round(cand.score * 100)}% {tr('match', 'பொருத்தம்')}
                              </div>
                            </div>
                          </div>
                          <button
                            type="button"
                            onClick={() => addToCart(cand)}
                            className="bg-emerald-600 hover:bg-emerald-700 text-white px-3 py-1.5 rounded-lg text-xs font-bold flex-shrink-0"
                          >
                            {tr('Add to bill', 'பில்லில் சேர்')}
                          </button>
                        </div>
                      ))}
                    </div>
                  </div>
                )}

                {matchResponse.tier === 'NONE' && (
                  <div className="p-4 bg-slate-100 border border-slate-300 rounded-xl text-center space-y-1">
                    <div className="text-sm font-bold text-slate-800">
                      {tr('Not sure - retake or search by name.', 'தெளிவாக இல்லை - மீண்டும் ஸ்கேன் செய்யவும் அல்லது பெயரால் தேடவும்.')}
                    </div>
                    <p className="text-xs text-slate-500">
                      {tr('Use the Search by name fallback below.', 'கீழே உள்ள பெயர் தேடலைப் பயன்படுத்தவும்.')}
                    </p>
                  </div>
                )}
              </div>
            )}

            {/* Offer to save correction after rejecting a suggestion and picking another */}
            {lastSelectedForCorrection && lastBestCanvasUrl && (
              <div className="p-3 bg-indigo-50 border border-indigo-200 rounded-xl flex items-center justify-between gap-3">
                <span className="text-xs font-semibold text-indigo-900">
                  Selected &ldquo;{lastSelectedForCorrection.name}&rdquo;. Save this photo to improve recognition?
                </span>
                <button
                  type="button"
                  onClick={handleSaveCorrection}
                  disabled={correctionSaving}
                  className="bg-indigo-600 hover:bg-indigo-700 text-white px-3 py-1.5 rounded-lg text-xs font-bold flex-shrink-0"
                >
                  {correctionSaving ? 'Saving...' : 'Save Photo'}
                </button>
              </div>
            )}
          </div>

          {/* Secondary Actions Below Scanner: Search by name & Voice search */}
          <div className="bg-white rounded-2xl shadow-sm border border-slate-200 p-4 space-y-3">
            <div className="flex flex-wrap items-center justify-between gap-2">
              <div className="flex flex-wrap items-center gap-2">
                <button
                  type="button"
                  onClick={() => {
                    const next = !showFallbacks;
                    setShowFallbacks(next);
                    if (next) setShowVoiceSearch(false);
                  }}
                  className={`px-3 py-1.5 rounded-lg text-xs font-bold border ${
                    showFallbacks
                      ? 'bg-slate-900 text-white border-slate-900'
                      : 'bg-slate-50 text-slate-700 border-slate-200'
                  }`}
                >
                  {tr('🔍 Search by name', '🔍 பெயரால் தேடு')}
                </button>
                <button
                  type="button"
                  onClick={() => {
                    const next = !showVoiceSearch;
                    setShowVoiceSearch(next);
                    if (next) setShowFallbacks(false);
                  }}
                  className={`px-3 py-1.5 rounded-lg text-xs font-bold border ${
                    showVoiceSearch
                      ? 'bg-indigo-600 text-white border-indigo-600'
                      : 'bg-indigo-50 text-indigo-700 border-indigo-200 hover:bg-indigo-100'
                  }`}
                >
                  {tr('🎙️ Voice search', '🎙️ குரல் தேடல்')}
                </button>
              </div>
              {(showFallbacks || showVoiceSearch) && (
                <button
                  type="button"
                  onClick={() => {
                    setShowFallbacks(false);
                    setShowVoiceSearch(false);
                  }}
                  className="text-xs text-slate-400 hover:text-slate-600"
                >
                  {tr('Hide', 'மறை')}
                </button>
              )}
            </div>

            {showVoiceSearch && (
              <VoiceProductFinder onAddToBill={(p) => addToCart(p)} />
            )}

            {showFallbacks && (
              <div className="space-y-2.5">
                <form onSubmit={handleManualSearch} className="flex gap-2">
                  <input
                    type="text"
                    value={searchQuery}
                    onChange={(e) => setSearchQuery(e.target.value)}
                    placeholder={tr('Type product name or brand...', 'பொருளின் பெயர் அல்லது பிராண்டைத் தட்டச்சு செய்யவும்...')}
                    className="flex-1 px-3 py-2 border border-slate-300 rounded-lg text-xs outline-none focus:ring-2 focus:ring-emerald-500"
                  />
                  <button
                    type="submit"
                    disabled={searching}
                    className="bg-slate-800 text-white px-4 py-2 rounded-lg text-xs font-bold"
                  >
                    {searching ? '...' : tr('Search', 'தேடு')}
                  </button>
                </form>
                {searchResults.length > 0 && (
                  <div className="space-y-2 max-h-60 overflow-y-auto">
                    {searchResults.map((p) => (
                      <div
                        key={p.id}
                        className="border border-slate-200 rounded-lg p-2.5 flex items-center justify-between gap-2"
                      >
                        <div className="flex items-center gap-2.5 min-w-0">
                          <AuthImage
                            imageId={p.primaryImageId}
                            productId={p.id}
                            fallbackUrl={p.imageUrl}
                            size="thumb"
                            alt={p.name}
                            className="w-10 h-10 object-cover rounded border border-slate-200 flex-shrink-0"
                          />
                          <div className="min-w-0">
                            <div className="text-xs font-bold text-slate-900 truncate">{productName(p)}</div>
                            {productSecondaryName(p) && (
                              <div className="text-[10px] text-slate-500 truncate">{productSecondaryName(p)}</div>
                            )}
                            <div className="text-[11px] text-slate-500">
                              ₹{Number(p.sellingPrice).toFixed(2)} / {p.unit}
                            </div>
                          </div>
                        </div>
                        <button
                          type="button"
                          onClick={() => addToCart(p)}
                          className="bg-emerald-600 hover:bg-emerald-700 text-white px-3 py-1.5 rounded-lg text-xs font-bold flex-shrink-0"
                        >
                          + Add to bill
                        </button>
                      </div>
                    ))}
                  </div>
                )}
              </div>
            )}

          </div>
        </div>

        {/* Cart Column (beside scanner on desktop, below scanner on mobile) */}
        <div className="bg-white rounded-2xl shadow-sm border border-slate-200 p-4 flex flex-col justify-between space-y-4 h-fit">
          <div>
            <div className="flex items-center justify-between border-b border-slate-100 pb-2.5 mb-3">
              <h2 className="text-base font-bold text-slate-900">{tr('Current Bill', 'தற்போதைய பில்')} ({cart.length})</h2>
              {cart.length > 0 && (
                <button
                  type="button"
                  onClick={() => setCart([])}
                  className="text-xs text-red-600 hover:underline"
                >
                  {tr('Clear', 'அழி')}
                </button>
              )}
            </div>

            {cart.length === 0 ? (
              <div className="py-10 text-center text-slate-400 text-xs">
                {tr('Cart is empty. Scan a product and tap "Add to bill".', 'பில் காலியாக உள்ளது. பொருளை ஸ்கேன் செய்து "பில்லில் சேர்" என்பதைத் தட்டவும்.')}
              </div>
            ) : (
              <div className="space-y-2.5 max-h-[380px] overflow-y-auto">
                {cart.map((item) => (
                  <div
                    key={item.productId}
                    className="p-2.5 bg-slate-50 border border-slate-200 rounded-xl flex items-center justify-between gap-2"
                  >
                    <div className="flex items-center gap-2 min-w-0">
                      <AuthImage
                        imageId={item.primaryImageId}
                        productId={item.productId}
                        fallbackUrl={item.imageUrl}
                        size="thumb"
                        alt={item.name}
                        className="w-10 h-10 object-cover rounded border border-slate-200 flex-shrink-0"
                      />
                      <div className="min-w-0">
                        <div className="text-xs font-bold text-slate-900 truncate">{productName(item)}</div>
                        {productSecondaryName(item) && (
                          <div className="text-[10px] text-slate-500 truncate">{productSecondaryName(item)}</div>
                        )}
                        <div className="text-[11px] text-slate-500">
                          ₹{item.price.toFixed(2)} &bull; Sub: ₹{(item.price * item.quantity).toFixed(2)}
                        </div>
                      </div>
                    </div>

                    <div className="flex items-center gap-1 flex-shrink-0">
                      <button
                        type="button"
                        onClick={() => updateQty(item.productId, -1)}
                        className="w-6 h-6 bg-white border border-slate-300 rounded text-xs font-bold"
                      >
                        -
                      </button>
                      <span className="w-6 text-center text-xs font-bold">{item.quantity}</span>
                      <button
                        type="button"
                        onClick={() => updateQty(item.productId, 1)}
                        className="w-6 h-6 bg-white border border-slate-300 rounded text-xs font-bold"
                      >
                        +
                      </button>
                      <button
                        type="button"
                        onClick={() => removeFromCart(item.productId)}
                        className="ml-1 text-red-500 text-xs px-1"
                        title="Remove"
                      >
                        ✕
                      </button>
                    </div>
                  </div>
                ))}
              </div>
            )}
          </div>

          <div className="border-t border-slate-200 pt-3 space-y-2.5">
            <div className="flex justify-between text-xs text-slate-600">
              <span>{tr('Subtotal', 'கூட்டுத்தொகை')}</span>
              <span>₹{subtotal.toFixed(2)}</span>
            </div>
            <div className="flex items-center justify-between gap-2 text-xs">
              <span className="text-slate-600">{tr('Discount (₹)', 'தள்ளுபடி (₹)')}</span>
              <input
                type="number"
                min="0"
                step="0.01"
                value={discount}
                onChange={(e) => setDiscount(e.target.value)}
                placeholder="0.00"
                className="w-24 px-2 py-1 border border-slate-300 rounded text-right text-xs"
              />
            </div>
            <div className="flex justify-between font-extrabold text-lg text-slate-900 pt-1 border-t">
              <span>{tr('Total', 'மொத்தம்')}</span>
              <span className="text-emerald-700">₹{total.toFixed(2)}</span>
            </div>
            <button
              type="button"
              onClick={handleCompleteSale}
              disabled={cart.length === 0 || submittingSale}
              className="w-full bg-emerald-600 hover:bg-emerald-700 text-white py-3 rounded-xl font-bold text-sm shadow disabled:opacity-50"
            >
              {submittingSale ? tr('Processing...', 'செயலாக்குகிறது...') : tr('Complete & Print Bill', 'பில் முடித்து அச்சிடு')}
            </button>
          </div>
        </div>
      </div>
    </div>
  );
}
