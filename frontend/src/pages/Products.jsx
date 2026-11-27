import { useState, useEffect, useCallback, useRef } from 'react';
import { Link, useNavigate } from 'react-router-dom';
import { useAuth } from '../context/AuthContext';
import api from '../services/api';
import { BackgroundNoiseReducer } from '../utils/audioFilter';

const SAMPLE_VOICE_COMMANDS = {
  'en-IN': [
    'Add Milk Bread price 45 pack',
    'Add Atta price 65 kg',
    'Add Tata Salt price 28',
    'Add Butter price 55',
  ],
  'ta-IN': [
    'முட்டை விலை 8 ரூபாய்',
    'அரிசி விலை கிலோ 65 ரூபாய்',
    'கோதுமை மாவு விலை 65 கிலோ',
    'பால் விலை 30 லிட்டர்',
  ],
};

function ProductThumb({ src, name, size = 'w-12 h-12' }) {
  const [error, setError] = useState(false);
  if (!src || error) {
    return (
      <div className={`${size} bg-slate-100 rounded-lg border border-slate-200 flex items-center justify-center text-xl flex-shrink-0 shadow-2xs`}>
        📦
      </div>
    );
  }
  return (
    <img
      src={src}
      alt={name}
      onError={() => setError(true)}
      className={`${size} object-cover rounded-lg border border-slate-200 bg-white flex-shrink-0`}
    />
  );
}

export default function Products() {
  const navigate = useNavigate();
  const { user } = useAuth();
  const isAdmin = user?.role === 'ADMIN';
  const [products, setProducts] = useState([]);
  const [search, setSearch] = useState('');
  const [page, setPage] = useState(0);
  const [totalPages, setTotalPages] = useState(0);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState('');
  const [successMsg, setSuccessMsg] = useState('');

  // Voice Add Product Modal State
  const [showVoiceModal, setShowVoiceModal] = useState(false);
  const [voiceLanguage, setVoiceLanguage] = useState('en-IN');
  const [voiceListening, setVoiceListening] = useState(false);
  const [voiceProcessing, setVoiceProcessing] = useState(false);
  const [voiceSaving, setVoiceSaving] = useState(false);
  const [voiceTranscript, setVoiceTranscript] = useState('');
  const [voiceError, setVoiceError] = useState('');
  const [parsedProduct, setParsedProduct] = useState(null);

  const recognitionRef = useRef(null);
  const noiseReducerRef = useRef(new BackgroundNoiseReducer());

  const fetchProducts = useCallback(async () => {
    setLoading(true);
    setError('');
    try {
      const endpoint = search.trim()
        ? `/products/search?q=${encodeURIComponent(search)}&page=${page}&size=20`
        : `/products?page=${page}&size=20`;
      const res = await api.get(endpoint);
      const data = res.data.data;
      setProducts(data.content);
      setTotalPages(data.totalPages);
    } catch (err) {
      setError(err.response?.data?.message || 'Failed to load products');
    } finally {
      setLoading(false);
    }
  }, [search, page]);

  useEffect(() => {
    fetchProducts();
  }, [fetchProducts]);

  useEffect(() => {
    setPage(0);
  }, [search]);

  useEffect(() => {
    return () => {
      stopVoiceListening();
    };
  }, []);

  const handleDeactivate = async (id, name) => {
    if (!window.confirm(`Deactivate "${name}"? This will hide it from active products.`)) return;
    try {
      await api.delete(`/products/${id}`);
      setSuccessMsg(`"${name}" deactivated successfully`);
      setTimeout(() => setSuccessMsg(''), 3000);
      fetchProducts();
    } catch (err) {
      setError(err.response?.data?.message || 'Failed to deactivate product');
    }
  };

  // Voice Recognition Controls
  const startVoiceListening = async () => {
    setVoiceError('');
    setParsedProduct(null);
    setVoiceTranscript('');

    const SpeechRecognition = window.SpeechRecognition || window.webkitSpeechRecognition;
    if (!SpeechRecognition) {
      setVoiceError('Speech recognition is not supported in this browser. Please use the Add Product form.');
      return;
    }

    try {
      await noiseReducerRef.current.start();
    } catch (err) {
      console.warn('Noise reducer warning:', err);
    }

    const recognition = new SpeechRecognition();
    recognition.lang = voiceLanguage;
    recognition.continuous = false;
    recognition.interimResults = false;

    recognition.onresult = async (event) => {
      const text = event.results[0][0].transcript;
      setVoiceTranscript(text);
      stopVoiceListening();
      await processVoiceCommand(text);
    };

    recognition.onerror = (event) => {
      stopVoiceListening();
      if (event.error === 'no-speech') {
        setVoiceError('No speech detected. Please speak closer to microphone.');
      } else if (event.error === 'not-allowed') {
        setVoiceError('Microphone permission denied. Please allow microphone in browser.');
      } else {
        setVoiceError(`Voice error (${event.error}). You can also click sample chips.`);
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

  const processVoiceCommand = async (text) => {
    setVoiceProcessing(true);
    setVoiceError('');
    try {
      const res = await api.post('/voice/parse-product', { transcript: text });
      const data = res.data.data;
      if (!data || !data.success) {
        setVoiceError(data?.message || 'Could not understand product details. Please try speaking product name and price.');
        return;
      }
      setParsedProduct(data);
    } catch (err) {
      setVoiceError(err.response?.data?.message || 'Failed to interpret voice command.');
    } finally {
      setVoiceProcessing(false);
    }
  };

  const saveParsedProduct = async () => {
    if (!parsedProduct) return;
    setVoiceSaving(true);
    setVoiceError('');

    const payload = {
      name: parsedProduct.name,
      brand: null,
      category: null,
      description: null,
      sellingPrice: Number(parsedProduct.sellingPrice),
      stockQuantity: 0,
      unit: parsedProduct.unit || 'PIECE',
      barcode: null,
      qrCode: null,
    };

    try {
      await api.post('/products', payload);
      setShowVoiceModal(false);
      setParsedProduct(null);
      setSuccessMsg(`"${payload.name}" successfully created and added to inventory!`);
      setTimeout(() => setSuccessMsg(''), 4000);
      fetchProducts();
    } catch (err) {
      setVoiceError(err.response?.data?.message || 'Failed to save product to inventory.');
    } finally {
      setVoiceSaving(false);
    }
  };

  const openInForm = () => {
    if (!parsedProduct) return;
    setShowVoiceModal(false);
    navigate('/products/new', { state: { voiceProduct: parsedProduct } });
  };

  return (
    <div>
      <div className="flex flex-wrap justify-between items-center mb-6 gap-3">
        <h1 className="text-2xl font-bold text-gray-800">Products</h1>

        {isAdmin && (
          <div className="flex items-center gap-3">
            <button
              onClick={() => {
                setShowVoiceModal(true);
                setParsedProduct(null);
                setVoiceError('');
                setVoiceTranscript('');
              }}
              className="flex items-center gap-1.5 bg-emerald-600 hover:bg-emerald-700 text-white px-4 py-2 rounded-lg transition-colors text-sm font-medium shadow-sm"
            >
              <span>🎙️</span>
              <span>Add by Voice</span>
            </button>

            <Link
              to="/products/new"
              className="bg-indigo-600 text-white px-4 py-2 rounded-lg hover:bg-indigo-700 transition-colors text-sm font-medium"
            >
              + Add Product
            </Link>
          </div>
        )}
      </div>

      {successMsg && (
        <div className="mb-4 p-3 bg-green-50 border border-green-200 text-green-700 rounded-lg text-sm">
          {successMsg}
        </div>
      )}
      {error && (
        <div className="mb-4 p-3 bg-red-50 border border-red-200 text-red-700 rounded-lg text-sm">
          {error}
        </div>
      )}

      <div className="mb-4">
        <input
          type="text"
          placeholder="Search products by name..."
          value={search}
          onChange={(e) => setSearch(e.target.value)}
          className="w-full px-4 py-2 border border-gray-300 rounded-lg focus:ring-2 focus:ring-indigo-500 focus:border-transparent outline-none text-sm"
        />
      </div>

      <div className="bg-white rounded-lg shadow overflow-hidden">
        {loading ? (
          <div className="p-8 text-center text-gray-500">Loading...</div>
        ) : products.length === 0 ? (
          <div className="p-8 text-center text-gray-500">
            {search ? 'No products match your search.' : 'No products yet. Add your first product!'}
          </div>
        ) : (
          <div>
            {/* Mobile Cards View (< md) */}
            <div className="md:hidden divide-y divide-slate-100 p-2 space-y-2">
              {products.map((p) => (
                <div key={p.id} className="bg-slate-50 border border-slate-200/80 rounded-xl p-3 flex items-center justify-between gap-3 shadow-2xs">
                  <div className="flex items-center gap-3 min-w-0">
                    <ProductThumb src={p.imageUrl} name={p.name} size="w-12 h-12" />
                    <div className="min-w-0">
                      <div className="font-semibold text-slate-900 text-sm truncate">{p.name}</div>
                      <div className="text-xs text-slate-500 font-medium">{p.unit}</div>
                      <div className="text-sm font-bold text-emerald-700">&#8377;{Number(p.sellingPrice).toFixed(2)}</div>
                    </div>
                  </div>
                  <div className="flex flex-col gap-1 items-end flex-shrink-0">
                    <button
                      onClick={() => navigate('/billing', { state: { addProduct: p, addQuantity: 1 } })}
                      className="px-2.5 py-1 bg-emerald-600 text-white rounded-lg text-xs font-semibold hover:bg-emerald-700 shadow-2xs"
                    >
                      + Bill
                    </button>
                    {isAdmin && (
                      <div className="flex gap-2 text-[11px]">
                        <Link to={`/products/${p.id}/edit`} className="text-indigo-600 font-medium">Edit</Link>
                        <button onClick={() => handleDeactivate(p.id, p.name)} className="text-red-500 font-medium">Del</button>
                      </div>
                    )}
                  </div>
                </div>
              ))}
            </div>

            {/* Desktop Table (>= md) */}
            <div className="hidden md:block overflow-x-auto">
              <table className="w-full text-sm">
                <thead className="bg-gray-50 text-gray-600 uppercase text-xs">
                  <tr>
                    <th className="px-4 py-3 text-left">Name</th>
                    <th className="px-4 py-3 text-right">Price</th>
                    <th className="px-4 py-3 text-left">Unit</th>
                    {isAdmin && <th className="px-4 py-3 text-center">Actions</th>}
                  </tr>
                </thead>
                <tbody className="divide-y divide-gray-100">
                  {products.map((p) => (
                    <tr key={p.id} className="hover:bg-gray-50">
                      <td className="px-4 py-3 font-medium text-gray-800">
                        <div className="flex items-center gap-3">
                          <ProductThumb src={p.imageUrl} name={p.name} size="w-9 h-9" />
                          <span>{p.name}</span>
                        </div>
                      </td>
                      <td className="px-4 py-3 text-right font-medium">&#8377;{Number(p.sellingPrice).toFixed(2)}</td>
                      <td className="px-4 py-3 text-gray-600">{p.unit}</td>
                      {isAdmin && (
                        <td className="px-4 py-3 text-center space-x-2">
                          <Link
                            to={`/products/${p.id}/edit`}
                            className="text-indigo-600 hover:text-indigo-800 text-xs font-medium"
                          >
                            Edit
                          </Link>
                          <button
                            onClick={() => handleDeactivate(p.id, p.name)}
                            className="text-red-600 hover:text-red-800 text-xs font-medium"
                          >
                            Deactivate
                          </button>
                        </td>
                      )}
                    </tr>
                  ))}
                </tbody>
              </table>
            </div>
          </div>
        )}

        {totalPages > 1 && (
          <div className="flex justify-center items-center gap-4 py-4 border-t border-gray-100">
            <button
              onClick={() => setPage((p) => Math.max(0, p - 1))}
              disabled={page === 0}
              className="px-3 py-1 text-sm border rounded disabled:opacity-50 disabled:cursor-not-allowed hover:bg-gray-50"
            >
              Previous
            </button>
            <span className="text-sm text-gray-600">
              Page {page + 1} of {totalPages}
            </span>
            <button
              onClick={() => setPage((p) => Math.min(totalPages - 1, p + 1))}
              disabled={page >= totalPages - 1}
              className="px-3 py-1 text-sm border rounded disabled:opacity-50 disabled:cursor-not-allowed hover:bg-gray-50"
            >
              Next
            </button>
          </div>
        )}
      </div>

      {/* Voice Add Product Modal */}
      {showVoiceModal && (
        <div className="fixed inset-0 z-50 flex items-center justify-center bg-black/50 p-4">
          <div className="bg-white rounded-xl shadow-xl max-w-lg w-full p-6 relative">
            <button
              onClick={() => {
                stopVoiceListening();
                setShowVoiceModal(false);
              }}
              className="absolute top-4 right-4 text-gray-400 hover:text-gray-700 text-lg font-bold"
            >
              ✕
            </button>

            <div className="flex items-center gap-2 mb-2">
              <span className="text-2xl">🎙️</span>
              <h2 className="text-xl font-bold text-gray-800">Add Product by Voice</h2>
            </div>
            <p className="text-xs text-gray-500 mb-4">
              Speak the product name and price in English or Tamil (e.g. &ldquo;Add Milk Bread 45&rdquo;). Description and stock are not required.
            </p>

            {/* Language & Noise Reducer Bar */}
            <div className="flex items-center justify-between bg-gray-50 p-2.5 rounded-lg border border-gray-200 mb-4 text-xs">
              <div className="flex items-center gap-2">
                <span className="text-gray-600 font-medium">Language:</span>
                <select
                  value={voiceLanguage}
                  onChange={(e) => setVoiceLanguage(e.target.value)}
                  className="bg-white border border-gray-300 rounded px-2 py-1 text-xs text-gray-800 outline-none"
                >
                  <option value="en-IN">English (India)</option>
                  <option value="ta-IN">தமிழ் (Tamil)</option>
                </select>
              </div>
              <span className="text-emerald-700 bg-emerald-50 px-2 py-0.5 rounded font-medium border border-emerald-200">
                DSP Noise Filter On
              </span>
            </div>

            {/* Microphone Button */}
            <div className="flex flex-col items-center justify-center my-4">
              <button
                type="button"
                onClick={voiceListening ? stopVoiceListening : startVoiceListening}
                disabled={voiceProcessing || voiceSaving}
                className={`w-16 h-16 rounded-full flex items-center justify-center text-2xl transition-all shadow-md ${
                  voiceListening
                    ? 'bg-red-600 text-white animate-pulse ring-4 ring-red-200'
                    : 'bg-indigo-600 hover:bg-indigo-700 text-white'
                }`}
              >
                {voiceListening ? '⏹️' : '🎙️'}
              </button>
              <span className="text-xs font-medium text-gray-600 mt-2">
                {voiceListening
                  ? 'Listening... Click to stop'
                  : voiceProcessing
                  ? 'Interpreting voice details...'
                  : 'Click microphone to speak'}
              </span>
            </div>

            {voiceTranscript && (
              <div className="mb-4 p-2.5 bg-indigo-50 border border-indigo-100 rounded-lg text-xs text-indigo-900">
                <span className="font-semibold">Transcript:</span> &ldquo;{voiceTranscript}&rdquo;
              </div>
            )}

            {voiceError && (
              <div className="mb-4 p-2.5 bg-red-50 border border-red-200 text-red-700 rounded-lg text-xs">
                {voiceError}
              </div>
            )}

            {/* Clickable Quick Examples */}
            <div className="mb-4 p-2.5 bg-gray-50 rounded-lg text-xs">
              <span className="font-medium text-gray-600 block mb-1.5">💡 Or click an example command:</span>
              <div className="flex flex-col gap-1">
                {SAMPLE_VOICE_COMMANDS[voiceLanguage].slice(0, 3).map((cmd, idx) => (
                  <button
                    key={idx}
                    type="button"
                    onClick={() => {
                      setVoiceTranscript(cmd);
                      processVoiceCommand(cmd);
                    }}
                    className="bg-white hover:bg-indigo-50 border border-gray-200 text-gray-700 px-2.5 py-1 rounded text-left text-xs transition-colors"
                  >
                    &ldquo;{cmd}&rdquo;
                  </button>
                ))}
              </div>
            </div>

            {/* Parsed Product Preview Card */}
            {parsedProduct && (
              <div className="p-4 bg-emerald-50 border border-emerald-200 rounded-lg mb-5 text-xs">
                <div className="flex items-center justify-between mb-2">
                  <span className="font-bold text-emerald-800 text-sm">Recognized Product Details</span>
                  <span className="bg-emerald-200 text-emerald-900 px-2 py-0.5 rounded font-medium text-[10px]">Ready</span>
                </div>
                <div className="grid grid-cols-2 gap-2 text-gray-700">
                  <div className="col-span-2"><span className="font-medium text-gray-500">Name:</span> <span className="font-semibold text-sm">{parsedProduct.name}</span></div>
                  <div><span className="font-medium text-gray-500">Price:</span> <span className="font-semibold text-emerald-700 text-sm">&#8377;{parsedProduct.sellingPrice}</span></div>
                  <div><span className="font-medium text-gray-500">Unit:</span> {parsedProduct.unit}</div>
                </div>

                <div className="flex gap-2 mt-4">
                  <button
                    type="button"
                    onClick={saveParsedProduct}
                    disabled={voiceSaving}
                    className="flex-1 bg-emerald-600 hover:bg-emerald-700 text-white font-medium py-2 rounded text-xs transition-colors"
                  >
                    {voiceSaving ? 'Saving...' : '✓ Save to Catalog'}
                  </button>
                  <button
                    type="button"
                    onClick={openInForm}
                    className="bg-white hover:bg-gray-100 text-gray-700 border border-gray-300 font-medium px-3 py-2 rounded text-xs transition-colors"
                  >
                    ✏️ Open in Form
                  </button>
                </div>
              </div>
            )}

            <div className="flex justify-end pt-2 border-t border-gray-100">
              <button
                type="button"
                onClick={() => {
                  stopVoiceListening();
                  setShowVoiceModal(false);
                }}
                className="px-4 py-1.5 border border-gray-300 text-gray-700 rounded-lg hover:bg-gray-50 text-xs"
              >
                Close
              </button>
            </div>
          </div>
        </div>
      )}
    </div>
  );
}
