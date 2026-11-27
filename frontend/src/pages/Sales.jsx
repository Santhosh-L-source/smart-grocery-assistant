import { useState, useEffect } from 'react';
import { useAuth } from '../context/AuthContext';
import api from '../services/api';

function formatDate(d) {
  return d.toISOString().split('T')[0];
}

export default function Sales() {
  const { user } = useAuth();
  const isAdmin = user?.role === 'ADMIN';
  const [sales, setSales] = useState([]);
  const [page, setPage] = useState(0);
  const [totalPages, setTotalPages] = useState(0);
  const [date, setDate] = useState('');
  const [invoiceSearch, setInvoiceSearch] = useState('');
  const [selectedSale, setSelectedSale] = useState(null);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState('');

  useEffect(() => {
    fetchSales();
  }, [page, date]);

  const fetchSales = async () => {
    setLoading(true);
    setError('');
    try {
      const params = new URLSearchParams({ page, size: 20 });
      if (date) params.append('date', date);
      const res = await api.get(`/sales?${params}`);
      const data = res.data.data;
      setSales(data.content);
      setTotalPages(data.totalPages);
    } catch (err) {
      setError(err.response?.data?.message || 'Failed to load sales');
    } finally {
      setLoading(false);
    }
  };

  const searchByInvoice = async (e) => {
    e.preventDefault();
    if (!invoiceSearch.trim()) return;
    setLoading(true);
    setError('');
    try {
      const res = await api.get(`/sales/invoice/${encodeURIComponent(invoiceSearch)}`);
      setSelectedSale(res.data.data);
    } catch {
      setError('Invoice not found');
    } finally {
      setLoading(false);
    }
  };

  const viewSale = async (id) => {
    try {
      const res = await api.get(`/sales/${id}`);
      setSelectedSale(res.data.data);
    } catch {
      setError('Failed to load sale details');
    }
  };

  if (selectedSale) {
    return (
      <div>
        <div className="flex items-center gap-4 mb-6">
          <button onClick={() => setSelectedSale(null)}
            className="text-indigo-600 hover:text-indigo-800 text-sm font-medium">&larr; Back</button>
          <h1 className="text-2xl font-bold text-gray-800">Invoice: {selectedSale.invoiceNumber}</h1>
        </div>
        <div className="bg-white rounded-lg shadow p-6 max-w-3xl">
          <div className="flex justify-between mb-4 text-sm text-gray-600">
            <div>
              <span>Date: {new Date(selectedSale.createdAt).toLocaleString()}</span>
              {selectedSale.createdBy && (
                <span className="ml-4 font-medium text-gray-800">
                  Cashier: <span className="text-indigo-600">{selectedSale.createdBy}</span>
                </span>
              )}
            </div>
            <span className={`px-2 py-1 rounded text-xs font-medium ${
              selectedSale.status === 'COMPLETED' ? 'bg-green-100 text-green-700' : 'bg-gray-100 text-gray-700'
            }`}>{selectedSale.status}</span>
          </div>
          <table className="w-full text-sm mb-4">
            <thead className="bg-gray-50 text-gray-600 uppercase text-xs">
              <tr>
                <th className="px-4 py-2 text-left">Product</th>
                <th className="px-4 py-2 text-left">Unit</th>
                <th className="px-4 py-2 text-right">Unit Price</th>
                <th className="px-4 py-2 text-right">Qty</th>
                <th className="px-4 py-2 text-right">Subtotal</th>
              </tr>
            </thead>
            <tbody className="divide-y divide-gray-100">
              {selectedSale.items.map((item, i) => (
                <tr key={i}>
                  <td className="px-4 py-2 font-medium">{item.productName}</td>
                  <td className="px-4 py-2 text-gray-600">{item.unit}</td>
                  <td className="px-4 py-2 text-right">&#8377;{Number(item.unitPrice).toFixed(2)}</td>
                  <td className="px-4 py-2 text-right">{Number(item.quantity)}</td>
                  <td className="px-4 py-2 text-right font-medium">&#8377;{Number(item.subtotal).toFixed(2)}</td>
                </tr>
              ))}
            </tbody>
          </table>
          <div className="border-t pt-3 space-y-1 text-sm">
            <div className="flex justify-between"><span>Subtotal:</span><span>&#8377;{Number(selectedSale.totalAmount).toFixed(2)}</span></div>
            {Number(selectedSale.discount) > 0 && (
              <div className="flex justify-between text-red-600"><span>Discount:</span><span>-&#8377;{Number(selectedSale.discount).toFixed(2)}</span></div>
            )}
            <div className="flex justify-between font-bold text-lg"><span>Total:</span><span>&#8377;{Number(selectedSale.finalAmount).toFixed(2)}</span></div>
          </div>
        </div>
      </div>
    );
  }

  return (
    <div>
      <h1 className="text-2xl font-bold text-gray-800 mb-6">Sales History</h1>

      {error && (
        <div className="mb-4 p-3 bg-red-50 border border-red-200 text-red-700 rounded-lg text-sm">{error}</div>
      )}

      <div className="flex flex-wrap gap-4 mb-4">
        <form onSubmit={searchByInvoice} className="flex gap-2">
          <input type="text" value={invoiceSearch}
            onChange={(e) => setInvoiceSearch(e.target.value)}
            placeholder="Search by invoice number..."
            className="px-3 py-2 border border-gray-300 rounded-lg text-sm outline-none focus:ring-2 focus:ring-indigo-500" />
          <button type="submit" className="bg-indigo-600 text-white px-3 py-2 rounded-lg hover:bg-indigo-700 text-sm">Search</button>
        </form>
        <div className="flex items-center gap-2">
          <button onClick={() => { setDate(formatDate(new Date())); setPage(0); }}
            className="px-3 py-2 text-sm border rounded hover:bg-gray-50">Today</button>
          <button onClick={() => { const d = new Date(); d.setDate(d.getDate()-1); setDate(formatDate(d)); setPage(0); }}
            className="px-3 py-2 text-sm border rounded hover:bg-gray-50">Yesterday</button>
          <input type="date" value={date}
            onChange={(e) => { setDate(e.target.value); setPage(0); }}
            className="px-3 py-2 text-sm border rounded outline-none focus:ring-2 focus:ring-indigo-500" />
          {date && <button onClick={() => { setDate(''); setPage(0); }}
            className="px-3 py-2 text-sm text-red-600 hover:text-red-800">Clear</button>}
        </div>
      </div>

      <div className="bg-white rounded-lg shadow overflow-hidden">
        {loading ? (
          <div className="p-8 text-center text-gray-500">Loading...</div>
        ) : sales.length === 0 ? (
          <div className="p-8 text-center text-gray-500">No sales found.</div>
        ) : (
          <>
            {/* Mobile Sales Cards (< md) */}
            <div className="md:hidden divide-y divide-slate-100 p-2 space-y-2">
              {sales.map((sale) => (
                <div key={sale.id} className="bg-slate-50 border border-slate-200/80 rounded-xl p-3 flex justify-between items-center shadow-2xs">
                  <div>
                    <div className="font-semibold text-slate-900 text-sm">{sale.invoiceNumber}</div>
                    <div className="text-[11px] text-slate-500">{new Date(sale.createdAt).toLocaleDateString()} • {sale.items?.length || 0} items</div>
                    <div className="text-sm font-bold text-emerald-700">&#8377;{Number(sale.finalAmount).toFixed(2)}</div>
                  </div>
                  <div className="flex flex-col items-end gap-1.5">
                    <span className={`px-2 py-0.5 rounded-full text-[10px] font-semibold ${
                      sale.status === 'COMPLETED' ? 'bg-emerald-50 text-emerald-700 border border-emerald-200' : 'bg-gray-100 text-gray-700'
                    }`}>
                      {sale.status}
                    </span>
                    <button
                      onClick={() => viewSale(sale.id)}
                      className="px-2.5 py-1 text-xs font-semibold text-indigo-600 bg-indigo-50 border border-indigo-200 rounded-lg hover:bg-indigo-100"
                    >
                      View
                    </button>
                  </div>
                </div>
              ))}
            </div>

            {/* Desktop Table (>= md) */}
            <div className="hidden md:block overflow-x-auto">
              <table className="w-full text-sm">
                <thead className="bg-gray-50 text-gray-600 uppercase text-xs">
                  <tr>
                    <th className="px-4 py-3 text-left">Invoice</th>
                    <th className="px-4 py-3 text-left">Date</th>
                    {isAdmin && <th className="px-4 py-3 text-left">Sold By</th>}
                    <th className="px-4 py-3 text-right">Items</th>
                    <th className="px-4 py-3 text-right">Total</th>
                    <th className="px-4 py-3 text-center">Status</th>
                    <th className="px-4 py-3 text-center">Action</th>
                  </tr>
                </thead>
                <tbody className="divide-y divide-gray-100">
                  {sales.map(sale => (
                    <tr key={sale.id} className="hover:bg-gray-50">
                      <td className="px-4 py-3 font-medium text-gray-800">{sale.invoiceNumber}</td>
                      <td className="px-4 py-3 text-gray-600">{new Date(sale.createdAt).toLocaleString()}</td>
                      {isAdmin && <td className="px-4 py-3 font-semibold text-gray-700">{sale.createdBy || '-'}</td>}
                      <td className="px-4 py-3 text-right">{sale.items?.length || '-'}</td>
                      <td className="px-4 py-3 text-right font-medium">&#8377;{Number(sale.finalAmount).toFixed(2)}</td>
                      <td className="px-4 py-3 text-center">
                        <span className={`px-2 py-1 rounded text-xs font-medium ${
                          sale.status === 'COMPLETED' ? 'bg-green-100 text-green-700' : 'bg-gray-100 text-gray-700'
                        }`}>{sale.status}</span>
                      </td>
                      <td className="px-4 py-3 text-center">
                        <button onClick={() => viewSale(sale.id)}
                          className="text-indigo-600 hover:text-indigo-800 text-xs font-medium">View</button>
                      </td>
                    </tr>
                  ))}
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
