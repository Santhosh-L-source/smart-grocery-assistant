import { useState, useRef, useEffect } from 'react';
import { useNavigate } from 'react-router-dom';
import api from '../services/api';
import { useLanguage } from '../context/LanguageContext';


const LANGUAGES = [
  { code: 'en-IN', label: 'English (India)' },
  { code: 'ta-IN', label: 'தமிழ் (Tamil)' },
];

const EXAMPLES = {
  'en-IN': [
    'Egg rate is 8 rupees today',
    'Update rice price to 65 rupees per kg',
    'Add new product Milk Bread price 45 pack',
    'Add product Atta price 65 kg',
    'Green milk price increased to 30',
    'Change tomato price to 40 rupees',
  ],
  'ta-IN': [
    'முட்டை விலை இன்னைக்கு 8 ரூபாய்',
    'அரிசி விலை கிலோ 65 ரூபாய்',
    'கோதுமை மாவு விலை 65 கிலோ',
    'தக்காளி விலை 40 ரூபாய்',
    'பச்சை பால் விலை 30',
    'muttai rate 8 rupees',
  ],
};

export default function VoiceAssistant() {
  const navigate = useNavigate();
  const [listening, setListening] = useState(false);
  const [transcript, setTranscript] = useState('');
  const [manualText, setManualText] = useState('');
  const [parseResult, setParseResult] = useState(null);
  const [loading, setLoading] = useState(false);
  const [error, setError] = useState('');
  const [success, setSuccess] = useState('');
  const { speechLang: language, setSpeechLang: setLanguage, tr } = useLanguage();
  const [noiseReduction, setNoiseReduction] = useState(false);
  const [cleanedAudioUrl, setCleanedAudioUrl] = useState(null);
  const [recording, setRecording] = useState(false);
  const recognitionRef = useRef(null);
  const mediaRecorderRef = useRef(null);
  const audioChunksRef = useRef([]);

  useEffect(() => {
    return () => {
      stopListening();
      if (cleanedAudioUrl) URL.revokeObjectURL(cleanedAudioUrl);
    };
  }, []);

  const sendForNoiseReduction = async (audioBlob) => {
    try {
      const formData = new FormData();
      formData.append('file', audioBlob, 'recording.wav');
      const res = await api.post('/voice/reduce-noise', formData, {
        headers: { 'Content-Type': 'multipart/form-data' },
        responseType: 'blob',
      });
      if (cleanedAudioUrl) URL.revokeObjectURL(cleanedAudioUrl);
      const url = URL.createObjectURL(res.data);
      setCleanedAudioUrl(url);
    } catch {
      // Non-critical — transcript still works without cleaned audio
    }
  };

  const startListening = async () => {
    setError('');
    setSuccess('');
    setParseResult(null);
    setCleanedAudioUrl(null);

    const SpeechRecognition = window.SpeechRecognition || window.webkitSpeechRecognition;
    if (!SpeechRecognition) {
      setError('Voice recognition is not supported in this browser/WebView. Open in Chrome or use your keyboard mic in the text box below.');
      return;
    }

    if (noiseReduction) {
      try {
        const stream = await navigator.mediaDevices.getUserMedia({ audio: true });
        const mediaRecorder = new MediaRecorder(stream);
        audioChunksRef.current = [];
        mediaRecorder.ondataavailable = (e) => {
          if (e.data.size > 0) audioChunksRef.current.push(e.data);
        };
        mediaRecorder.onstop = () => {
          stream.getTracks().forEach((t) => t.stop());
          if (audioChunksRef.current.length > 0) {
            const blob = new Blob(audioChunksRef.current, { type: 'audio/webm' });
            sendForNoiseReduction(blob);
          }
        };
        mediaRecorder.start();
        mediaRecorderRef.current = mediaRecorder;
        setRecording(true);
      } catch {
        // If mic access fails here, SpeechRecognition will handle the error
      }
    }

    const recognition = new SpeechRecognition();
    recognition.lang = language;
    recognition.continuous = false;
    recognition.interimResults = true;

    recognition.onresult = (event) => {
      const result = event.results?.[0];
      const text = result?.[0]?.transcript || '';
      setTranscript(text);
      if (result?.isFinal) {
        stopListening();
        if (text.trim()) {
          parseCommand(text);
        }
      }
    };

    recognition.onerror = (event) => {
      stopListening();
      if (event.error === 'no-speech') {
        setError('No speech detected. Please speak closer to the microphone.');
      } else if (event.error === 'not-allowed') {
        setError('Microphone permission was denied. Please allow microphone access in browser settings.');
      } else if (event.error === 'network') {
        setError('Browser voice recognition encountered a network issue. You can click any example below or type in Tamil/English.');
      } else {
        setError('Speech recognition notice (' + event.error + '). You can also click any example below or type.');
      }
    };

    recognition.onend = () => stopListening();

    recognitionRef.current = recognition;
    recognition.start();
    setListening(true);
  };

  const stopListening = () => {
    if (recognitionRef.current) {
      try { recognitionRef.current.stop(); } catch {}
      recognitionRef.current = null;
    }
    if (mediaRecorderRef.current && mediaRecorderRef.current.state !== 'inactive') {
      try { mediaRecorderRef.current.stop(); } catch {}
      mediaRecorderRef.current = null;
    }
    setRecording(false);
    setListening(false);
  };

  const parseCommand = async (text) => {
    setLoading(true);
    setError('');
    setParseResult(null);

    // If command clearly asks to add/create a new product, we can query parse-product directly
    const isNewProductIntent = /(?:add|create|new|புதிய)\s*(?:product|item|பொருள்)/i.test(text);

    try {
      if (isNewProductIntent) {
        const res = await api.post('/voice/parse-product', { transcript: text });
        const data = res.data.data;
        if (data && data.success) {
          setParseResult({
            productName: data.name,
            newPrice: data.sellingPrice,
            unit: data.unit,
            action: 'ADD_PRODUCT',
            message: `Recognized new product: ${data.name} at ₹${data.sellingPrice} (${data.unit}). Would you like to create it?`,
          });
          return;
        }
      }

      const res = await api.post('/voice/parse', { transcript: text });
      setParseResult(res.data.data);
    } catch (err) {
      setError(err.response?.data?.message || 'Failed to parse voice command');
    } finally {
      setLoading(false);
    }
  };

  const handleManualSubmit = (e) => {
    e.preventDefault();
    if (!manualText.trim()) return;
    setTranscript(manualText);
    parseCommand(manualText);
  };

  const confirmUpdate = async (productId, newPrice) => {
    setLoading(true);
    setError('');
    try {
      await api.post('/voice/confirm-price-update', { productId, newPrice });
      setSuccess('Price updated successfully!');
      setParseResult(null);
      setTranscript('');
      setManualText('');
      setTimeout(() => setSuccess(''), 3000);
    } catch (err) {
      setError(err.response?.data?.message || 'Failed to update price');
    } finally {
      setLoading(false);
    }
  };

  const createProductDirectly = async () => {
    if (!parseResult) return;
    setLoading(true);
    setError('');
    try {
      const payload = {
        name: parseResult.productName,
        brand: parseResult.brand || null,
        category: parseResult.category || 'Groceries',
        sellingPrice: Number(parseResult.newPrice),
        stockQuantity: 0,
        unit: parseResult.unit || 'PIECE',
        barcode: null,
        qrCode: null,
      };
      await api.post('/products', payload);
      setSuccess(`Product "${payload.name}" created and added to inventory!`);
      setParseResult(null);
      setTranscript('');
      setManualText('');
      setTimeout(() => setSuccess(''), 4000);
    } catch (err) {
      setError(err.response?.data?.message || 'Failed to create product');
    } finally {
      setLoading(false);
    }
  };

  const navigateToProductForm = () => {
    if (!parseResult) return;
    navigate('/products/new', {
      state: {
        voiceProduct: {
          name: parseResult.productName,
          sellingPrice: parseResult.newPrice,
          unit: parseResult.unit || 'PIECE',
          stockQuantity: parseResult.stockQuantity || 10,
          brand: parseResult.brand || '',
          category: parseResult.category || 'Groceries',
          transcript,
        },
      },
    });
  };

  const selectProduct = (match) => {
    setParseResult(prev => ({
      ...prev,
      productId: match.id,
      currentPrice: match.currentPrice,
      ambiguous: false,
      matches: null,
      message: `Update ${match.name} price from ₹${match.currentPrice} to ₹${prev.newPrice}?`,
    }));
  };

  return (
    <div>
      <div className="flex justify-between items-center mb-6">
        <h1 className="text-2xl font-bold text-gray-800">{tr('Voice Assistant', 'குரல் உதவியாளர்')}</h1>
        <label className="flex items-center gap-2 cursor-pointer select-none">
          <span className="text-xs font-medium text-gray-600">{tr('Server Noise Reduction', 'இரைச்சல் குறைப்பு')}</span>
          <div className="relative">
            <input type="checkbox" checked={noiseReduction} onChange={(e) => setNoiseReduction(e.target.checked)} className="sr-only peer" />
            <div className="w-9 h-5 bg-gray-300 rounded-full peer-checked:bg-emerald-500 transition-colors" />
            <div className="absolute top-0.5 left-0.5 w-4 h-4 bg-white rounded-full shadow peer-checked:translate-x-4 transition-transform" />
          </div>
        </label>
      </div>

      {success && (
        <div className="mb-4 p-3 bg-green-50 border border-green-200 text-green-700 rounded-lg text-sm">{success}</div>
      )}
      {error && (
        <div className="mb-4 p-3 bg-red-50 border border-red-200 text-red-700 rounded-lg text-sm">{error}</div>
      )}

      <div className="grid grid-cols-1 lg:grid-cols-2 gap-6">
        <div className="space-y-4">
          <div className="bg-white rounded-lg shadow p-6">
            <h2 className="text-lg font-semibold text-gray-700 mb-4">{tr('Voice Input', 'குரல் உள்ளீடு')}</h2>
            <div className="mb-4 flex items-center justify-between">
              <div>
                <label className="block text-sm text-gray-600 mb-1.5">Language / மொழி</label>
                <div className="inline-flex items-center bg-gray-100 rounded-lg p-1 border border-gray-200" role="group" aria-label="Voice Language">
                  <button
                    type="button"
                    onClick={() => setLanguage('en-IN')}
                    className={`px-3 py-1.5 text-xs font-semibold rounded-md transition-colors ${
                      language === 'en-IN'
                        ? 'bg-indigo-600 text-white shadow-sm'
                        : 'text-gray-600 hover:text-gray-900'
                    }`}
                  >
                    English (en-IN)
                  </button>
                  <button
                    type="button"
                    onClick={() => setLanguage('ta-IN')}
                    className={`px-3 py-1.5 text-xs font-semibold rounded-md transition-colors ${
                      language === 'ta-IN'
                        ? 'bg-indigo-600 text-white shadow-sm'
                        : 'text-gray-600 hover:text-gray-900'
                    }`}
                  >
                    தமிழ் (ta-IN)
                  </button>
                </div>
              </div>
            </div>
            <div className="text-center">
              <button
                onClick={listening ? stopListening : startListening}
                disabled={loading}
                className={`w-20 h-20 rounded-full text-3xl transition-colors shadow-lg ${
                  listening
                    ? 'bg-red-500 hover:bg-red-600 text-white animate-pulse'
                    : 'bg-indigo-600 hover:bg-indigo-700 text-white'
                } disabled:opacity-50`}
              >
                🎤
              </button>
              <p className="mt-3 text-sm text-gray-500">
                {listening ? (recording ? 'Listening (recording for server noise reduction)...' : 'Listening... Speak now') : 'Click to start speaking'}
              </p>
            </div>
            {transcript && (
              <div className="mt-4 p-3 bg-gray-50 rounded-lg">
                <p className="text-xs text-gray-500 mb-1">Heard:</p>
                <p className="text-sm text-gray-800 font-medium">&ldquo;{transcript}&rdquo;</p>
              </div>
            )}
            {cleanedAudioUrl && (
              <div className="mt-3 p-3 bg-emerald-50 border border-emerald-200 rounded-lg">
                <p className="text-xs text-emerald-700 font-medium mb-2">Cleaned Audio (150–3500 Hz bandpass + noise gate):</p>
                <audio controls src={cleanedAudioUrl} className="w-full h-8" />
              </div>
            )}
          </div>

          <div className="bg-white rounded-lg shadow p-6">
            <h2 className="text-lg font-semibold text-gray-700 mb-4">Manual Text Input</h2>
            <form onSubmit={handleManualSubmit} className="space-y-3">
              <input
                type="text"
                value={manualText}
                onChange={(e) => setManualText(e.target.value)}
                placeholder='e.g. "Add product Bread price 40 stock 25" or "முட்டை விலை 8 ரூபாய்"'
                className="w-full px-3 py-2 border border-gray-300 rounded-lg text-sm outline-none focus:ring-2 focus:ring-indigo-500"
              />
              <button type="submit" disabled={loading}
                className="bg-indigo-600 text-white px-4 py-2 rounded-lg hover:bg-indigo-700 text-sm font-medium disabled:opacity-50">
                Parse Command
              </button>
            </form>
            <div className="mt-4">
              <p className="text-xs text-gray-500 mb-2">Clickable Examples ({language === 'ta-IN' ? 'Tamil / Tanglish' : 'English'}):</p>
              <div className="space-y-1.5">
                {(EXAMPLES[language] || EXAMPLES['en-IN']).map((ex, i) => (
                  <button
                    key={i}
                    type="button"
                    onClick={() => {
                      setManualText(ex);
                      setTranscript(ex);
                      parseCommand(ex);
                    }}
                    className="w-full text-left text-xs text-indigo-600 hover:text-indigo-800 bg-indigo-50 hover:bg-indigo-100 p-2 rounded transition-colors"
                  >
                    &ldquo;{ex}&rdquo;
                  </button>
                ))}
              </div>
            </div>
          </div>
        </div>

        <div className="bg-white rounded-lg shadow p-6">
          <h2 className="text-lg font-semibold text-gray-700 mb-4">Result</h2>

          {loading && <p className="text-gray-500 text-center py-4">Processing with Groq AI...</p>}

          {parseResult && !loading && (
            <div className="space-y-4">
              {parseResult.message && (
                <div className={`p-3 rounded-lg text-sm ${
                  parseResult.action === 'ADD_PRODUCT'
                    ? 'bg-purple-50 border border-purple-200 text-purple-800'
                    : parseResult.ambiguous
                    ? 'bg-yellow-50 border border-yellow-200 text-yellow-700'
                    : 'bg-blue-50 border border-blue-200 text-blue-700'
                }`}>
                  {parseResult.message}
                </div>
              )}

              {parseResult.productName && (
                <div className="text-sm space-y-1 p-3 bg-gray-50 rounded-lg">
                  <p><span className="text-gray-500 font-medium">Product:</span> {parseResult.productName}</p>
                  <p><span className="text-gray-500 font-medium">Price:</span> &#8377;{parseResult.newPrice}</p>
                  {parseResult.unit && <p><span className="text-gray-500 font-medium">Unit:</span> {parseResult.unit}</p>}
                  {parseResult.currentPrice && (
                    <p><span className="text-gray-500 font-medium">Current Price:</span> &#8377;{parseResult.currentPrice}</p>
                  )}
                </div>
              )}

              {/* Multiple matches ambiguity */}
              {parseResult.matches && parseResult.matches.length > 0 && (
                <div>
                  <p className="text-sm text-gray-600 mb-2">Select the correct product:</p>
                  <div className="space-y-2">
                    {parseResult.matches.map(m => (
                      <button key={m.id} onClick={() => selectProduct(m)}
                        className="w-full text-left p-3 border rounded-lg hover:bg-gray-50 text-sm">
                        <span className="font-medium">{m.name}</span>
                        <span className="text-gray-500 ml-2">Current: &#8377;{m.currentPrice}</span>
                      </button>
                    ))}
                  </div>
                </div>
              )}

              {/* Action for Existing Product Price Update */}
              {parseResult.productId && !parseResult.ambiguous && (
                <div className="flex gap-3">
                  <button onClick={() => confirmUpdate(parseResult.productId, parseResult.newPrice)}
                    disabled={loading}
                    className="bg-green-600 text-white px-4 py-2 rounded-lg hover:bg-green-700 text-sm font-medium disabled:opacity-50">
                    Confirm Price Update
                  </button>
                  <button onClick={() => setParseResult(null)}
                    className="border border-gray-300 px-4 py-2 rounded-lg hover:bg-gray-50 text-sm">
                    Cancel
                  </button>
                </div>
              )}

              {/* Action for Creating / Adding as New Product */}
              {(!parseResult.productId || parseResult.action === 'ADD_PRODUCT') && parseResult.productName && parseResult.newPrice && (
                <div className="p-3 bg-indigo-50 border border-indigo-200 rounded-lg space-y-2">
                  <p className="text-xs text-indigo-800 font-medium">
                    This product is not in the store catalog or you asked to add a new product.
                  </p>
                  <div className="flex flex-wrap gap-2">
                    <button
                      onClick={createProductDirectly}
                      disabled={loading}
                      className="bg-indigo-600 hover:bg-indigo-700 text-white px-4 py-2 rounded-lg text-xs font-medium transition-colors"
                    >
                      ✓ Create &amp; Add to Catalog Now
                    </button>
                    <button
                      onClick={navigateToProductForm}
                      className="bg-white border border-indigo-300 hover:bg-indigo-100 text-indigo-700 px-3 py-2 rounded-lg text-xs font-medium transition-colors"
                    >
                      ✏️ Edit in Form
                    </button>
                    <button
                      onClick={() => setParseResult(null)}
                      className="border border-gray-300 text-gray-600 px-3 py-2 rounded-lg hover:bg-gray-50 text-xs"
                    >
                      Cancel
                    </button>
                  </div>
                </div>
              )}
            </div>
          )}

          {!parseResult && !loading && (
            <p className="text-gray-400 text-center py-8">
              Speak or type a command to update price or add a new product to get started.
            </p>
          )}
        </div>
      </div>
    </div>
  );
}
