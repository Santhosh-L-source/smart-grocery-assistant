import { useState, useEffect, useRef } from 'react';
import { useLocation } from 'react-router-dom';
import api from '../services/api';
import AuthImage from '../components/AuthImage';
import { useLanguage } from '../context/LanguageContext';

export default function Billing() {
  const { tr, productName, productSecondaryName } = useLanguage();
  const [cart, setCart] = useState([]);
  const [discount, setDiscount] = useState('');
  const [search, setSearch] = useState('');
  const [searchResults, setSearchResults] = useState([]);
  const [searching, setSearching] = useState(false);
  const [submitting, setSubmitting] = useState(false);
  const [completedSale, setCompletedSale] = useState(null);
  const [error, setError] = useState('');
  const [notification, setNotification] = useState('');

  const location = useLocation();
  const searchTimeout = useRef(null);

  useEffect(() => {
    if (location.state?.addProduct) {
      const qty = location.state.addQuantity || 1;
      addToCart(location.state.addProduct, qty);
      window.history.replaceState({}, document.title);
    }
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
        nameTa: product.nameTa,
        unit: product.unit,
        price: Number(product.sellingPrice),
        stock: Number(product.stockQuantity),
        quantity: addQuantity,
        imageUrl: product.imageUrl,
        primaryImageId: product.primaryImageId,
      }];
    });
    setSearch('');
    setSearchResults([]);
    showNotification(`Added ${addQuantity} x ${product.name} to cart`);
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
        <h1 className="text-2xl font-bold text-gray-800 mb-6">{tr('Bill Completed', 'பில் முடிந்தது')}</h1>
        <div className="bg-white rounded-lg shadow p-6 max-w-2xl" id="bill-print">
          <div className="text-center mb-4 border-b pb-4">
            <h2 className="text-xl font-bold">{tr('Smart Store', 'ஸ்மார்ட் ஸ்டோர்')}</h2>
            <p className="text-sm text-gray-500">{tr('Invoice:', 'ரசீது எண்:')} {completedSale.invoiceNumber}</p>
            <p className="text-sm text-gray-500">{new Date(completedSale.createdAt).toLocaleString()}</p>
          </div>
          <table className="w-full text-sm mb-4">
            <thead className="border-b">
              <tr>
                <th className="text-left py-2">{tr('Item', 'பொருள்')}</th>
                <th className="text-right py-2">{tr('Price', 'விலை')}</th>
                <th className="text-right py-2">{tr('Qty', 'அளவு')}</th>
                <th className="text-right py-2">{tr('Subtotal', 'கூட்டுத்தொகை')}</th>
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
            <div className="flex justify-between"><span>{tr('Subtotal:', 'கூட்டுத்தொகை:')}</span><span>&#8377;{Number(completedSale.totalAmount).toFixed(2)}</span></div>
            {Number(completedSale.discount) > 0 && (
              <div className="flex justify-between text-red-600"><span>{tr('Discount:', 'தள்ளுபடி:')}</span><span>-&#8377;{Number(completedSale.discount).toFixed(2)}</span></div>
            )}
            <div className="flex justify-between font-bold text-lg border-t pt-2">
              <span>{tr('Total:', 'மொத்தம்:')}</span><span>&#8377;{Number(completedSale.finalAmount).toFixed(2)}</span>
            </div>
          </div>
          <div className="flex gap-3 mt-6">
            <button onClick={() => window.print()}
              className="bg-indigo-600 text-white px-4 py-2 rounded-lg hover:bg-indigo-700 text-sm font-medium">
              {tr('Print Bill', 'பில் அச்சிடு')}
            </button>
            <button onClick={() => setCompletedSale(null)}
              className="border border-gray-300 px-4 py-2 rounded-lg hover:bg-gray-50 text-sm">
              {tr('New Bill', 'புதிய பில்')}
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
          <h1 className="text-2xl font-bold text-gray-800">{tr('Smart Billing & Checkout', 'ஸ்மார்ட் பில்லிங் & செக்அவுட்')}</h1>
          <p className="text-xs text-gray-500">{tr('Add products via Name Search', 'பெயர் தேடல் மூலம் பொருட்களைச் சேர்க்கவும்')}</p>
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

      <div className="grid grid-cols-1 lg:grid-cols-3 gap-6">
        <div className="lg:col-span-2 space-y-4">

          {/* Product Search */}
          <div className="bg-white rounded-2xl shadow-sm border border-slate-200 p-4 space-y-4">
            <div className="relative">
              <label className="block text-xs font-medium text-gray-600 mb-1">{tr('Product Name Search', 'பொருள் பெயர் தேடல்')}</label>
              <input
                type="text"
                value={search}
                onChange={(e) => setSearch(e.target.value)}
                placeholder={tr('Type product name (e.g. Egg, Milk)...', 'பொருளின் பெயரைத் தட்டச்சு செய்யவும் (எ.கா. முட்டை, பால்)...')}
                className="w-full px-3 py-2 border border-gray-300 rounded-lg text-sm outline-none focus:ring-2 focus:ring-indigo-500"
              />
              {(searchResults.length > 0 || searching) && (
                <div className="absolute top-full left-0 right-0 bg-white border rounded-lg shadow-lg mt-1 z-10 max-h-60 overflow-y-auto">
                  {searching && <div className="p-3 text-sm text-gray-500">{tr('Searching...', 'தேடுகிறது...')}</div>}
                  {searchResults.map(p => (
                    <button key={p.id} onClick={() => addToCart(p, 1)}
                      className="w-full text-left px-4 py-2 hover:bg-gray-50 text-sm flex justify-between items-center">
                      <span>
                        {productName(p)}
                        {productSecondaryName(p) && (
                          <span className="ml-2 text-xs text-gray-400">({productSecondaryName(p)})</span>
                        )}
                      </span>
                      <span className="text-gray-500">&#8377;{Number(p.sellingPrice).toFixed(2)} / {p.unit}</span>
                    </button>
                  ))}
                </div>
              )}
            </div>
          </div>

          {/* Cart Table */}
          <div className="bg-white rounded-lg shadow overflow-hidden">
            <div className="px-4 py-3 border-b bg-gray-50 flex justify-between items-center">
              <h2 className="font-semibold text-gray-700 text-sm">{tr('Cart Items', 'கூடையில் உள்ளவை')} ({cart.length})</h2>
              {cart.length > 0 && (
                <button onClick={() => setCart([])} className="text-xs text-red-600 hover:underline">
                  {tr('Clear Cart', 'காலி செய்')}
                </button>
              )}
            </div>

            {cart.length === 0 ? (
              <div className="p-8 text-center text-gray-500">
                <span className="text-3xl block mb-2">🛒</span>
                {tr('Cart is empty. Search above to add products.', 'கூடை காலியாக உள்ளது. மேலே தேடி பொருட்களைச் சேர்க்கவும்.')}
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
                          <AuthImage
                            imageId={item.primaryImageId}
                            productId={item.productId}
                            fallbackUrl={item.imageUrl}
                            size="thumb"
                            alt={item.name}
                            className="w-11 h-11 object-cover rounded-lg border border-slate-200 bg-white flex-shrink-0"
                          />
                          <div className="min-w-0">
                            <div className="font-semibold text-slate-900 text-sm truncate">{productName(item)}</div>
                            {productSecondaryName(item) && (
                              <div className="text-[11px] text-slate-500 truncate">{productSecondaryName(item)}</div>
                            )}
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
                      <th className="px-4 py-3 text-left">{tr('Product', 'பொருள்')}</th>
                      <th className="px-4 py-3 text-right">{tr('Price', 'விலை')}</th>
                      <th className="px-4 py-3 text-center">{tr('Quantity', 'அளவு')}</th>
                      <th className="px-4 py-3 text-right">{tr('Subtotal', 'கூட்டுத்தொகை')}</th>
                      <th className="px-4 py-3 text-center">{tr('Action', 'செயல்')}</th>
                    </tr>
                  </thead>
                  <tbody className="divide-y divide-gray-100">
                    {cart.map((item) => (
                      <tr key={item.productId} className="hover:bg-gray-50">
                        <td className="px-4 py-3">
                          <div className="flex items-center gap-3">
                            <AuthImage
                              imageId={item.primaryImageId}
                              productId={item.productId}
                              fallbackUrl={item.imageUrl}
                              size="thumb"
                              alt={item.name}
                              className="w-10 h-10 object-cover rounded border border-gray-200 bg-white flex-shrink-0"
                            />
                            <div>
                              <div className="font-medium text-gray-800">{productName(item)}</div>
                              {productSecondaryName(item) && (
                                <div className="text-xs text-gray-400">{productSecondaryName(item)}</div>
                              )}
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
            <h2 className="text-lg font-semibold text-gray-700 mb-4">{tr('Bill Summary', 'பில் சுருக்கம்')}</h2>
            <div className="space-y-3 text-sm">
              <div className="flex justify-between">
                <span className="text-gray-600">{tr('Total Units:', 'மொத்த எண்ணிக்கை:')}</span>
                <span className="font-medium">{cart.reduce((s, i) => s + i.quantity, 0)}</span>
              </div>
              <div className="flex justify-between">
                <span className="text-gray-600">{tr('Subtotal:', 'கூட்டுத்தொகை:')}</span>
                <span className="font-medium">&#8377;{subtotal.toFixed(2)}</span>
              </div>
              <div>
                <label className="text-gray-600 text-xs block mb-1">{tr('Discount (₹)', 'தள்ளுபடி (₹)')}</label>
                <input type="number" value={discount}
                  onChange={(e) => setDiscount(e.target.value)}
                  min="0" step="0.01" placeholder="0.00"
                  className="w-full px-3 py-2 border border-gray-300 rounded-lg text-sm outline-none focus:ring-2 focus:ring-indigo-500" />
              </div>
              <div className="flex justify-between font-bold text-lg border-t pt-3">
                <span>{tr('Final Total:', 'மொத்தத் தொகை:')}</span>
                <span className="text-indigo-600">&#8377;{total.toFixed(2)}</span>
              </div>
            </div>
            <button onClick={handleSubmit}
              disabled={cart.length === 0 || submitting}
              className="w-full mt-6 bg-green-600 text-white py-3 rounded-lg hover:bg-green-700 text-sm font-bold shadow-md disabled:opacity-50 transition-colors">
              {submitting ? tr('Generating Invoice...', 'ரசீது தயாராகிறது...') : tr('Complete & Print Bill', 'பில் முடித்து அச்சிடு')}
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
            {submitting ? tr('Generating...', 'தயாராகிறது...') : tr('Complete & Bill', 'பில் முடி')}
          </button>
        </div>
      )}
    </div>
  );
}
