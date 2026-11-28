import { useState, useEffect, useRef } from 'react';
import { useNavigate, useParams, useLocation } from 'react-router-dom';
import api from '../services/api';
import AuthImage, { clearAuthImageCache } from '../components/AuthImage';
import { BackgroundNoiseReducer } from '../utils/audioFilter';
import { compressImage } from '../utils/imageHelper';
import {
  CLIP_MODEL_NAME,
  loadClipModel,
  drawSourceToCanvas,
  generateAugmentedCanvases,
  computeClipEmbeddingFromCanvas,
} from '../utils/clipModel';

const UNITS = ['PIECE', 'KG', 'GRAM', 'LITER', 'ML', 'PACK', 'DOZEN'];

const SAMPLE_VOICE_COMMANDS = {
  'en-IN': [
    'Add Milk Bread price 45 pack',
    'Add Atta price 65 kg',
    'Add Tata Salt price 28',
    'Add Amul Butter price 55',
  ],
  'ta-IN': [
    'முட்டை விலை 8 ரூபாய்',
    'அரிசி விலை கிலோ 65 ரூபாய்',
    'கோதுமை மாவு விலை 65 கிலோ',
    'பால் விலை 30 லிட்டர்',
  ],
};

const emptyForm = {
  name: '',
  sellingPrice: '',
  unit: 'PIECE',
  imageUrl: '',
};

export default function ProductForm() {
  const { id } = useParams();
  const navigate = useNavigate();
  const location = useLocation();
  const isEdit = Boolean(id);

  const [form, setForm] = useState(emptyForm);
  const [referenceImages, setReferenceImages] = useState([]);
  const [stagedPhotos, setStagedPhotos] = useState([]); // [{ id, previewUrl, file }]
  const [uploadProgress, setUploadProgress] = useState('');
  const [uploadingPhotos, setUploadingPhotos] = useState(false);
  const [loading, setLoading] = useState(false);
  const [fetchLoading, setFetchLoading] = useState(isEdit);
  const [error, setError] = useState('');
  const [fieldErrors, setFieldErrors] = useState({});
  const [voiceNotice, setVoiceNotice] = useState('');

  // Camera Capture for Product Photo
  const [cameraActive, setCameraActive] = useState(false);
  const videoRef = useRef(null);
  const streamRef = useRef(null);
  const fileInputRef = useRef(null);
  const extraFileInputRef = useRef(null);

  // Voice Fill State
  const [voiceListening, setVoiceListening] = useState(false);
  const [voiceProcessing, setVoiceProcessing] = useState(false);
  const [voiceLanguage, setVoiceLanguage] = useState('en-IN');
  const [voiceTranscript, setVoiceTranscript] = useState('');
  const recognitionRef = useRef(null);
  const noiseReducerRef = useRef(new BackgroundNoiseReducer());

  // Check if product was passed from Voice modal
  useEffect(() => {
    if (location.state?.voiceProduct) {
      const vp = location.state.voiceProduct;
      setForm((prev) => ({
        ...prev,
        name: vp.name || prev.name,
        sellingPrice: vp.sellingPrice != null ? vp.sellingPrice.toString() : prev.sellingPrice,
        unit: vp.unit || prev.unit,
      }));
      setVoiceNotice(`✨ Prefilled by voice: "${vp.transcript || vp.name}"`);
    }
  }, [location.state]);

  useEffect(() => {
    if (!isEdit) return;
    const fetchProduct = async () => {
      try {
        const res = await api.get(`/products/${id}`);
        const p = res.data.data;
        setForm({
          name: p.name || '',
          sellingPrice: p.sellingPrice?.toString() || '',
          unit: p.unit || 'PIECE',
          imageUrl: p.imageUrl || '',
        });

        // Load reference images
        try {
          const imgRes = await api.get(`/products/${id}/images`);
          setReferenceImages(imgRes.data.data || []);
        } catch {}
      } catch (err) {
        setError(err.response?.data?.message || 'Failed to load product');
      } finally {
        setFetchLoading(false);
      }
    };
    fetchProduct();
  }, [id, isEdit]);

  useEffect(() => {
    return () => {
      stopVoiceListening();
      stopCamera();
    };
  }, []);

  const startCamera = async () => {
    setError('');
    setCameraActive(true);
    try {
      const stream = await navigator.mediaDevices.getUserMedia({
        video: { facingMode: 'environment', width: { ideal: 640 }, height: { ideal: 480 } },
      });
      streamRef.current = stream;
      if (videoRef.current) {
        videoRef.current.srcObject = stream;
        videoRef.current.play();
      }
    } catch {
      setCameraActive(false);
      setError('Camera access denied or unavailable. Please use file upload instead.');
    }
  };

  const stopCamera = () => {
    if (streamRef.current) {
      streamRef.current.getTracks().forEach((track) => track.stop());
      streamRef.current = null;
    }
    setCameraActive(false);
  };

  const capturePhoto = async (forAdditional = false) => {
    if (!videoRef.current) return;
    try {
      const compressedDataUrl = await compressImage(videoRef.current, 512, 512, 0.85);
      stopCamera();

      const resp = await fetch(compressedDataUrl);
      const blob = await resp.blob();
      const file = new File([blob], `capture-${Date.now()}.jpg`, { type: 'image/jpeg' });

      if (forAdditional || isEdit) {
        setStagedPhotos((prev) => [
          ...prev,
          { id: `staged-${Date.now()}-${Math.random()}`, previewUrl: compressedDataUrl, file },
        ]);
      } else {
        setForm((prev) => ({ ...prev, imageUrl: compressedDataUrl }));
        setStagedPhotos((prev) => [
          ...prev,
          { id: `staged-${Date.now()}-${Math.random()}`, previewUrl: compressedDataUrl, file },
        ]);
      }
    } catch {
      setError('Failed to capture photo from camera.');
    }
  };

  const handleFileUpload = async (e, forAdditional = false) => {
    const files = Array.from(e.target.files || []);
    if (files.length === 0) return;
    try {
      for (const file of files) {
        const previewUrl = URL.createObjectURL(file);
        setStagedPhotos((prev) => [
          ...prev,
          { id: `staged-${Date.now()}-${Math.random()}`, previewUrl, file },
        ]);
        if (!forAdditional && !form.imageUrl) {
          const compressedDataUrl = await compressImage(file, 360, 360, 0.8);
          setForm((prev) => ({ ...prev, imageUrl: compressedDataUrl }));
        }
      }
    } catch {
      setError('Failed to process image file.');
    } finally {
      e.target.value = '';
    }
  };

  const removeStagedPhoto = (stagedId) => {
    setStagedPhotos((prev) => {
      const target = prev.find((p) => p.id === stagedId);
      if (target?.previewUrl?.startsWith('blob:')) {
        URL.revokeObjectURL(target.previewUrl);
      }
      return prev.filter((p) => p.id !== stagedId);
    });
  };

  const enrollStagedPhotos = async (targetProductId) => {
    if (stagedPhotos.length === 0) return;
    setUploadingPhotos(true);
    setUploadProgress('Loading model...');
    try {
      await loadClipModel((msg) => setUploadProgress(msg));

      for (let i = 0; i < stagedPhotos.length; i++) {
        const item = stagedPhotos[i];
        setUploadProgress(`Generating 5 CLIP variants for photo ${i + 1}/${stagedPhotos.length}...`);

        const img = new Image();
        img.src = item.previewUrl;
        await new Promise((resolve, reject) => {
          img.onload = resolve;
          img.onerror = reject;
        });

        const baseCanvas = drawSourceToCanvas(img, 384);
        const variants = generateAugmentedCanvases(baseCanvas);
        const embeddings = [];
        for (const v of variants) {
          const vec = await computeClipEmbeddingFromCanvas(v.canvas);
          embeddings.push({ variant: v.variant, vector: vec });
        }

        setUploadProgress(`Uploading photo ${i + 1}/${stagedPhotos.length}...`);
        const formData = new FormData();
        formData.append('file', item.file);
        formData.append('embeddings', JSON.stringify(embeddings));
        formData.append('model', CLIP_MODEL_NAME);
        formData.append('isPrimary', String(referenceImages.length === 0 && i === 0));

        await api.post(`/products/${targetProductId}/images`, formData, {
          headers: { 'Content-Type': 'multipart/form-data' },
        });
      }

      setStagedPhotos([]);
      const imgRes = await api.get(`/products/${targetProductId}/images`);
      setReferenceImages(imgRes.data.data || []);
      setUploadProgress('');
    } finally {
      setUploadingPhotos(false);
    }
  };

  const handleDeleteEnrolledImage = async (imageId) => {
    if (!isEdit || !window.confirm('Delete this enrolled photo?')) return;
    try {
      await api.delete(`/products/${id}/images/${imageId}`);
      clearAuthImageCache(imageId);
      setReferenceImages((prev) => prev.filter((img) => img.id !== imageId));
    } catch (err) {
      setError(err.response?.data?.message || 'Failed to delete photo.');
    }
  };

  const startVoiceListening = async () => {
    setError('');
    setVoiceNotice('');
    setVoiceTranscript('');

    const SpeechRecognition = window.SpeechRecognition || window.webkitSpeechRecognition;
    if (!SpeechRecognition) {
      setError('Speech recognition is not supported in this browser. Please use text input or click an example.');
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
      await processVoiceProductCommand(text);
    };

    recognition.onerror = (event) => {
      stopVoiceListening();
      if (event.error === 'no-speech') {
        setError('No speech detected. Please speak closer to microphone.');
      } else if (event.error === 'not-allowed') {
        setError('Microphone access denied. Please grant permission in browser.');
      } else {
        setError(`Voice error (${event.error}). You can also click sample chips below.`);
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

  const processVoiceProductCommand = async (text) => {
    setVoiceProcessing(true);
    setError('');
    try {
      const res = await api.post('/voice/parse-product', { transcript: text });
      const data = res.data.data;

      if (!data || !data.success) {
        setError(data?.message || 'Could not understand product details. Please try again or fill manually.');
        return;
      }

      setForm((prev) => ({
        ...prev,
        name: data.name || prev.name,
        sellingPrice: data.sellingPrice != null ? data.sellingPrice.toString() : prev.sellingPrice,
        unit: data.unit || prev.unit,
      }));

      setVoiceNotice(`✨ Successfully filled by voice: "${text}"`);
    } catch (err) {
      setError(err.response?.data?.message || 'Failed to parse voice command');
    } finally {
      setVoiceProcessing(false);
    }
  };

  const validate = () => {
    const errors = {};
    if (!form.name.trim()) errors.name = 'Product name is required';
    if (!form.sellingPrice || Number(form.sellingPrice) < 0.01) errors.sellingPrice = 'Price must be at least 0.01';
    if (!form.unit) errors.unit = 'Unit is required';
    setFieldErrors(errors);
    return Object.keys(errors).length === 0;
  };

  const handleSubmit = async (e) => {
    e.preventDefault();
    if (!validate()) return;

    setLoading(true);
    setError('');
    setFieldErrors({});

    const payload = {
      name: form.name.trim(),
      brand: null,
      category: null,
      description: null,
      sellingPrice: Number(form.sellingPrice),
      stockQuantity: 0,
      unit: form.unit,
      barcode: null,
      qrCode: null,
      imageUrl: form.imageUrl || null,
    };

    try {
      let savedProductId = id;
      if (isEdit) {
        await api.put(`/products/${id}`, payload);
      } else {
        const created = await api.post('/products', payload);
        savedProductId = created.data?.data?.id;
      }
      if (savedProductId && stagedPhotos.length > 0) {
        await enrollStagedPhotos(savedProductId);
      }
      navigate('/products');
    } catch (err) {
      const data = err.response?.data;
      if (data?.data && typeof data.data === 'object') {
        setFieldErrors(data.data);
      }
      setError(data?.message || 'Failed to save product');
    } finally {
      setLoading(false);
    }
  };

  const handleChange = (e) => {
    const { name, value } = e.target;
    setForm((prev) => ({ ...prev, [name]: value }));
    if (fieldErrors[name]) {
      setFieldErrors((prev) => ({ ...prev, [name]: undefined }));
    }
  };

  if (fetchLoading) {
    return <div className="text-center py-8 text-gray-500">Loading product...</div>;
  }

  return (
    <div>
      <div className="flex flex-wrap justify-between items-center mb-6 gap-3">
        <h1 className="text-2xl font-bold text-gray-800">
          {isEdit ? 'Edit Product' : 'Add Product'}
        </h1>

        {/* Voice Auto-Fill Bar */}
        <div className="flex items-center gap-2 bg-indigo-50 border border-indigo-200 rounded-lg p-1.5 text-xs">
          <select
            value={voiceLanguage}
            onChange={(e) => setVoiceLanguage(e.target.value)}
            className="bg-white border border-gray-300 rounded px-2 py-1 text-xs text-gray-700 outline-none"
          >
            <option value="en-IN">English (India)</option>
            <option value="ta-IN">தமிழ் (Tamil)</option>
          </select>

          <button
            type="button"
            onClick={voiceListening ? stopVoiceListening : startVoiceListening}
            disabled={voiceProcessing}
            className={`flex items-center gap-1.5 px-3 py-1.5 rounded-md font-medium transition-colors ${
              voiceListening
                ? 'bg-red-600 text-white animate-pulse'
                : 'bg-indigo-600 hover:bg-indigo-700 text-white'
            }`}
          >
            <span>🎙️</span>
            <span>{voiceListening ? 'Listening (DSP On)...' : voiceProcessing ? 'Interpreting...' : 'Fill by Voice'}</span>
          </button>
        </div>
      </div>

      {/* Voice notice / status */}
      {voiceNotice && (
        <div className="mb-4 p-3 bg-emerald-50 border border-emerald-200 text-emerald-800 rounded-lg text-sm flex items-center justify-between">
          <span>{voiceNotice}</span>
          <button onClick={() => setVoiceNotice('')} className="text-emerald-600 hover:text-emerald-900 font-bold ml-2">×</button>
        </div>
      )}

      {error && (
        <div className="mb-4 p-3 bg-red-50 border border-red-200 text-red-700 rounded-lg text-sm">
          {error}
        </div>
      )}

      {/* Clickable Quick Sample Voice Commands */}
      <div className="mb-5 p-3 bg-gray-50 border border-gray-200 rounded-lg text-xs">
        <div className="flex items-center justify-between mb-2 text-gray-600">
          <span className="font-semibold">💡 Try saying or clicking an example to auto-fill:</span>
          <span className="text-[11px] text-indigo-600 bg-indigo-50 px-2 py-0.5 rounded border border-indigo-100">
            Noise Reducer Active
          </span>
        </div>
        <div className="flex flex-wrap gap-1.5">
          {SAMPLE_VOICE_COMMANDS[voiceLanguage].map((cmd, idx) => (
            <button
              key={idx}
              type="button"
              onClick={() => {
                setVoiceTranscript(cmd);
                processVoiceProductCommand(cmd);
              }}
              className="bg-white hover:bg-indigo-50 border border-gray-200 hover:border-indigo-300 text-gray-700 px-2.5 py-1 rounded-md text-left transition-all"
            >
              &ldquo;{cmd}&rdquo;
            </button>
          ))}
        </div>
      </div>

      <form onSubmit={handleSubmit} className="bg-white rounded-lg shadow p-6 max-w-xl">
        <div className="grid grid-cols-1 md:grid-cols-2 gap-4">
          <div className="md:col-span-2">
            <label className="block text-sm font-medium text-gray-700 mb-1">
              Product Name <span className="text-red-500">*</span>
            </label>
            <input
              type="text"
              name="name"
              value={form.name}
              onChange={handleChange}
              placeholder="e.g. Milk Bread"
              className={`w-full px-3 py-2 border rounded-lg text-sm outline-none focus:ring-2 focus:ring-indigo-500 ${
                fieldErrors.name ? 'border-red-500' : 'border-gray-300'
              }`}
            />
            {fieldErrors.name && <p className="text-red-500 text-xs mt-1">{fieldErrors.name}</p>}
          </div>

          <div>
            <label className="block text-sm font-medium text-gray-700 mb-1">
              Selling Price (&#8377;) <span className="text-red-500">*</span>
            </label>
            <input
              type="number"
              name="sellingPrice"
              value={form.sellingPrice}
              onChange={handleChange}
              step="0.01"
              min="0.01"
              placeholder="0.00"
              className={`w-full px-3 py-2 border rounded-lg text-sm outline-none focus:ring-2 focus:ring-indigo-500 ${
                fieldErrors.sellingPrice ? 'border-red-500' : 'border-gray-300'
              }`}
            />
            {fieldErrors.sellingPrice && <p className="text-red-500 text-xs mt-1">{fieldErrors.sellingPrice}</p>}
          </div>

          <div>
            <label className="block text-sm font-medium text-gray-700 mb-1">
              Unit <span className="text-red-500">*</span>
            </label>
            <select
              name="unit"
              value={form.unit}
              onChange={handleChange}
              className="w-full px-3 py-2 border border-gray-300 rounded-lg text-sm outline-none focus:ring-2 focus:ring-indigo-500"
            >
              {UNITS.map((u) => (
                <option key={u} value={u}>{u}</option>
              ))}
            </select>
          </div>

          {/* Add photos & CLIP Enrollment Section */}
          <div className="md:col-span-2 pt-3 border-t border-gray-100 space-y-3">
            <div className="flex flex-wrap items-center justify-between gap-2">
              <div>
                <label className="block text-sm font-semibold text-gray-800">
                  Add photos ({referenceImages.length} enrolled / max 10)
                </label>
                <p className="text-[11px] text-gray-500">
                  Generates 5 CLIP variants (original, dark, blur, rotate, zoom) per photo.
                </p>
              </div>
              <span
                className={`text-xs font-bold px-2.5 py-1 rounded-full border ${
                  referenceImages.length >= 3
                    ? 'bg-emerald-50 text-emerald-700 border-emerald-200'
                    : 'bg-amber-50 text-amber-800 border-amber-200'
                }`}
              >
                {referenceImages.length >= 3
                  ? 'Ready for photo scanning'
                  : 'Not ready for photo scanning'}
              </span>
            </div>

            <input
              type="file"
              ref={fileInputRef}
              accept="image/jpeg,image/png,image/webp"
              multiple
              className="hidden"
              onChange={(e) => handleFileUpload(e, false)}
            />
            <input
              type="file"
              ref={extraFileInputRef}
              accept="image/jpeg,image/png,image/webp"
              multiple
              className="hidden"
              onChange={(e) => handleFileUpload(e, true)}
            />

            {cameraActive && (
              <div className="bg-gray-900 rounded-lg p-3 text-center border border-gray-700">
                <video ref={videoRef} autoPlay playsInline className="w-full max-h-64 object-contain rounded mx-auto" />
                <div className="flex justify-center gap-2 mt-3">
                  <button
                    type="button"
                    onClick={() => capturePhoto(true)}
                    className="bg-emerald-600 hover:bg-emerald-700 text-white px-4 py-2 rounded-lg text-sm font-bold"
                  >
                    📸 Capture Photo
                  </button>
                  <button
                    type="button"
                    onClick={stopCamera}
                    className="bg-gray-700 hover:bg-gray-600 text-white px-4 py-2 rounded-lg text-sm"
                  >
                    Cancel
                  </button>
                </div>
              </div>
            )}

            <div className="flex flex-wrap gap-2">
              <button
                type="button"
                onClick={startCamera}
                className="inline-flex items-center gap-2 bg-indigo-50 hover:bg-indigo-100 text-indigo-700 border border-indigo-200 px-3.5 py-2 rounded-lg text-xs font-semibold"
              >
                <span>📷</span> Capture photo
              </button>
              <button
                type="button"
                onClick={() => fileInputRef.current?.click()}
                className="inline-flex items-center gap-2 bg-gray-50 hover:bg-gray-100 text-gray-700 border border-gray-200 px-3.5 py-2 rounded-lg text-xs font-semibold"
              >
                <span>📁</span> Upload photo
              </button>
              {isEdit && stagedPhotos.length > 0 && (
                <button
                  type="button"
                  disabled={uploadingPhotos}
                  onClick={() => enrollStagedPhotos(id)}
                  className="inline-flex items-center gap-2 bg-emerald-600 hover:bg-emerald-700 text-white px-3.5 py-2 rounded-lg text-xs font-bold disabled:opacity-50"
                >
                  {uploadingPhotos ? 'Uploading...' : `⬆️ Upload ${stagedPhotos.length} Staged Photo(s)`}
                </button>
              )}
            </div>

            {uploadProgress && (
              <div className="p-2.5 bg-indigo-50 border border-indigo-200 text-indigo-800 rounded-lg text-xs font-semibold animate-pulse">
                {uploadProgress}
              </div>
            )}

            {/* Staged Photos Preview before upload */}
            {stagedPhotos.length > 0 && (
              <div className="p-3 bg-slate-50 border border-slate-200 rounded-lg space-y-2">
                <div className="text-xs font-bold text-slate-700">
                  Staged Photos Ready for Upload ({stagedPhotos.length})
                </div>
                <div className="flex flex-wrap gap-2">
                  {stagedPhotos.map((sp) => (
                    <div key={sp.id} className="relative">
                      <img
                        src={sp.previewUrl}
                        alt="Staged preview"
                        className="w-16 h-16 object-cover rounded-lg border border-slate-300 bg-white"
                      />
                      <button
                        type="button"
                        onClick={() => removeStagedPhoto(sp.id)}
                        className="absolute -top-1.5 -right-1.5 w-5 h-5 rounded-full bg-red-600 text-white text-[10px] font-bold flex items-center justify-center shadow"
                        title="Delete before upload"
                      >
                        ✕
                      </button>
                    </div>
                  ))}
                </div>
              </div>
            )}

            {/* Enrolled Photos from PostgreSQL */}
            {referenceImages.length > 0 && (
              <div className="pt-2 border-t border-gray-100 space-y-2">
                <div className="text-xs font-semibold text-gray-700">
                  Enrolled Photos ({referenceImages.length})
                </div>
                <div className="flex flex-wrap gap-2.5">
                  {referenceImages.map((refImg) => (
                    <div key={refImg.id} className="relative group">
                      <AuthImage
                        imageId={refImg.id}
                        fallbackUrl={refImg.imagePath}
                        size="thumb"
                        alt="Enrolled photo"
                        className="w-16 h-16 object-cover rounded-lg border border-gray-200 bg-white"
                      />
                      {refImg.isPrimary && (
                        <span className="absolute bottom-0 left-0 right-0 bg-emerald-600 text-[9px] text-white text-center rounded-b-lg">
                          Primary
                        </span>
                      )}
                      {isEdit && (
                        <button
                          type="button"
                          onClick={() => handleDeleteEnrolledImage(refImg.id)}
                          className="absolute -top-1.5 -right-1.5 w-5 h-5 rounded-full bg-red-600 text-white text-[10px] font-bold flex items-center justify-center shadow"
                          title="Delete enrolled photo"
                        >
                          ✕
                        </button>
                      )}
                    </div>
                  ))}
                </div>
              </div>
            )}
          </div>
        </div>

        <div className="flex gap-3 mt-6">
          <button
            type="submit"
            disabled={loading}
            className="bg-indigo-600 text-white px-6 py-2 rounded-lg hover:bg-indigo-700 transition-colors text-sm font-medium disabled:opacity-50"
          >
            {loading ? 'Saving...' : isEdit ? 'Update Product' : 'Save Product'}
          </button>
          <button
            type="button"
            onClick={() => navigate('/products')}
            className="px-6 py-2 border border-gray-300 rounded-lg hover:bg-gray-50 transition-colors text-sm"
          >
            Cancel
          </button>
        </div>
      </form>
    </div>
  );
}
