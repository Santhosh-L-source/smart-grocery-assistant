import { useState, useEffect } from 'react';
import api from '../services/api';

export default function PriceHistory() {
  const [history, setHistory] = useState([]);
  const [page, setPage] = useState(0);
  const [totalPages, setTotalPages] = useState(0);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState('');
  const [manualUpdate, setManualUpdate] = useState({ productId: '', newPrice: '' });
  const [products, setProducts] = useState([]);
  const [updateSuccess, setUpdateSuccess] = useState('');

  useEffect(() => {
    fetchHistory();
  }, [page]);

  useEffect(() => {
    fetchProducts();
  }, []);

  const fetchHistory = async () => {
    setLoading(true);
    try {
      const res = await api.get(`/products/price-history?page=${page}&size=20`);
      const data = res.data.data;
      setHistory(data.content);
      setTotalPages(data.totalPages);
    } catch (err) {
      setError(err.response?.data?.message || 'Failed to load price history');
    } finally {
      setLoading(false);
    }
  };

  const fetchProducts = async () => {
    try {
      const res = await api.get('/products?size=100');
      setProducts(res.data.data.content);
    } catch {}
  };

  const handleManualUpdate = async (e) => {
    e.preventDefault();
    if (!manualUpdate.productId || !manualUpdate.newPrice) return;
    setError('');
    setUpdateSuccess('');

    try {
      await api.post(`/products/${manualUpdate.productId}/price-update`, {
        newPrice: Number(manualUpdate.newPrice),
        updateSource: 'MANUAL',
      });
      setUpdateSuccess('Price updated successfully!');
      setManualUpdate({ productId: '', newPrice: '' });
      fetchHistory();
      fetchProducts();
      setTimeout(() => setUpdateSuccess(''), 3000);
    } catch (err) {
      setError(err.response?.data?.message || 'Failed to update price');
    }
  };

  return (
    <div>
      <h1 className="text-2xl font-bold text-gray-800 mb-6">Price History</h1>

      {updateSuccess && (
        <div className="mb-4 p-3 bg-green-50 border border-green-200 text-green-700 rounded-lg text-sm">{updateSuccess}</div>
      )}
      {error && (
        <div className="mb-4 p-3 bg-red-50 border border-red-200 text-red-700 rounded-lg text-sm">{error}</div>
      )}

      <div className="bg-white rounded-lg shadow p-6 mb-6">
        <h2 className="text-lg font-semibold text-gray-700 mb-4">Manual Price Update</h2>
        <form onSubmit={handleManualUpdate} className="flex flex-wrap gap-3 items-end">
          <div>
            <label className="block text-sm text-gray-600 mb-1">Product</label>
            <select value={manualUpdate.productId}
              onChange={(e) => setManualUpdate({ ...manualUpdate, productId: e.target.value })}
              className="px-3 py-2 border border-gray-300 rounded-lg text-sm outline-none focus:ring-2 focus:ring-indigo-500">
              <option value="">Select product...</option>
              {products.map(p => (
                <option key={p.id} value={p.id}>{p.name} (Current: &#8377;{Number(p.sellingPrice).toFixed(2)})</option>
              ))}
            </select>
          </div>
          <div>
            <label className="block text-sm text-gray-600 mb-1">New Price (&#8377;)</label>
            <input type="number" step="0.01" min="0.01"
              value={manualUpdate.newPrice}
              onChange={(e) => setManualUpdate({ ...manualUpdate, newPrice: e.target.value })}
              className="px-3 py-2 border border-gray-300 rounded-lg text-sm outline-none focus:ring-2 focus:ring-indigo-500"
              placeholder="0.00" />
          </div>
          <button type="submit"
            className="bg-indigo-600 text-white px-4 py-2 rounded-lg hover:bg-indigo-700 text-sm font-medium">
            Update Price
          </button>
        </form>
      </div>

      <div className="bg-white rounded-lg shadow overflow-hidden">
        {loading ? (
          <div className="p-8 text-center text-gray-500">Loading...</div>
        ) : history.length === 0 ? (
          <div className="p-8 text-center text-gray-500">No price changes recorded yet.</div>
        ) : (
          <>
            {/* Mobile History Cards (< md) */}
            <div className="md:hidden divide-y divide-slate-100 p-2 space-y-2">
              {history.map((h) => {
                const diff = Number(h.newPrice) - Number(h.oldPrice);
                return (
                  <div key={h.id} className="bg-slate-50 border border-slate-200/80 rounded-xl p-3 flex justify-between items-center shadow-2xs">
                    <div>
                      <div className="font-semibold text-slate-900 text-sm">{h.productName}</div>
                      <div className="text-[11px] text-slate-500">{new Date(h.updatedAt).toLocaleDateString()} • {h.updateSource}</div>
                      <div className="text-xs text-slate-600 mt-0.5">
                        <span className="line-through mr-1">&#8377;{Number(h.oldPrice).toFixed(2)}</span>
                        ➔ <span className="font-bold text-emerald-700">&#8377;{Number(h.newPrice).toFixed(2)}</span>
                      </div>
                    </div>
                    <div className="text-right">
                      <span className={`text-xs font-bold px-2 py-0.5 rounded-full ${
                        diff > 0 ? 'bg-red-50 text-red-600 border border-red-200' :
                        diff < 0 ? 'bg-emerald-50 text-emerald-700 border border-emerald-200' :
                        'bg-gray-100 text-gray-600 border border-gray-200'
                      }`}>
                        {diff > 0 ? '+' : ''}{diff.toFixed(2)}
                      </span>
                    </div>
                  </div>
                );
              })}
            </div>

            {/* Desktop Table (>= md) */}
            <div className="hidden md:block overflow-x-auto">
              <table className="w-full text-sm">
                <thead className="bg-gray-50 text-gray-600 uppercase text-xs">
                  <tr>
                    <th className="px-4 py-3 text-left">Product</th>
                    <th className="px-4 py-3 text-right">Old Price</th>
                    <th className="px-4 py-3 text-right">New Price</th>
                    <th className="px-4 py-3 text-center">Change</th>
                    <th className="px-4 py-3 text-left">Source</th>
                    <th className="px-4 py-3 text-left">Updated By</th>
                    <th className="px-4 py-3 text-left">Date</th>
                  </tr>
                </thead>
                <tbody className="divide-y divide-gray-100">
                  {history.map(h => {
                    const diff = Number(h.newPrice) - Number(h.oldPrice);
                    return (
                      <tr key={h.id} className="hover:bg-gray-50">
                        <td className="px-4 py-3 font-medium text-gray-800">{h.productName}</td>
                        <td className="px-4 py-3 text-right">&#8377;{Number(h.oldPrice).toFixed(2)}</td>
                        <td className="px-4 py-3 text-right font-medium">&#8377;{Number(h.newPrice).toFixed(2)}</td>
                        <td className="px-4 py-3 text-center">
                          <span className={`text-xs font-medium ${diff > 0 ? 'text-red-600' : diff < 0 ? 'text-green-600' : 'text-gray-500'}`}>
                            {diff > 0 ? '+' : ''}{diff.toFixed(2)}
                          </span>
                        </td>
                        <td className="px-4 py-3">
                          <span className={`px-2 py-1 rounded text-xs font-medium ${
                            h.updateSource === 'VOICE' ? 'bg-purple-100 text-purple-700' : 'bg-blue-100 text-blue-700'
                          }`}>{h.updateSource}</span>
                        </td>
                        <td className="px-4 py-3 text-gray-600">{h.updatedBy || '-'}</td>
                        <td className="px-4 py-3 text-gray-600">{new Date(h.updatedAt).toLocaleString()}</td>
                      </tr>
                    );
                  })}
                </tbody>
              </table>
            </div>
          </>
        )}

        {totalPages > 1 && (
          <div className="flex justify-center items-center gap-4 py-4 border-t border-gray-100">
            <button onClick={() => setPage(p => Math.max(0, p - 1))} disabled={page === 0}
              className="px-3 py-1 text-sm border rounded disabled:opacity-50 hover:bg-gray-50">Previous</button>
            <span className="text-sm text-gray-600">Page {page + 1} of {totalPages}</span>
            <button onClick={() => setPage(p => Math.min(totalPages - 1, p + 1))} disabled={page >= totalPages - 1}
              className="px-3 py-1 text-sm border rounded disabled:opacity-50 hover:bg-gray-50">Next</button>
          </div>
        )}
      </div>
    </div>
  );
}
