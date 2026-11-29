import { useState, useRef, useEffect } from 'react';
import api from '../services/api';
import AuthImage from './AuthImage';
import { useLanguage } from '../context/LanguageContext';

export default function VoiceProductFinder({ onAddToBill }) {
  const { speechLang: language, setSpeechLang: setLanguage, t, tr, productName, productSecondaryName } = useLanguage();
  const [listening, setListening] = useState(false);
  const [transcript, setTranscript] = useState('');
  const [searching, setSearching] = useState(false);
  const [results, setResults] = useState([]);
  const [searchedOnce, setSearchedOnce] = useState(false);
  const [error, setError] = useState('');

  const recognitionRef = useRef(null);

  useEffect(() => {
    return () => {
      stopListening();
    };
  }, []);

  const stopListening = () => {
    if (recognitionRef.current) {
      try {
        recognitionRef.current.stop();
      } catch {}
      recognitionRef.current = null;
    }
    setListening(false);
  };

  const startListening = async () => {
    setError('');
    setSearchedOnce(false);
    const SpeechRecognition = window.SpeechRecognition || window.webkitSpeechRecognition;
    if (!SpeechRecognition) {
      setError('Voice recognition is not supported in this browser/WebView. Open in Chrome or use your keyboard mic below.');
      return;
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
        if (!text.trim()) {
          setError('Empty transcript. Please speak clearly or type the product name.');
        } else {
          runSearch(text);
        }
      }
    };

    recognition.onerror = (event) => {
      stopListening();
      if (event.error === 'not-allowed' || event.error === 'service-not-allowed') {
        setError('Microphone permission denied. Please allow microphone access in your browser.');
      } else if (event.error === 'no-speech') {
        setError('No speech detected. Please speak closer to the microphone.');
      } else {
        setError(`Voice recognition error (${event.error}). You can edit the text below and search.`);
      }
    };

    recognition.onend = () => {
      stopListening();
    };

    recognitionRef.current = recognition;
    try {
      recognition.start();
      setListening(true);
    } catch {
      stopListening();
      setError('Could not start microphone.');
    }
  };

  const runSearch = async (rawQuery) => {
    const query = (rawQuery ?? transcript).trim();
    if (!query) {
      setError('Transcript is empty. Speak or type a product name to search.');
      return;
    }

    setError('');
    setSearching(true);
    setSearchedOnce(true);
    try {
      const res = await api.get(`/products/search?q=${encodeURIComponent(query)}&page=0&size=10`);
      const items = res.data?.data?.content || [];
      setResults(items);
    } catch (err) {
      setError(err.response?.data?.message || 'Failed to search products.');
      setResults([]);
    } finally {
      setSearching(false);
    }
  };

  const handleConfirmSearch = async (e) => {
    if (e) e.preventDefault();
    await runSearch(transcript);
  };

  return (
    <div className="space-y-3 bg-slate-50 border border-slate-200 rounded-xl p-3.5">
      <div className="flex flex-wrap items-center justify-between gap-2">
        <div>
          <h3 className="text-xs font-bold text-slate-800 uppercase tracking-wider">
            {t('voiceProductFinder')}
          </h3>
          <p className="text-[11px] text-slate-500">
            {t('voiceFinderSubtitle')}
          </p>
        </div>

        <div className="flex items-center bg-white border border-slate-300 rounded-lg p-0.5" role="group" aria-label="Voice Language">
          <button
            type="button"
            onClick={() => setLanguage('en-IN')}
            className={`px-2.5 py-1 text-xs font-semibold rounded-md transition-colors ${
              language === 'en-IN'
                ? 'bg-indigo-600 text-white'
                : 'text-slate-600 hover:text-slate-900'
            }`}
          >
            English
          </button>
          <button
            type="button"
            onClick={() => setLanguage('ta-IN')}
            className={`px-2.5 py-1 text-xs font-semibold rounded-md transition-colors ${
              language === 'ta-IN'
                ? 'bg-indigo-600 text-white'
                : 'text-slate-600 hover:text-slate-900'
            }`}
          >
            தமிழ்
          </button>
        </div>
      </div>

      <div className="flex gap-2">
        <button
          type="button"
          onClick={listening ? stopListening : startListening}
          className={`px-3.5 py-2 rounded-lg text-xs font-bold transition-all flex items-center gap-1.5 ${
            listening
              ? 'bg-red-600 text-white animate-pulse'
              : 'bg-indigo-600 hover:bg-indigo-700 text-white'
          }`}
        >
          <span>{listening ? '⏹️' : '🎙️'}</span>
          <span>{listening ? t('stop') : t('speak')}</span>
        </button>

        <form onSubmit={handleConfirmSearch} className="flex-1 flex gap-2">
          <input
            type="text"
            value={transcript}
            onChange={(e) => setTranscript(e.target.value)}
            placeholder="Editable transcript (e.g. Milk, அரிசி)..."
            className="flex-1 px-3 py-2 border border-slate-300 rounded-lg text-xs bg-white outline-none focus:ring-2 focus:ring-emerald-500"
          />
          <button
            type="submit"
            disabled={searching}
            className="bg-emerald-600 hover:bg-emerald-700 text-white px-3.5 py-2 rounded-lg text-xs font-bold disabled:opacity-50"
          >
            {searching ? tr('Finding...', 'தேடுகிறது...') : tr('Find', 'தேடு')}
          </button>
        </form>
      </div>

      {error && (
        <div className="p-2.5 bg-red-50 border border-red-200 text-red-700 rounded-lg text-xs">
          {error}
        </div>
      )}

      {searchedOnce && !searching && results.length === 0 && !error && (
        <div className="p-3 bg-white border border-slate-200 rounded-lg text-xs text-slate-500 text-center">
          No matching products found for &ldquo;{transcript}&rdquo;.
        </div>
      )}

      {results.length > 0 && (
        <div className="space-y-2 max-h-60 overflow-y-auto">
          {results.map((p) => (
            <div
              key={p.id}
              className="bg-white border border-slate-200 rounded-lg p-2.5 flex items-center justify-between gap-2"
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
                    ₹{Number(p.sellingPrice).toFixed(2)} / {p.unit} &bull; Stock: {Number(p.stockQuantity)}
                  </div>
                </div>
              </div>
              <button
                type="button"
                onClick={() => onAddToBill(p)}
                className="bg-emerald-600 hover:bg-emerald-700 text-white px-3 py-1.5 rounded-lg text-xs font-bold flex-shrink-0"
              >
                {tr('+ Add to bill', '+ பில்லில் சேர்')}
              </button>
            </div>
          ))}
        </div>
      )}
    </div>
  );
}
