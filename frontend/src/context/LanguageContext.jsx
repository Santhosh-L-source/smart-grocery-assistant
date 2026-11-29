import { createContext, useContext, useState } from 'react';

const STORAGE_KEY = 'smart_store_lang';

const TRANSLATIONS = {
  en: {
    appName: 'Smart Store',
    managementSystem: 'Management System',
    adminPanel: 'Admin Panel',
    dashboard: 'Dashboard',
    scanAndBill: 'Scan & Bill',
    billing: 'Billing',
    productsAndPrices: 'Products & Prices',
    salesHistory: 'Sales History',
    priceHistory: 'Price History',
    inventory: 'Inventory',
    voiceAssistant: 'Voice Assistant',
    scan: 'Scan',
    products: 'Products',
    menu: 'Menu',
    admin: 'Admin',
    logout: 'Logout',
    voiceProductFinder: 'Voice Product Finder',
    voiceFinderSubtitle: 'Search catalog in English or Tamil.',
    speak: 'Speak',
    stop: 'Stop',
    search: 'Search',
    searching: 'Searching...',
    voicePlaceholder: 'Speak or type product name...',
    startListening: 'Start Listening',
    stopListening: 'Stop Listening',
    listening: 'Listening...',
  },
  ta: {
    appName: 'ஸ்மார்ட் ஸ்டோர்',
    managementSystem: 'மேலாண்மை அமைப்பு',
    adminPanel: 'நிர்வாகம்',
    dashboard: 'டாஷ்போர்டு',
    scanAndBill: 'ஸ்கேன் & பில்',
    billing: 'பில்லிங்',
    productsAndPrices: 'பொருட்கள் & விலை',
    salesHistory: 'விற்பனை வரலாறு',
    priceHistory: 'விலை வரலாறு',
    inventory: 'சரக்கு',
    voiceAssistant: 'குரல் உதவியாளர்',
    scan: 'ஸ்கேன்',
    products: 'பொருட்கள்',
    menu: 'மெனு',
    admin: 'நிர்வாகம்',
    logout: 'வெளியேறு',
    voiceProductFinder: 'குரல் பொருள் தேடல்',
    voiceFinderSubtitle: 'தமிழ் அல்லது ஆங்கிலத்தில் பேசி தேடுங்கள்.',
    speak: 'பேசு',
    stop: 'நிறுத்து',
    search: 'தேடு',
    searching: 'தேடுகிறது...',
    voicePlaceholder: 'பொருளின் பெயரைப் பேசவும் அல்லது தட்டச்சு செய்யவும்...',
    startListening: 'பேசத் தொடங்கு',
    stopListening: 'நிறுத்து',
    listening: 'கேட்கிறது...',
  },
};

const LanguageContext = createContext(null);

export function LanguageProvider({ children }) {
  const [lang, setLangState] = useState(() => {
    try {
      const saved = localStorage.getItem(STORAGE_KEY);
      return saved === 'ta' ? 'ta' : 'en';
    } catch {
      return 'en';
    }
  });

  const setLang = (next) => {
    const normalized = next === 'ta' || next === 'ta-IN' ? 'ta' : 'en';
    setLangState(normalized);
    try {
      localStorage.setItem(STORAGE_KEY, normalized);
    } catch {}
  };

  const toggleLang = () => setLang(lang === 'ta' ? 'en' : 'ta');
  const speechLang = lang === 'ta' ? 'ta-IN' : 'en-IN';
  const setSpeechLang = (code) => setLang(code === 'ta-IN' || code === 'ta' ? 'ta' : 'en');
  const isTamil = lang === 'ta';
  const t = (key) => TRANSLATIONS[lang]?.[key] || TRANSLATIONS.en[key] || key;
  const tr = (en, ta) => (lang === 'ta' ? ta : en);

  const productName = (product) => {
    if (!product) return '';
    if (lang === 'ta' && product.nameTa && product.nameTa.trim()) {
      return product.nameTa.trim();
    }
    return product.name || product.nameTa || '';
  };

  const productSecondaryName = (product) => {
    if (!product) return null;
    const en = product.name?.trim();
    const ta = product.nameTa?.trim();
    if (!en || !ta || en === ta) return null;
    return lang === 'ta' ? en : ta;
  };

  return (
    <LanguageContext.Provider
      value={{
        lang,
        setLang,
        toggleLang,
        speechLang,
        setSpeechLang,
        isTamil,
        t,
        tr,
        productName,
        productSecondaryName,
      }}
    >
      {children}
    </LanguageContext.Provider>
  );
}

export function useLanguage() {
  const ctx = useContext(LanguageContext);
  if (!ctx) {
    throw new Error('useLanguage must be used within a LanguageProvider');
  }
  return ctx;
}
