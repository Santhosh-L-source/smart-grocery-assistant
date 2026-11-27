import { useState, useEffect, useRef } from 'react';
import { Html5Qrcode } from 'html5-qrcode';
import { useNavigate } from 'react-router-dom';
import { useAuth } from '../context/AuthContext';
import api, { getApiBaseUrl, switchToUsbMode, switchToWifiMode } from '../services/api';
import { compressImage } from '../utils/imageHelper';

export default function Scanner() {
  const { user } = useAuth();
  const isAdmin = user?.role === 'ADMIN';
  const navigate = useNavigate();

  // Mode: 'AI_IMAGE' or 'BARCODE'
  const [scanMode, setScanMode] = useState('AI_IMAGE');

  // AI Camera Image Recognition State
  const [cameraActive, setCameraActive] = useState(false);
  const [recognizing, setRecognizing] = useState(false);
  const [recognitionResult, setRecognitionResult] = useState(null);
  const [selectedProduct, setSelectedProduct] = useState(null);
  const [capturedSnapshot, setCapturedSnapshot] = useState(null);
  const videoRef = useRef(null);
  const streamRef = useRef(null);
  const fileInputRef = useRef(null);

  // Quantity selection state
  const [quantity, setQuantity] = useState(1);

  // Barcode Scanning State
  const [barcodeScanning, setBarcodeScanning] = useState(false);
  const [barcodeResult, setBarcodeResult] = useState(null);
  const [manualCode, setManualCode] = useState('');
  const [loading, setLoading] = useState(false);
  const [error, setError] = useState('');
  const [notification, setNotification] = useState('');
  const [currentEndpoint, setCurrentEndpoint] = useState(getApiBaseUrl());
  const html5QrRef = useRef(null);

  const isUsb = currentEndpoint.includes('localhost') || currentEndpoint.includes('127.0.0.1');

  const handleToggleEndpoint = () => {
    if (isUsb) {
      switchToWifiMode();
      setCurrentEndpoint(getApiBaseUrl());
      setError('');
    } else {
      switchToUsbMode();
      setCurrentEndpoint(getApiBaseUrl());
      setError('');
    }
  };

  // Start Camera for AI Image Recognition on mount
  useEffect(() => {
    startAiCamera();
    return () => {
      stopAiCamera();
      stopBarcodeScanner();
    };
  }, []);

  const startAiCamera = async () => {
    setError('');
    setNotification('');
    try {
      const stream = await navigator.mediaDevices.getUserMedia({
        video: { facingMode: 'environment', width: { ideal: 640 }, height: { ideal: 480 } },
      });
      streamRef.current = stream;
      setCameraActive(true);
      if (videoRef.current) {
        videoRef.current.srcObject = stream;
        videoRef.current.play();
      }
    } catch {
      setCameraActive(false);
      setError('Camera access denied or unavailable. Please use file upload or manual search.');
    }
  };

  const stopAiCamera = () => {
    if (streamRef.current) {
      streamRef.current.getTracks().forEach((track) => track.stop());
      streamRef.current = null;
    }
    setCameraActive(false);
  };

  // Capture image from video stream and send to AI recognition backend
  const captureAndRecognize = async () => {
    if (!videoRef.current && !capturedSnapshot) return;
    setError('');
    setRecognizing(true);
    setRecognitionResult(null);
    setSelectedProduct(null);

    try {
      let base64;
      if (videoRef.current) {
        base64 = await compressImage(videoRef.current, 360, 360, 0.8);
      } else {
        base64 = capturedSnapshot;
      }
      setCapturedSnapshot(base64);

      // Send to backend embedding & recognition service
      const res = await api.post('/recognition/recognize', { imageBase64: base64 });
      const data = res.data.data;
      setRecognitionResult(data);

      if (data.confidenceLevel === 'HIGH' && data.bestMatch) {
        setSelectedProduct(data.bestMatch);
        setQuantity(1);
      } else if (data.topMatches?.length > 0) {
        // Display choices for cashier
        setSelectedProduct(null);
      } else {
        // No matches found
        setSelectedProduct(null);
        setError(data.message || 'Product could not be recognized with high confidence.');
      }
    } catch (err) {
      const errMsg = err.response?.data?.message || err.message || 'Failed to process image recognition.';
      setError(`${errMsg} (${getApiBaseUrl()}). Tap Server pill above to switch USB / Wi-Fi.`);
    } finally {
      setRecognizing(false);
    }
  };

  // Upload photo file for recognition
  const handleFileUpload = async (e) => {
    const file = e.target.files?.[0];
    if (!file) return;
    try {
      const compressedDataUrl = await compressImage(file, 360, 360, 0.8);
      setCapturedSnapshot(compressedDataUrl);
      setRecognizing(true);
      setError('');
      setRecognitionResult(null);
      setSelectedProduct(null);

      const res = await api.post('/recognition/recognize', { imageBase64: compressedDataUrl });
      const data = res.data.data;
      setRecognitionResult(data);

      if (data.confidenceLevel === 'HIGH' && data.bestMatch) {
        setSelectedProduct(data.bestMatch);
        setQuantity(1);
      }
    } catch (err) {
      setError(err.response?.data?.message || 'Failed to recognize uploaded image.');
    } finally {
      setRecognizing(false);
      e.target.value = '';
    }
  };

  // Barcode / QR Scanner controls
  const startBarcodeScanner = async () => {
    stopAiCamera();
    setError('');
    setBarcodeResult(null);
    setBarcodeScanning(true);

    try {
      const scanner = new Html5Qrcode('scanner-region');
      html5QrRef.current = scanner;

      await scanner.start(
        { facingMode: 'environment' },
        { fps: 10, qrbox: { width: 250, height: 250 } },
        async (decodedText) => {
          await scanner.stop();
          html5QrRef.current = null;
          setBarcodeScanning(false);
          lookupProduct(decodedText);
        },
        () => {}
      );
    } catch {
      setBarcodeScanning(false);
      setError('Barcode camera access unavailable.');
    }
  };

  const stopBarcodeScanner = async () => {
    if (html5QrRef.current) {
      try {
        await html5QrRef.current.stop();
      } catch {}
      html5QrRef.current = null;
    }
    setBarcodeScanning(false);
  };

  const lookupProduct = async (code) => {
    setLoading(true);
    setError('');
    setBarcodeResult(null);

    try {
      let res;
      try {
        res = await api.get(`/products/barcode/${encodeURIComponent(code)}`);
      } catch {
        try {
          res = await api.get(`/products/qr/${encodeURIComponent(code)}`);
        } catch {
          res = await api.get(`/products/search?q=${encodeURIComponent(code)}&page=0&size=1`);
          if (res.data.data?.content?.length > 0) {
            const p = res.data.data.content[0];
            setSelectedProduct({
              productId: p.id,
              name: p.name,
              sellingPrice: p.sellingPrice,
              stockQuantity: p.stockQuantity,
              unit: p.unit,
              imageUrl: p.imageUrl,
              confidencePercentage: 100,
            });
            setQuantity(1);
            return;
          }
          throw new Error('Not found');
        }
      }
      const p = res.data.data;
      setSelectedProduct({
        productId: p.id,
        name: p.name,
        sellingPrice: p.sellingPrice,
        stockQuantity: p.stockQuantity,
        unit: p.unit,
        imageUrl: p.imageUrl,
        confidencePercentage: 100,
      });
      setQuantity(1);
    } catch {
      if (isAdmin) {
        setError(`Product not found for "${code}".`);
      } else {
        setError('Product not found. Ask the admin to add it.');
      }
    } finally {
      setLoading(false);
    }
  };

  const handleManualSearch = (e) => {
    e.preventDefault();
    if (manualCode.trim()) lookupProduct(manualCode.trim());
  };

  const handleAddToBill = () => {
    if (!selectedProduct) return;
    const itemToAdd = {
      id: selectedProduct.productId,
      name: selectedProduct.name,
      sellingPrice: selectedProduct.sellingPrice,
      stockQuantity: selectedProduct.stockQuantity,
      unit: selectedProduct.unit,
      imageUrl: selectedProduct.imageUrl,
    };
    navigate('/billing', { state: { addProduct: itemToAdd, addQuantity: quantity } });
  };

  return (
    <div className="space-y-4">
      {/* Header with Mode Toggle */}
      <div className="flex flex-col sm:flex-row sm:items-center sm:justify-between gap-3">
        <div>
          <div className="flex items-center gap-2">
            <h1 className="text-xl md:text-2xl font-bold text-slate-900 tracking-tight">AI Product Scanner</h1>
            <button
              type="button"
              onClick={handleToggleEndpoint}
              className={`text-[11px] font-bold px-2 py-0.5 rounded-full border transition-all ${
                isUsb
                  ? 'bg-emerald-50 text-emerald-800 border-emerald-200 hover:bg-emerald-100'
                  : 'bg-indigo-50 text-indigo-800 border-indigo-200 hover:bg-indigo-100'
              }`}
            >
              {isUsb ? '🔌 USB' : '📶 Wi-Fi'} (tap)
            </button>
          </div>
          <p className="text-slate-500 text-xs mt-0.5">
            Scan product using camera to instantly retrieve catalog price &amp; stock.
          </p>
        </div>

        {/* Mode Selector */}
        <div className="grid grid-cols-2 gap-1 bg-slate-200/70 p-1 rounded-xl border border-slate-200 w-full sm:w-auto">
          <button
            type="button"
            onClick={() => {
              setScanMode('AI_IMAGE');
              stopBarcodeScanner();
              startAiCamera();
            }}
            className={`py-2 px-3 rounded-lg text-xs font-bold text-center transition-all ${
              scanMode === 'AI_IMAGE'
                ? 'bg-white text-emerald-700 shadow-sm'
                : 'text-slate-600 hover:text-slate-900'
            }`}
          >
            📸 AI Image
          </button>
          <button
            type="button"
            onClick={() => {
              setScanMode('BARCODE');
              stopAiCamera();
              startBarcodeScanner();
            }}
            className={`py-2 px-3 rounded-lg text-xs font-bold text-center transition-all ${
              scanMode === 'BARCODE'
                ? 'bg-white text-emerald-700 shadow-sm'
                : 'text-slate-600 hover:text-slate-900'
            }`}
          >
            🏷️ Barcode / QR
          </button>
        </div>
      </div>

      {notification && (
        <div className="p-3 bg-emerald-50 border border-emerald-200 text-emerald-800 rounded-xl text-xs font-medium">
          {notification}
        </div>
      )}

      {error && (
        <div className="p-3 bg-red-50 border border-red-200 text-red-700 rounded-xl text-xs flex items-start gap-2">
          <span>⚠️</span>
          <div className="flex-1">
            <span>{error}</span>
            {isAdmin && (
              <div className="mt-1.5">
                <button
                  onClick={() => navigate('/products/new')}
                  className="text-xs text-emerald-700 hover:text-emerald-900 font-bold underline"
                >
                  ➕ Register New Product in Catalog
                </button>
              </div>
            )}
          </div>
        </div>
      )}

      <div className="grid grid-cols-1 lg:grid-cols-2 gap-5">
        {/* Left Column: Live Camera & Capture Controls */}
        <div className="bg-white rounded-2xl shadow-sm border border-slate-200 p-4 space-y-3.5">
          <div className="flex items-center justify-between border-b border-slate-100 pb-2.5">
            <h2 className="text-sm font-bold text-slate-800 flex items-center gap-2">
              <span>{scanMode === 'AI_IMAGE' ? '📷 Product Camera' : '🔍 Barcode Camera'}</span>
            </h2>
            <span className="text-[10px] bg-emerald-50 text-emerald-700 border border-emerald-200 px-2 py-0.5 rounded-full font-semibold flex items-center gap-1">
              <span className="w-1.5 h-1.5 rounded-full bg-emerald-500 animate-pulse"></span>
              Live Feed
            </span>
          </div>

          {/* Mode 1: AI Camera Viewport */}
          {scanMode === 'AI_IMAGE' && (
            <div>
              <div className="relative bg-slate-950 rounded-xl overflow-hidden border border-slate-800 flex items-center justify-center min-h-[240px] max-h-[300px]">
                <video
                  ref={videoRef}
                  autoPlay
                  playsInline
                  className="w-full max-h-[300px] object-cover"
                />

                {recognizing && (
                  <div className="absolute inset-0 bg-black/60 backdrop-blur-sm flex flex-col items-center justify-center text-white space-y-2 p-4 text-center">
                    <div className="w-10 h-10 border-4 border-emerald-400 border-t-transparent rounded-full animate-spin" />
                    <p className="text-sm font-bold">Matching product embedding...</p>
                    <p className="text-xs text-slate-300">Searching PostgreSQL vector catalog</p>
                  </div>
                )}
              </div>

              {/* Action Buttons */}
              <div className="mt-3 flex gap-2">
                <button
                  type="button"
                  onClick={captureAndRecognize}
                  disabled={recognizing}
                  className="flex-1 bg-emerald-600 hover:bg-emerald-700 active:bg-emerald-800 text-white py-3 px-4 rounded-xl font-bold text-sm transition-all shadow-md disabled:opacity-50 flex items-center justify-center gap-2"
                >
                  <span className="text-base">📸</span>
                  <span>{recognizing ? 'Identifying...' : 'Capture & Identify'}</span>
                </button>

                <input
                  type="file"
                  ref={fileInputRef}
                  accept="image/*"
                  className="hidden"
                  onChange={handleFileUpload}
                />
                <button
                  type="button"
                  onClick={() => fileInputRef.current?.click()}
                  disabled={recognizing}
                  className="bg-slate-100 hover:bg-slate-200 text-slate-700 px-3.5 py-3 rounded-xl text-xs font-semibold transition-colors border border-slate-200"
                >
                  📁 Upload
                </button>
              </div>
            </div>
          )}

          {/* Mode 2: Barcode Viewport */}
          {scanMode === 'BARCODE' && (
            <div>
              <div id="scanner-region" className="rounded-lg overflow-hidden border border-gray-200 min-h-[280px]" />
              <div className="mt-3 flex justify-center">
                {!barcodeScanning ? (
                  <button
                    onClick={startBarcodeScanner}
                    className="bg-indigo-600 text-white px-4 py-2 rounded-lg text-sm font-semibold hover:bg-indigo-700"
                  >
                    Start Barcode Scanner
                  </button>
                ) : (
                  <button
                    onClick={stopBarcodeScanner}
                    className="bg-red-600 text-white px-4 py-2 rounded-lg text-sm font-semibold hover:bg-red-700"
                  >
                    Stop Barcode Scanner
                  </button>
                )}
              </div>
            </div>
          )}

          {/* Manual Code / Product Name Search Fallback */}
          <div className="pt-4 border-t border-gray-100">
            <label className="block text-xs font-semibold text-gray-600 mb-1.5">
              Manual Product / Code Search (Backup)
            </label>
            <form onSubmit={handleManualSearch} className="flex gap-2">
              <input
                type="text"
                value={manualCode}
                onChange={(e) => setManualCode(e.target.value)}
                placeholder="Search by product name or code..."
                className="flex-1 px-3.5 py-2 border border-gray-300 rounded-lg text-sm outline-none focus:ring-2 focus:ring-indigo-500 font-sans"
              />
              <button
                type="submit"
                disabled={loading}
                className="bg-gray-800 hover:bg-gray-900 text-white px-4 py-2 rounded-lg text-xs font-semibold transition-colors"
              >
                Search
              </button>
            </form>
          </div>
        </div>

        {/* Right Column: Identified Product & Quantity Adjustment & Add to Bill */}
        <div className="bg-white rounded-xl shadow-sm border border-gray-200 p-5 space-y-4">
          <div className="flex items-center justify-between border-b pb-3">
            <h2 className="text-base font-bold text-gray-800">Recognition Result &amp; Price</h2>
            {selectedProduct && (
              <span className="text-xs bg-emerald-100 text-emerald-800 border border-emerald-200 px-2 py-0.5 rounded-full font-bold">
                ✓ PostgreSQL Verified
              </span>
            )}
          </div>

          {/* Candidate Matches for Cashier Selection */}
          {((recognitionResult?.confidenceLevel === 'MEDIUM' || recognitionResult?.confidenceLevel === 'LOW') && recognitionResult?.topMatches?.length > 0) && !selectedProduct && (
            <div className={`p-4 rounded-xl space-y-3 ${recognitionResult.confidenceLevel === 'MEDIUM' ? 'bg-amber-50 border border-amber-200' : 'bg-slate-50 border border-slate-200'}`}>
              <div className="flex items-center gap-2">
                <span className="text-base">{recognitionResult.confidenceLevel === 'MEDIUM' ? '⚠️' : '🔍'}</span>
                <div>
                  <h3 className={`text-xs font-bold ${recognitionResult.confidenceLevel === 'MEDIUM' ? 'text-amber-900' : 'text-slate-900'}`}>
                    {recognitionResult.confidenceLevel === 'MEDIUM' ? 'Moderate Confidence Match' : 'Suggested Product Matches'}
                  </h3>
                  <p className={`text-xs ${recognitionResult.confidenceLevel === 'MEDIUM' ? 'text-amber-700' : 'text-slate-600'}`}>
                    Tap the matching product to select it and view price:
                  </p>
                </div>
              </div>

              <div className="space-y-2">
                {recognitionResult.topMatches?.map((cand) => (
                  <button
                    key={cand.productId}
                    type="button"
                    onClick={() => {
                      setSelectedProduct(cand);
                      setQuantity(1);
                    }}
                    className="w-full text-left p-3 bg-white hover:bg-amber-100/60 border border-amber-200 rounded-lg transition-all flex items-center justify-between"
                  >
                    <div className="flex items-center gap-3">
                      {cand.imageUrl ? (
                        <img src={cand.imageUrl} alt={cand.name} className="w-12 h-12 object-cover rounded border" />
                      ) : (
                        <div className="w-12 h-12 bg-gray-100 rounded flex items-center justify-center text-lg">📦</div>
                      )}
                      <div>
                        <div className="font-bold text-gray-900 text-sm">{cand.name}</div>
                        <div className="text-xs text-gray-500">
                          {cand.unit} &bull; Match: {cand.confidencePercentage}%
                        </div>
                      </div>
                    </div>
                    <div className="text-right">
                      <div className="font-black text-emerald-700 text-base">₹{Number(cand.sellingPrice).toFixed(2)}</div>
                      <span className="text-[11px] text-indigo-600 font-semibold underline">Select Product &rarr;</span>
                    </div>
                  </button>
                ))}
              </div>
            </div>
          )}

          {/* Confirmed / High Confidence Match Details */}
          {selectedProduct && (
            <div className="space-y-5 animate-fadeIn">
              <div className="p-4 bg-slate-50 border border-slate-200 rounded-xl flex gap-4 items-center">
                {selectedProduct.imageUrl ? (
                  <img
                    src={selectedProduct.imageUrl}
                    alt={selectedProduct.name}
                    className="w-24 h-24 object-cover rounded-lg border border-gray-200 bg-white shadow-sm flex-shrink-0"
                  />
                ) : (
                  <div className="w-24 h-24 bg-gray-100 rounded-lg border flex items-center justify-center text-3xl flex-shrink-0">
                    🛒
                  </div>
                )}
                <div className="space-y-1">
                  <div className="flex items-center gap-2">
                    <h3 className="font-bold text-gray-900 text-lg">{selectedProduct.name}</h3>
                    {selectedProduct.confidencePercentage && (
                      <span className="text-[11px] bg-indigo-100 text-indigo-800 font-bold px-2 py-0.5 rounded">
                        {selectedProduct.confidencePercentage}% match
                      </span>
                    )}
                  </div>
                  <div className="flex items-baseline gap-1 mt-1">
                    <span className="text-3xl font-black text-emerald-700">
                      ₹{Number(selectedProduct.sellingPrice).toFixed(2)}
                    </span>
                    <span className="text-xs text-gray-500 font-medium">/ {selectedProduct.unit}</span>
                  </div>
                </div>
              </div>

              {/* Quantity Adjustment Section */}
              <div className="bg-white border border-gray-200 rounded-xl p-4 space-y-3">
                <label className="block text-xs font-bold text-gray-700 uppercase tracking-wider">
                  Select Item Quantity
                </label>
                <div className="flex items-center gap-3">
                  <button
                    type="button"
                    onClick={() => setQuantity((q) => Math.max(1, q - 1))}
                    className="w-10 h-10 rounded-lg bg-gray-100 hover:bg-gray-200 text-gray-800 text-xl font-bold flex items-center justify-center transition-colors"
                  >
                    -
                  </button>
                  <input
                    type="number"
                    min="1"
                    value={quantity}
                    onChange={(e) => setQuantity(Math.max(1, parseInt(e.target.value) || 1))}
                    className="w-20 text-center py-2 border-2 border-indigo-500 rounded-lg text-lg font-black text-gray-900 outline-none"
                  />
                  <button
                    type="button"
                    onClick={() => setQuantity((q) => q + 1)}
                    className="w-10 h-10 rounded-lg bg-gray-100 hover:bg-gray-200 text-gray-800 text-xl font-bold flex items-center justify-center transition-colors"
                  >
                    +
                  </button>

                  {/* Quick Increment Chips */}
                  <div className="flex items-center gap-1.5 ml-2">
                    {[2, 5, 10].map((inc) => (
                      <button
                        key={inc}
                        type="button"
                        onClick={() => setQuantity(inc)}
                        className={`text-xs px-2.5 py-1.5 rounded-md font-semibold border transition-all ${
                          quantity === inc
                            ? 'bg-indigo-600 text-white border-indigo-600'
                            : 'bg-gray-50 text-gray-700 border-gray-200 hover:bg-gray-100'
                        }`}
                      >
                        {inc}
                      </button>
                    ))}
                  </div>
                </div>

                <div className="pt-2 border-t flex justify-between items-center text-sm">
                  <span className="text-gray-500 font-medium">Calculated Subtotal:</span>
                  <span className="text-lg font-black text-gray-900">
                    ₹{(Number(selectedProduct.sellingPrice) * quantity).toFixed(2)}
                  </span>
                </div>
              </div>

              {/* Add to Bill & Correction Controls */}
              <div className="space-y-2">
                <button
                  type="button"
                  onClick={handleAddToBill}
                  className="w-full bg-emerald-600 hover:bg-emerald-700 text-white py-3 rounded-xl font-bold text-base transition-colors shadow-sm flex items-center justify-center gap-2"
                >
                  <span>🧾</span>
                  <span>Add {quantity} to Bill (₹{(Number(selectedProduct.sellingPrice) * quantity).toFixed(2)})</span>
                </button>

                <div className="flex justify-between items-center pt-1">
                  <button
                    type="button"
                    onClick={() => {
                      setSelectedProduct(null);
                      setCapturedSnapshot(null);
                      setRecognitionResult(null);
                    }}
                    className="text-xs text-gray-500 hover:text-gray-800 underline"
                  >
                    Wrong item? Clear and Scan Again
                  </button>
                </div>
              </div>
            </div>
          )}

          {/* Empty State */}
          {!selectedProduct && !recognitionResult?.topMatches?.length && (
            <div className="py-12 text-center text-gray-400 space-y-2">
              <span className="text-4xl block">📷</span>
              <p className="text-sm font-medium text-gray-600">No product currently scanned</p>
              <p className="text-xs text-gray-400 max-w-xs mx-auto">
                Hold product packaging in front of the camera and click "Recognize Product Image".
              </p>
            </div>
          )}
        </div>
      </div>
    </div>
  );
}
