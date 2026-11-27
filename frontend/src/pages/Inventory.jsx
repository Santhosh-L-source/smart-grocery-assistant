import { useState, useEffect } from 'react';
import api from '../services/api';

export default function Inventory() {
  const [products, setProducts] = useState([]);
  const [page, setPage] = useState(0);
  const [totalPages, setTotalPages] = useState(0);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState('');
  const [success, setSuccess] = useState('');

  const [adjustForm, setAdjustForm] = useState({ productId: '', quantity: '', movementType: 'PURCHASE', notes: '' });
  const [showAdjust, setShowAdjust] = useState(false);

  const [movements, setMovements] = useState([]);
  const [movementProduct, setMovementProduct] = useState(null);
  const [movPage, setMovPage] = useState(0);
  const [movTotalPages, setMovTotalPages] = useState(0);

  useEffect(() => { fetchInventory(); }, [page]);

  const fetchInventory = async () => {
    setLoading(true);
    try {
      const res = await api.get(`/inventory?page=${page}&size=20`);
      const data = res.data.data;
      setProducts(data.content);
      setTotalPages(data.totalPages);
    } catch (err) {
      setError(err.response?.data?.message || 'Failed to load inventory');
    } finally {
      setLoading(false);
    }
  };

  const handleAdjust = async (e) => {
    e.preventDefault();
    setError('');
    setSuccess('');
    try {
      await api.post('/inventory/adjust', {
        productId: Number(adjustForm.productId),
        quantity: Number(adjustForm.quantity),
        movementType: adjustForm.movementType,
        notes: adjustForm.notes || null,
      });
      setSuccess('Stock adjusted successfully!');
      setAdjustForm({ productId: '', quantity: '', movementType: 'PURCHASE', notes: '' });
      setShowAdjust(false);
      fetchInventory();
      setTimeout(() => setSuccess(''), 3000);
    } catch (err) {
      setError(err.response?.data?.message || 'Failed to adjust stock');
    }
  };

  const viewMovements = async (product) => {
    setMovementProduct(product);
    setMovPage(0);
    try {
      const res = await api.get(`/inventory/${product.id}/movements?page=0&size=20`);
      const data = res.data.data;
      setMovements(data.content);
      setMovTotalPages(data.totalPages);
    } catch {
      setError('Failed to load movements');
    }
  };

  const fetchMovPage = async (p) => {
    setMovPage(p);
    try {
      const res = await api.get(`/inventory/${movementProduct.id}/movements?page=${p}&size=20`);
      const data = res.data.data;
      setMovements(data.content);
      setMovTotalPages(data.totalPages);
    } catch {}
  };

  if (movementProduct) {
    return (
      <div>
        <div className="flex items-center gap-4 mb-6">
          <button onClick={() => setMovementProduct(null)}
            className="text-indigo-600 hover:text-indigo-800 text-sm font-medium">&larr; Back</button>
          <h1 className="text-2xl font-bold text-gray-800">Stock Movements: {movementProduct.name}</h1>
        </div>
        <div className="bg-white rounded-lg shadow overflow-hidden">
          {movements.length === 0 ? (
            <div className="p-8 text-center text-gray-500">No stock movements recorded.</div>
          ) : (
            <table className="w-full text-sm">
              <thead className="bg-gray-50 text-gray-600 uppercase text-xs">
                <tr>
                  <th className="px-4 py-3 text-left">Type</th>
                  <th className="px-4 py-3 text-right">Quantity</th>
                  <th className="px-4 py-3 text-left">Reference</th>
                  <th className="px-4 py-3 text-left">Notes</th>
                  <th className="px-4 py-3 text-left">Date</th>
                </tr>
              </thead>
              <tbody className="divide-y divide-gray-100">
                {movements.map(m => (
                  <tr key={m.id} className="hover:bg-gray-50">
                    <td className="px-4 py-3">
                      <span className={`px-2 py-1 rounded text-xs font-medium ${
                        m.movementType === 'SALE' ? 'bg-red-100 text-red-700' :
                        m.movementType === 'PURCHASE' ? 'bg-green-100 text-green-700' :
                        m.movementType === 'RETURN' ? 'bg-blue-100 text-blue-700' :
                        'bg-yellow-100 text-yellow-700'
                      }`}>{m.movementType}</span>
                    </td>
                    <td className="px-4 py-3 text-right">{Number(m.quantity)}</td>
                    <td className="px-4 py-3 text-gray-600">{m.referenceId || '-'}</td>
                    <td className="px-4 py-3 text-gray-600">{m.notes || '-'}</td>
                    <td className="px-4 py-3 text-gray-600">{new Date(m.createdAt).toLocaleString()}</td>
                  </tr>
                ))}
              </tbody>
            </table>
          )}
          {movTotalPages > 1 && (
            <div className="flex justify-center items-center gap-4 py-4 border-t">
              <button onClick={() => fetchMovPage(Math.max(0, movPage - 1))} disabled={movPage === 0}
                className="px-3 py-1 text-sm border rounded disabled:opacity-50">Previous</button>
              <span className="text-sm text-gray-600">Page {movPage + 1} of {movTotalPages}</span>
              <button onClick={() => fetchMovPage(Math.min(movTotalPages - 1, movPage + 1))} disabled={movPage >= movTotalPages - 1}
                className="px-3 py-1 text-sm border rounded disabled:opacity-50">Next</button>
            </div>
          )}
        </div>
      </div>
    );
  }

  return (
    <div>
      <div className="flex justify-between items-center mb-6">
        <h1 className="text-2xl font-bold text-gray-800">Inventory</h1>
        <button onClick={() => setShowAdjust(!showAdjust)}
          className="bg-indigo-600 text-white px-4 py-2 rounded-lg hover:bg-indigo-700 text-sm font-medium">
          {showAdjust ? 'Cancel' : 'Adjust Stock'}
        </button>
      </div>

      {success && (
        <div className="mb-4 p-3 bg-green-50 border border-green-200 text-green-700 rounded-lg text-sm">{success}</div>
      )}
      {error && (
        <div className="mb-4 p-3 bg-red-50 border border-red-200 text-red-700 rounded-lg text-sm">{error}</div>
      )}

      {showAdjust && (
        <div className="bg-white rounded-lg shadow p-6 mb-6">
          <h2 className="text-lg font-semibold text-gray-700 mb-4">Stock Adjustment</h2>
          <form onSubmit={handleAdjust} className="flex flex-wrap gap-3 items-end">
            <div>
              <label className="block text-sm text-gray-600 mb-1">Product</label>
              <select value={adjustForm.productId}
                onChange={(e) => setAdjustForm({ ...adjustForm, productId: e.target.value })}
                required
                className="px-3 py-2 border border-gray-300 rounded-lg text-sm outline-none focus:ring-2 focus:ring-indigo-500">
                <option value="">Select...</option>
                {products.map(p => (
                  <option key={p.id} value={p.id}>{p.name} (Stock: {Number(p.stockQuantity)})</option>
                ))}
              </select>
            </div>
            <div>
              <label className="block text-sm text-gray-600 mb-1">Type</label>
              <select value={adjustForm.movementType}
                onChange={(e) => setAdjustForm({ ...adjustForm, movementType: e.target.value })}
                className="px-3 py-2 border border-gray-300 rounded-lg text-sm outline-none focus:ring-2 focus:ring-indigo-500">
                <option value="PURCHASE">Purchase (Add)</option>
                <option value="RETURN">Return (Add)</option>
                <option value="ADJUSTMENT">Adjustment (Set)</option>
              </select>
            </div>
            <div>
              <label className="block text-sm text-gray-600 mb-1">Quantity</label>
              <input type="number" step="0.001" min="0" required
                value={adjustForm.quantity}
                onChange={(e) => setAdjustForm({ ...adjustForm, quantity: e.target.value })}
                className="px-3 py-2 border border-gray-300 rounded-lg text-sm outline-none focus:ring-2 focus:ring-indigo-500" />
            </div>
            <div>
              <label className="block text-sm text-gray-600 mb-1">Notes</label>
              <input type="text" value={adjustForm.notes}
                onChange={(e) => setAdjustForm({ ...adjustForm, notes: e.target.value })}
                placeholder="Optional"
                className="px-3 py-2 border border-gray-300 rounded-lg text-sm outline-none focus:ring-2 focus:ring-indigo-500" />
            </div>
            <button type="submit"
              className="bg-green-600 text-white px-4 py-2 rounded-lg hover:bg-green-700 text-sm font-medium">
              Save
            </button>
          </form>
        </div>
      )}

      <div className="bg-white rounded-lg shadow overflow-hidden">
        {loading ? (
          <div className="p-8 text-center text-gray-500">Loading...</div>
        ) : products.length === 0 ? (
          <div className="p-8 text-center text-gray-500">No products in inventory.</div>
        ) : (
          <>
            {/* Mobile Inventory Cards (< md) */}
            <div className="md:hidden divide-y divide-slate-100 p-2 space-y-2">
              {products.map((p) => {
                const stock = Number(p.stockQuantity);
                return (
                  <div key={p.id} className="bg-slate-50 border border-slate-200/80 rounded-xl p-3 flex justify-between items-center shadow-2xs">
                    <div>
                      <div className="font-semibold text-slate-900 text-sm">{p.name}</div>
                      <div className="text-[11px] text-slate-500">&#8377;{Number(p.sellingPrice).toFixed(2)} / {p.unit}</div>
                      <div className="text-xs font-bold text-slate-700 mt-0.5">Stock: {stock} {p.unit}</div>
                    </div>
                    <div className="flex flex-col items-end gap-1.5">
                      <span className={`px-2 py-0.5 rounded-full text-[10px] font-semibold ${
                        stock === 0 ? 'bg-red-50 text-red-700 border border-red-200' :
                        stock < 10 ? 'bg-amber-50 text-amber-700 border border-amber-200' :
                        'bg-emerald-50 text-emerald-700 border border-emerald-200'
                      }`}>
                        {stock === 0 ? 'Out of Stock' : stock < 10 ? 'Low Stock' : 'In Stock'}
                      </span>
                      <button
                        onClick={() => viewMovements(p)}
                        className="px-2 py-1 text-xs font-semibold text-indigo-600 bg-indigo-50 border border-indigo-200 rounded-lg hover:bg-indigo-100"
                      >
                        History
                      </button>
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
                    <th className="px-4 py-3 text-left">Category</th>
                    <th className="px-4 py-3 text-right">Price</th>
                    <th className="px-4 py-3 text-right">Stock</th>
                    <th className="px-4 py-3 text-left">Unit</th>
                    <th className="px-4 py-3 text-center">Status</th>
                    <th className="px-4 py-3 text-center">Actions</th>
                  </tr>
                </thead>
                <tbody className="divide-y divide-gray-100">
                  {products.map(p => {
                    const stock = Number(p.stockQuantity);
                    return (
                      <tr key={p.id} className="hover:bg-gray-50">
                        <td className="px-4 py-3 font-medium text-gray-800">{p.name}</td>
                        <td className="px-4 py-3 text-gray-600">{p.category || '-'}</td>
                        <td className="px-4 py-3 text-right">&#8377;{Number(p.sellingPrice).toFixed(2)}</td>
                        <td className="px-4 py-3 text-right font-medium">{stock}</td>
                        <td className="px-4 py-3 text-gray-600">{p.unit}</td>
                        <td className="px-4 py-3 text-center">
                          <span className={`px-2 py-1 rounded text-xs font-medium ${
                            stock === 0 ? 'bg-red-100 text-red-700' :
                            stock < 10 ? 'bg-yellow-100 text-yellow-700' :
                            'bg-green-100 text-green-700'
                          }`}>
                            {stock === 0 ? 'Out of Stock' : stock < 10 ? 'Low' : 'In Stock'}
                          </span>
                        </td>
                        <td className="px-4 py-3 text-center">
                          <button onClick={() => viewMovements(p)}
                            className="text-indigo-600 hover:text-indigo-800 text-xs font-medium">
                            Movements
                          </button>
                        </td>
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
