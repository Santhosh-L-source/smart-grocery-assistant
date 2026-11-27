import { useState, useEffect } from 'react';
import { BarChart, Bar, XAxis, YAxis, CartesianGrid, Tooltip, ResponsiveContainer } from 'recharts';
import api from '../services/api';

function formatDate(d) {
  return d.toISOString().split('T')[0];
}

export default function Dashboard() {
  const [date, setDate] = useState(formatDate(new Date()));
  const [dailySales, setDailySales] = useState(null);
  const [productWise, setProductWise] = useState([]);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState('');

  useEffect(() => {
    const fetchData = async () => {
      setLoading(true);
      setError('');
      try {
        const [salesRes, productRes] = await Promise.all([
          api.get(`/dashboard/daily-sales?date=${date}`),
          api.get(`/dashboard/product-wise-sales?date=${date}`),
        ]);
        setDailySales(salesRes.data.data);
        setProductWise(productRes.data.data);
      } catch (err) {
        setError(err.response?.data?.message || 'Failed to load dashboard');
      } finally {
        setLoading(false);
      }
    };
    fetchData();
  }, [date]);

  const setQuickDate = (offset) => {
    const d = new Date();
    d.setDate(d.getDate() + offset);
    setDate(formatDate(d));
  };

  return (
    <div>
      <div className="flex flex-col sm:flex-row justify-between items-start sm:items-center gap-3 mb-6">
        <h1 className="text-2xl font-bold text-gray-800">Dashboard</h1>
        <div className="flex flex-wrap items-center gap-2">
          <button onClick={() => setQuickDate(0)}
            className="px-3 py-1.5 text-xs font-semibold border border-slate-300 rounded-lg bg-white hover:bg-gray-50 shadow-2xs">Today</button>
          <button onClick={() => setQuickDate(-1)}
            className="px-3 py-1.5 text-xs font-semibold border border-slate-300 rounded-lg bg-white hover:bg-gray-50 shadow-2xs">Yesterday</button>
          <input
            type="date"
            value={date}
            onChange={(e) => setDate(e.target.value)}
            className="px-2.5 py-1 text-xs border border-slate-300 rounded-lg bg-white outline-none focus:ring-2 focus:ring-indigo-500 shadow-2xs"
          />
        </div>
      </div>

      {error && (
        <div className="mb-4 p-3 bg-red-50 border border-red-200 text-red-700 rounded-lg text-sm">{error}</div>
      )}

      {loading ? (
        <div className="text-center py-8 text-gray-500">Loading...</div>
      ) : (
        <>
          <div className="bg-white rounded-lg shadow p-6 mb-6 border border-slate-200/80">
            <h2 className="text-lg font-semibold text-gray-700 mb-2">Total Sales</h2>
            <p className="text-4xl font-extrabold text-emerald-600">
              &#8377;{dailySales ? Number(dailySales.totalSales).toLocaleString('en-IN', { minimumFractionDigits: 2 }) : '0.00'}
            </p>
            <p className="text-sm text-gray-500 mt-1">
              {dailySales?.transactionCount || 0} transaction{dailySales?.transactionCount !== 1 ? 's' : ''}
            </p>
          </div>

          <div className="bg-white rounded-lg shadow p-6 border border-slate-200/80">
            <h2 className="text-lg font-semibold text-gray-700 mb-4">Product-Wise Quantity Sold</h2>
            {productWise.length === 0 ? (
              <p className="text-gray-500 text-center py-4">No sales for this date.</p>
            ) : (
              <>
                <div className="mb-6" style={{ height: Math.max(250, productWise.length * 40) }}>
                  <ResponsiveContainer width="100%" height="100%">
                    <BarChart data={productWise} layout="vertical" margin={{ left: 100, right: 30 }}>
                      <CartesianGrid strokeDasharray="3 3" />
                      <XAxis type="number" />
                      <YAxis dataKey="productName" type="category" width={90} tick={{ fontSize: 12 }} />
                      <Tooltip formatter={(v) => [Number(v).toFixed(1), 'Qty']} />
                      <Bar dataKey="totalQuantity" fill="#059669" radius={[0, 4, 4, 0]} />
                    </BarChart>
                  </ResponsiveContainer>
                </div>
                {/* Mobile Cards (< md) */}
                <div className="md:hidden divide-y divide-slate-100 space-y-2">
                  {productWise.map((p, i) => (
                    <div key={i} className="bg-slate-50 border border-slate-200/80 rounded-xl p-3 flex justify-between items-center shadow-2xs">
                      <div>
                        <div className="font-semibold text-slate-900 text-sm">{p.productName}</div>
                        <div className="text-xs text-slate-500 font-medium">{p.unit}</div>
                      </div>
                      <div className="text-right">
                        <span className="text-[10px] uppercase font-bold text-slate-400 block">Sold</span>
                        <span className="text-sm font-bold text-emerald-700">{Number(p.totalQuantity)}</span>
                      </div>
                    </div>
                  ))}
                </div>

                {/* Desktop Table (>= md) */}
                <div className="hidden md:block overflow-x-auto">
                  <table className="w-full text-sm">
                    <thead className="bg-gray-50 text-gray-600 uppercase text-xs">
                      <tr>
                        <th className="px-4 py-3 text-left">Product</th>
                        <th className="px-4 py-3 text-right">Quantity</th>
                        <th className="px-4 py-3 text-left">Unit</th>
                      </tr>
                    </thead>
                    <tbody className="divide-y divide-gray-100">
                      {productWise.map((p, i) => (
                        <tr key={i} className="hover:bg-gray-50">
                          <td className="px-4 py-3 font-medium text-gray-800">{p.productName}</td>
                          <td className="px-4 py-3 text-right">{Number(p.totalQuantity)}</td>
                          <td className="px-4 py-3 text-gray-600">{p.unit}</td>
                        </tr>
                      ))}
                    </tbody>
                  </table>
                </div>
              </>
            )}
          </div>
        </>
      )}
    </div>
  );
}
