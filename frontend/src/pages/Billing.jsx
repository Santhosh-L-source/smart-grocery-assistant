import { useState, useEffect, useRef } from 'react';
import { useLocation } from 'react-router-dom';
import { Html5Qrcode } from 'html5-qrcode';
import api from '../services/api';
import { BackgroundNoiseReducer } from '../utils/audioFilter';

const LANGUAGES = [
  { code: 'en-IN', label: 'English (India)' },
  { code: 'ta-IN', label: 'தமிழ் (Tamil)' },
];

export default function Billing() {
  const [cart, setCart] = useState([]);
  const [discount, setDiscount] = useState('');
  const [search, setSearch] = useState('');
  const [searchResults, setSearchResults] = useState([]);
  const [searching, setSearching] = useState(false);
  const [submitting, setSubmitting] = useState(false);
  const [completedSale, setCompletedSale] = useState(null);
  const [error, setError] = useState('');
  const [notification, setNotification] = useState('');

  // Barcode / Scanner state
  const [barcodeInput, setBarcodeInput] = useState('');
  const [cameraScanning, setCameraScanning] = useState(false);
  const scannerRef = useRef(null);

  // Voice state
  const [voiceListening, setVoiceListening] = useState(false);
  const [voiceTranscript, setVoiceTranscript] = useState('');
  const [voiceLanguage, setVoiceLanguage] = useState('en-IN');
  const [voiceProcessing, setVoiceProcessing] = useState(false);
  const [voiceMatches, setVoiceMatches] = useState(null);
  const recognitionRef = useRef(null);
  const noiseReducerRef = useRef(new BackgroundNoiseReducer());

  const location = useLocation();
  const searchTimeout = useRef(null);

  useEffect(() => {
    if (location.state?.addProduct) {
      const qty = location.state.addQuantity || 1;
      addToCart(location.state.addProduct, qty);
      window.history.replaceState({}, document.title);
    }
    return () => {
      stopCameraScanner();
      stopVoiceListening();
    };
  }, [location.state]);

  // Product text search debounce
  useEffect(() => {
    if (!search.trim()) { setSearchResults([]); return; }
    clearTimeout(searchTimeout.current);
    searchTimeout.current = setTimeout(async () => {
      setSearching(true);
      try {
        const res = await api.get(`/products/search?q=${encodeURIComponent(search)}&size=10`);
        setSearchResults(res.data.data.content);
      } catch { setSearchResults([]); }
      finally { setSearching(false); }
    }, 300);
  }, [search]);

  const showNotification = (msg) => {
    setNotification(msg);
    setTimeout(() => setNotification(''), 4000);
  };

  const addToCart = (product, qty = 1) => {
    const addQuantity = Math.max(1, Number(qty) || 1);
    setCart(prev => {
      const existing = prev.find(item => item.productId === product.id);
      if (existing) {
        return prev.map(item =>
          item.productId === product.id
            ? { ...item, quantity: item.quantity + addQuantity }
            : item
        );
      }
      return [...prev, {
        productId: product.id,
        name: product.name,
        unit: product.unit,
        price: Number(product.sellingPrice),
        stock: Number(product.stockQuantity),
        quantity: addQuantity,
        imageUrl: product.imageUrl,
      }];
    });
    setSearch('');
    setSearchResults([]);
    showNotification(`✓ Added ${addQuantity} x ${product.name} to cart`);
  };

  const updateQuantity = (productId, delta) => {
    setCart(prev => prev.map(item => {
      if (item.productId !== productId) return item;
      const newQty = Math.max(1, item.quantity + delta);
      return { ...item, quantity: newQty };
    }));
  };

  const setQuantity = (productId, qty) => {
    const val = Math.max(1, parseInt(qty) || 1);
    setCart(prev => prev.map(item =>
      item.productId === productId ? { ...item, quantity: val } : item
    ));
  };

  const removeItem = (productId) => {
    setCart(prev => prev.filter(item => item.productId !== productId));
  };

  // ---------------- Barcode Scanning ----------------
  const handleBarcodeSubmit = async (e) => {
    e.preventDefault();
    const code = barcodeInput.trim();
    if (!code) return;
    setBarcodeInput('');
    await lookupAndAddByBarcode(code);
  };

  const lookupAndAddByBarcode = async (code) => {
    setError('');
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
            addToCart(res.data.data.content[0], 1);
            return;
          }
          throw new Error('Not found');
        }
      }
      const product = res.data.data;
      if (product) {
        addToCart(product, 1);
      }
    } catch {
      setError(`No product found matching "${code}".`);
    }
  };

  const startCameraScanner = async () => {
    setError('');
    setCameraScanning(true);

    try {
      const scanner = new Html5Qrcode('billing-scanner-region');
      scannerRef.current = scanner;

      await scanner.start(
        { facingMode: 'environment' },
        { fps: 10, qrbox: { width: 250, height: 250 } },
        async (decodedText) => {
          await lookupAndAddByBarcode(decodedText);
        },
        () => {}
      );
    } catch (err) {
      setCameraScanning(false);
      setError('Camera access denied or unavailable. You can enter or scan the barcode manually below.');
    }
  };

  const stopCameraScanner = async () => {
    if (scannerRef.current) {
      try {
        await scannerRef.current.stop();
      } catch {}
      scannerRef.current = null;
    }
    setCameraScanning(false);
  };

  // ---------------- Voice Adding with Noise Reducer ----------------
  const startVoiceListening = async () => {
    setError('');
    setVoiceTranscript('');
    setVoiceMatches(null);

    const SpeechRecognition = window.SpeechRecognition || window.webkitSpeechRecognition;
    if (!SpeechRecognition) {
      setError('Speech recognition is not supported in this browser. Please use search or barcode scan.');
      return;
    }

    // Initialize hardware DSP background noise reduction
    try {
      await noiseReducerRef.current.start();
    } catch (err) {
      console.warn('Microphone noise filter init:', err);
    }

    const recognition = new SpeechRecognition();
    recognition.lang = voiceLanguage;
    recognition.continuous = false;
    recognition.interimResults = false;

    recognition.onresult = async (event) => {
      const text = event.results[0][0].transcript;
      setVoiceTranscript(text);
      stopVoiceListening();
      await processVoiceBillingCommand(text);
    };

    recognition.onerror = (event) => {
      stopVoiceListening();
      if (event.error === 'no-speech') {
        setError('No speech detected. Please speak closer to microphone.');
      } else if (event.error === 'not-allowed') {
        setError('Microphone permission denied. Please allow microphone access in browser settings.');
      } else if (event.error === 'network') {
        setError('Voice recognition network error. Try again or use manual search.');
      } else {
        setError('Speech error: ' + event.error);
      }
    };

    recognition.onend = () => stopVoiceListening();

    recognitionRef.current = recognition;
    recognition.start();
    setVoiceListening(true);
  };

  const stopVoiceListening = () => {
    if (recognitionRef.current) {
      try { recognitionRef.current.stop(); } catch {}
      recognitionRef.current = null;
    }
    noiseReducerRef.current.stop();
    setVoiceListening(false);
  };

  const processVoiceBillingCommand = async (text) => {
    setVoiceProcessing(true);
    setError('');
    try {
      const res = await api.post('/voice/parse-billing', { transcript: text });
      const data = res.data.data;

      if (!data) {
        setError('Could not interpret voice command.');
        return;
      }

      if (data.productId && !data.ambiguous) {
        // Direct single match
        addToCart({
          id: data.productId,
          name: data.productName,
          sellingPrice: data.sellingPrice,
          stockQuantity: data.stockQuantity,
          unit: data.unit,
        }, data.quantity || 1);
      } else if (data.matches && data.matches.length > 0) {
        // Ambiguous matches: prompt cashier to pick
        setVoiceMatches({
          matches: data.matches,
          quantity: data.quantity || 1,
        });
      } else {
        setError(data.message || `No product found for "${text}".`);
      }
    } catch (err) {
      setError(err.response?.data?.message || 'Failed to process voice command.');
    } finally {
      setVoiceProcessing(false);
    }
  };

  const selectVoiceMatch = (m, qty) => {
    addToCart({
      id: m.id,
      name: m.name,
      sellingPrice: m.currentPrice,
      stockQuantity: m.stockQuantity,
      unit: m.unit,
    }, qty);
    setVoiceMatches(null);
  };

  // ---------------- Sale Submission ----------------
  const subtotal = cart.reduce((sum, item) => sum + item.price * item.quantity, 0);
  const discountAmount = Number(discount) || 0;
  const total = Math.max(0, subtotal - discountAmount);

  const handleSubmit = async () => {
    setError('');
    setSubmitting(true);
    try {
      const res = await api.post('/sales', {
        items: cart.map(item => ({ productId: item.productId, quantity: item.quantity })),
        discount: discountAmount > 0 ? discountAmount : null,
      });
      setCompletedSale(res.data.data);
      setCart([]);
      setDiscount('');
    } catch (err) {
      setError(err.response?.data?.message || 'Failed to complete sale');
    } finally {
      setSubmitting(false);
    }
  };

  if (completedSale) {
    return (
      <div>
        <h1 className="text-2xl font-bold text-gray-800 mb-6">Bill Completed</h1>
        <div className="bg-white rounded-lg shadow p-6 max-w-2xl" id="bill-print">
          <div className="text-center mb-4 border-b pb-4">
            <h2 className="text-xl font-bold">Smart Store</h2>
            <p className="text-sm text-gray-500">Invoice: {completedSale.invoiceNumber}</p>
            <p className="text-sm text-gray-500">{new Date(completedSale.createdAt).toLocaleString()}</p>
          </div>
          <table className="w-full text-sm mb-4">
            <thead className="border-b">
              <tr>
                <th className="text-left py-2">Item</th>
                <th className="text-right py-2">Price</th>
                <th className="text-right py-2">Qty</th>
                <th className="text-right py-2">Subtotal</th>
              </tr>
            </thead>
            <tbody>
              {completedSale.items.map((item, i) => (
                <tr key={i} className="border-b border-gray-100">
                  <td className="py-2">{item.productName}</td>
                  <td className="text-right py-2">&#8377;{Number(item.unitPrice).toFixed(2)}</td>
                  <td className="text-right py-2">{Number(item.quantity)}</td>
                  <td className="text-right py-2">&#8377;{Number(item.subtotal).toFixed(2)}</td>
                </tr>
              ))}
            </tbody>
          </table>
          <div className="border-t pt-3 space-y-1 text-sm">
            <div className="flex justify-between"><span>Subtotal:</span><span>&#8377;{Number(completedSale.totalAmount).toFixed(2)}</span></div>
            {Number(completedSale.discount) > 0 && (
              <div className="flex justify-between text-red-600"><span>Discount:</span><span>-&#8377;{Number(completedSale.discount).toFixed(2)}</span></div>
            )}
            <div className="flex justify-between font-bold text-lg border-t pt-2">
              <span>Total:</span><span>&#8377;{Number(completedSale.finalAmount).toFixed(2)}</span>
            </div>
          </div>
          <div className="flex gap-3 mt-6">
            <button onClick={() => window.print()}
              className="bg-indigo-600 text-white px-4 py-2 rounded-lg hover:bg-indigo-700 text-sm font-medium">
              Print Bill
            </button>
            <button onClick={() => setCompletedSale(null)}
              className="border border-gray-300 px-4 py-2 rounded-lg hover:bg-gray-50 text-sm">
              New Bill
            </button>
          </div>
        </div>
      </div>
    );
  }

  return (
    <div>
      <div className="flex flex-col sm:flex-row justify-between items-start sm:items-center gap-4 mb-6">
        <div>
          <h1 className="text-2xl font-bold text-gray-800">Smart Billing & Checkout</h1>
          <p className="text-xs text-gray-500">Add products via Barcode Scanner, Voice Command, or Name Search</p>
        </div>
        <div className="flex items-center gap-2 bg-emerald-50 border border-emerald-200 px-3 py-1.5 rounded-full text-xs font-medium text-emerald-700">
          <span>🔇</span>
          <span>Background Noise Reducer Active (DSP)</span>
        </div>
      </div>

      {notification && (
        <div className="mb-4 p-3 bg-emerald-50 border border-emerald-200 text-emerald-700 rounded-lg text-sm font-medium flex items-center gap-2">
          <span>{notification}</span>
        </div>
      )}

      {error && (
        <div className="mb-4 p-3 bg-red-50 border border-red-200 text-red-700 rounded-lg text-sm">{error}</div>
      )}

      {/* Voice Ambiguous Selection Modal */}
      {voiceMatches && (
        <div className="mb-4 p-4 bg-amber-50 border border-amber-200 rounded-lg">
          <p className="text-sm font-medium text-amber-800 mb-2">Multiple matching products found. Click to add:</p>
          <div className="grid grid-cols-1 sm:grid-cols-2 gap-2">
            {voiceMatches.matches.map(m => (
              <button
                key={m.id}
                onClick={() => selectVoiceMatch(m, voiceMatches.quantity)}
                className="text-left p-2.5 bg-white border border-amber-300 rounded hover:bg-amber-100 text-sm flex justify-between items-center"
              >
                <span className="font-medium text-gray-800">{m.name}</span>
                <span className="text-gray-600 text-xs">&#8377;{Number(m.currentPrice).toFixed(2)} | Qty: {voiceMatches.quantity}</span>
              </button>
            ))}
          </div>
          <button onClick={() => setVoiceMatches(null)} className="mt-2 text-xs text-amber-700 underline">Cancel</button>
        </div>
      )}

      <div className="grid grid-cols-1 lg:grid-cols-3 gap-6">
        <div className="lg:col-span-2 space-y-4">

          {/* Quick Input Panel: Barcode + Voice + Search */}
          <div className="bg-white rounded-2xl shadow-sm border border-slate-200 p-4 space-y-4">
            
            {/* Mobile-Optimized Action Bar */}
            <div className="grid grid-cols-2 gap-2 border-b border-slate-100 pb-3">
              <button
                type="button"
                onClick={cameraScanning ? stopCameraScanner : startCameraScanner}
                className={`flex items-center justify-center gap-1.5 py-2.5 px-3 rounded-xl text-xs font-bold transition-all shadow-sm ${
                  cameraScanning ? 'bg-red-600 text-white hover:bg-red-700' : 'bg-slate-100 text-slate-800 hover:bg-slate-200 border border-slate-200'
                }`}
              >
                <span>📷</span>
                <span>{cameraScanning ? 'Stop Camera' : 'Scan Barcode'}</span>
              </button>

              <div className="flex gap-1">
                <button
                  type="button"
                  onClick={voiceListening ? stopVoiceListening : startVoiceListening}
                  disabled={voiceProcessing}
                  className={`flex-1 flex items-center justify-center gap-1.5 py-2.5 px-2 rounded-xl text-xs font-bold transition-all shadow-sm ${
                    voiceListening
                      ? 'bg-red-500 text-white animate-pulse'
                      : 'bg-emerald-600 text-white hover:bg-emerald-700'
                  }`}
                >
                  <span>🎤</span>
                  <span>{voiceListening ? 'Listening...' : 'Voice Add'}</span>
                </button>

                <select
                  value={voiceLanguage}
                  onChange={(e) => setVoiceLanguage(e.target.value)}
                  className="px-1.5 py-2 border border-slate-200 rounded-xl text-[11px] bg-slate-50 outline-none focus:ring-1 focus:ring-emerald-500"
                >
                  {LANGUAGES.map(l => (
                    <option key={l.code} value={l.code}>{l.code === 'en-IN' ? 'EN' : 'TA'}</option>
                  ))}
                </select>
              </div>

              {voiceProcessing && (
                <div className="col-span-2 text-center text-xs text-emerald-600 animate-pulse font-medium py-1">
                  Processing voice command...
                </div>
              )}

              {voiceTranscript && !voiceProcessing && (
                <div className="col-span-2 text-center text-xs text-slate-600 italic truncate py-0.5">
                  Heard: "{voiceTranscript}"
                </div>
              )}
            </div>

            {/* Camera Scanner Viewport */}
            {cameraScanning && (
              <div className="bg-gray-900 rounded-lg p-2">
                <div id="billing-scanner-region" className="rounded overflow-hidden" style={{ minHeight: 260 }} />
                <p className="text-center text-xs text-gray-300 mt-2">Point camera at product barcode or QR code</p>
              </div>
            )}

            {/* Dual Input Row: Barcode & Product Search */}
            <div className="grid grid-cols-1 sm:grid-cols-2 gap-3">
              {/* Barcode Quick Entry */}
              <form onSubmit={handleBarcodeSubmit} className="relative">
                <label className="block text-xs font-medium text-gray-600 mb-1">Barcode / QR Quick Entry (Laser / Manual)</label>
                <div className="flex gap-1.5">
                  <input
                    type="text"
                    value={barcodeInput}
                    onChange={(e) => setBarcodeInput(e.target.value)}
                    placeholder="Scan or enter barcode & press Enter..."
                    className="w-full px-3 py-2 border border-gray-300 rounded-lg text-sm outline-none focus:ring-2 focus:ring-indigo-500"
                  />
                  <button type="submit" className="bg-gray-800 text-white px-3 py-2 rounded-lg text-xs font-medium hover:bg-black">
                    Add
                  </button>
                </div>
              </form>

              {/* Product Name Search */}
              <div className="relative">
                <label className="block text-xs font-medium text-gray-600 mb-1">Product Name Search</label>
                <input
                  type="text"
                  value={search}
                  onChange={(e) => setSearch(e.target.value)}
                  placeholder="Type product name (e.g. Egg, Milk)..."
                  className="w-full px-3 py-2 border border-gray-300 rounded-lg text-sm outline-none focus:ring-2 focus:ring-indigo-500"
                />
                {(searchResults.length > 0 || searching) && (
                  <div className="absolute top-full left-0 right-0 bg-white border rounded-lg shadow-lg mt-1 z-10 max-h-60 overflow-y-auto">
                    {searching && <div className="p-3 text-sm text-gray-500">Searching...</div>}
                    {searchResults.map(p => (
                      <button key={p.id} onClick={() => addToCart(p, 1)}
                        className="w-full text-left px-4 py-2 hover:bg-gray-50 text-sm flex justify-between items-center">
                        <span>{p.name}</span>
                        <span className="text-gray-500">&#8377;{Number(p.sellingPrice).toFixed(2)} / {p.unit}</span>
                      </button>
                    ))}
                  </div>
                )}
              </div>
            </div>

            {/* Voice Command Quick Help */}
            <div className="bg-gray-50 p-2.5 rounded-lg border border-gray-200 flex flex-wrap items-center gap-2 text-xs text-gray-600">
              <span className="font-semibold text-gray-700">Voice commands:</span>
              <span className="bg-white px-2 py-0.5 rounded border">"Add 2 eggs"</span>
              <span className="bg-white px-2 py-0.5 rounded border">"1 kg rice"</span>
              <span className="bg-white px-2 py-0.5 rounded border">"2 green milk"</span>
              <span className="bg-white px-2 py-0.5 rounded border text-indigo-700 font-medium">"முட்டை 5"</span>
              <span className="bg-white px-2 py-0.5 rounded border text-indigo-700 font-medium">"அரிசி 2 கிலோ"</span>
            </div>

          </div>

          {/* Cart Table */}
          <div className="bg-white rounded-lg shadow overflow-hidden">
            <div className="px-4 py-3 border-b bg-gray-50 flex justify-between items-center">
              <h2 className="font-semibold text-gray-700 text-sm">Cart Items ({cart.length})</h2>
              {cart.length > 0 && (
                <button onClick={() => setCart([])} className="text-xs text-red-600 hover:underline">
                  Clear Cart
                </button>
              )}
            </div>

            {cart.length === 0 ? (
              <div className="p-8 text-center text-gray-500">
                <span className="text-3xl block mb-2">🛒</span>
                Cart is empty. Scan barcode, speak an item, or search above to add products.
              </div>
            ) : (
              <>
                {/* Mobile Cart Cards (< md) */}
                <div className="md:hidden divide-y divide-slate-100 p-3 space-y-2.5">
                  {cart.map((item) => (
                    <div
                      key={item.productId}
                      className="bg-slate-50 border border-slate-200/80 rounded-xl p-3 flex flex-col gap-2.5 shadow-2xs"
                    >
                      <div className="flex items-center justify-between gap-2">
                        <div className="flex items-center gap-2.5 min-w-0">
                          {item.imageUrl ? (
                            <img
                              src={item.imageUrl}
                              alt={item.name}
                              className="w-11 h-11 object-cover rounded-lg border border-slate-200 bg-white flex-shrink-0"
                            />
                          ) : (
                            <div className="w-11 h-11 bg-white rounded-lg border border-slate-200 flex items-center justify-center text-lg flex-shrink-0 shadow-2xs">
                              📦
                            </div>
                          )}
                          <div className="min-w-0">
                            <div className="font-semibold text-slate-900 text-sm truncate">{item.name}</div>
                            <div className="text-xs text-slate-500 font-medium">
                              &#8377;{item.price.toFixed(2)} / {item.unit}
                            </div>
                          </div>
                        </div>
                        <button
                          type="button"
                          onClick={() => removeItem(item.productId)}
                          className="p-1.5 text-red-500 hover:bg-red-50 rounded-lg text-sm transition-colors"
                          title="Remove item"
                        >
                          🗑️
                        </button>
                      </div>

                      <div className="flex items-center justify-between pt-2 border-t border-slate-200/70">
                        <div className="flex items-center gap-1.5 bg-white border border-slate-300 rounded-lg p-0.5 shadow-2xs">
                          <button
                            type="button"
                            onClick={() => updateQuantity(item.productId, -1)}
                            className="w-7 h-7 flex items-center justify-center text-slate-700 font-bold hover:bg-slate-100 rounded text-base"
                          >
                            -
                          </button>
                          <input
                            type="number"
                            value={item.quantity}
                            min="1"
                            onChange={(e) => setQuantity(item.productId, e.target.value)}
                            className="w-12 text-center text-xs font-bold text-slate-800 outline-none"
                          />
                          <button
                            type="button"
                            onClick={() => updateQuantity(item.productId, 1)}
                            className="w-7 h-7 flex items-center justify-center text-slate-700 font-bold hover:bg-slate-100 rounded text-base"
                          >
                            +
                          </button>
                        </div>

                        <div className="text-right">
                          <span className="text-[10px] uppercase tracking-wider text-slate-400 block font-semibold">Subtotal</span>
                          <span className="text-sm font-bold text-emerald-700">
                            &#8377;{(item.price * item.quantity).toFixed(2)}
                          </span>
                        </div>
                      </div>
                    </div>
                  ))}
                </div>

                {/* Desktop Table (>= md) */}
                <table className="hidden md:table w-full text-sm">
                  <thead className="bg-gray-50 text-gray-600 uppercase text-xs">
                    <tr>
                      <th className="px-4 py-3 text-left">Product</th>
                      <th className="px-4 py-3 text-right">Price</th>
                      <th className="px-4 py-3 text-center">Quantity</th>
                      <th className="px-4 py-3 text-right">Subtotal</th>
                      <th className="px-4 py-3 text-center">Action</th>
                    </tr>
                  </thead>
                  <tbody className="divide-y divide-gray-100">
                    {cart.map((item) => (
                      <tr key={item.productId} className="hover:bg-gray-50">
                        <td className="px-4 py-3">
                          <div className="flex items-center gap-3">
                            {item.imageUrl ? (
                              <img
                                src={item.imageUrl}
                                alt={item.name}
                                className="w-10 h-10 object-cover rounded border border-gray-200 bg-white flex-shrink-0"
                              />
                            ) : (
                              <div className="w-10 h-10 bg-gray-100 rounded border border-gray-200 flex items-center justify-center text-base flex-shrink-0">
                                📦
                              </div>
                            )}
                            <div>
                              <div className="font-medium text-gray-800">{item.name}</div>
                              <div className="text-xs text-gray-500">{item.unit}</div>
                            </div>
                          </div>
                        </td>
                        <td className="px-4 py-3 text-right">&#8377;{item.price.toFixed(2)}</td>
                        <td className="px-4 py-3">
                          <div className="flex items-center justify-center gap-1.5">
                            <button
                              onClick={() => updateQuantity(item.productId, -1)}
                              className="w-7 h-7 border rounded flex items-center justify-center hover:bg-gray-100 font-bold"
                            >
                              -
                            </button>
                            <input
                              type="number"
                              value={item.quantity}
                              min="1"
                              onChange={(e) => setQuantity(item.productId, e.target.value)}
                              className="w-14 text-center border rounded py-1 text-sm font-semibold"
                            />
                            <button
                              onClick={() => updateQuantity(item.productId, 1)}
                              className="w-7 h-7 border rounded flex items-center justify-center hover:bg-gray-100 font-bold"
                            >
                              +
                            </button>
                          </div>
                        </td>
                        <td className="px-4 py-3 text-right font-semibold">
                          &#8377;{(item.price * item.quantity).toFixed(2)}
                        </td>
                        <td className="px-4 py-3 text-center">
                          <button
                            onClick={() => removeItem(item.productId)}
                            className="text-red-600 hover:text-red-800 text-xs font-medium"
                          >
                            Remove
                          </button>
                        </td>
                      </tr>
                    ))}
                  </tbody>
                </table>
              </>
            )}
          </div>
        </div>

        {/* Order Summary Sidebar */}
        <div>
          <div className="bg-white rounded-lg shadow p-6 sticky top-4">
            <h2 className="text-lg font-semibold text-gray-700 mb-4">Bill Summary</h2>
            <div className="space-y-3 text-sm">
              <div className="flex justify-between">
                <span className="text-gray-600">Total Units:</span>
                <span className="font-medium">{cart.reduce((s, i) => s + i.quantity, 0)}</span>
              </div>
              <div className="flex justify-between">
                <span className="text-gray-600">Subtotal:</span>
                <span className="font-medium">&#8377;{subtotal.toFixed(2)}</span>
              </div>
              <div>
                <label className="text-gray-600 text-xs block mb-1">Discount (&#8377;)</label>
                <input type="number" value={discount}
                  onChange={(e) => setDiscount(e.target.value)}
                  min="0" step="0.01" placeholder="0.00"
                  className="w-full px-3 py-2 border border-gray-300 rounded-lg text-sm outline-none focus:ring-2 focus:ring-indigo-500" />
              </div>
              <div className="flex justify-between font-bold text-lg border-t pt-3">
                <span>Final Total:</span>
                <span className="text-indigo-600">&#8377;{total.toFixed(2)}</span>
              </div>
            </div>
            <button onClick={handleSubmit}
              disabled={cart.length === 0 || submitting}
              className="w-full mt-6 bg-green-600 text-white py-3 rounded-lg hover:bg-green-700 text-sm font-bold shadow-md disabled:opacity-50 transition-colors">
              {submitting ? 'Generating Invoice...' : 'Complete & Print Bill'}
            </button>
          </div>
        </div>
      </div>

      {/* Mobile Sticky Checkout Bar */}
      {cart.length > 0 && !completedSale && (
        <div className="md:hidden fixed bottom-14 left-0 right-0 z-30 px-4 py-2.5 bg-slate-900/98 text-white border-t border-slate-800 shadow-2xl flex items-center justify-between backdrop-blur-md">
          <div>
            <div className="text-[11px] text-slate-400 font-medium">
              {cart.reduce((s, i) => s + i.quantity, 0)} items in cart
            </div>
            <div className="text-base font-extrabold text-emerald-400 leading-tight">
              &#8377;{total.toFixed(2)}
            </div>
          </div>
          <button
            type="button"
            onClick={handleSubmit}
            disabled={submitting}
            className="bg-emerald-500 hover:bg-emerald-600 text-slate-950 font-bold text-xs py-2 px-4 rounded-xl shadow-md transition-all active:scale-95 disabled:opacity-50"
          >
            {submitting ? 'Generating...' : 'Complete & Bill ➔'}
          </button>
        </div>
      )}
    </div>
  );
}
