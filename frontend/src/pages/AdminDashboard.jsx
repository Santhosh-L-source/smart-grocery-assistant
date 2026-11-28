import { useState, useEffect, useCallback } from 'react';
import { Link, useNavigate } from 'react-router-dom';
import api from '../services/api';
import AuthImage from '../components/AuthImage';

export default function AdminDashboard() {
  const navigate = useNavigate();
  const [products, setProducts] = useState([]);
  const [search, setSearch] = useState('');
  const [statusFilter, setStatusFilter] = useState('ALL'); // ALL, ACTIVE, INACTIVE
  const [page, setPage] = useState(0);
  const [totalPages, setTotalPages] = useState(0);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState('');
  const [successMsg, setSuccessMsg] = useState('');
  const [pendingCorrections, setPendingCorrections] = useState([]);
  const [calibrationReport, setCalibrationReport] = useState(null);
  const [calibrating, setCalibrating] = useState(false);

  const fetchPendingCorrections = useCallback(async () => {
    try {
      const res = await api.get('/recognition/corrections/pending');
      setPendingCorrections(res.data?.data || []);
    } catch {}
  }, []);

  const handleApproveCorrection = async (imageId) => {
    try {
      await api.post(`/recognition/corrections/${imageId}/approve`);
      setSuccessMsg('Photo correction approved and added to recognition index.');
      setTimeout(() => setSuccessMsg(''), 3000);
      fetchPendingCorrections();
      fetchAdminProducts();
    } catch (err) {
      setError(err.response?.data?.message || 'Failed to approve correction');
    }
  };

  const handleRejectCorrection = async (imageId) => {
    try {
      await api.post(`/recognition/corrections/${imageId}/reject`);
      setSuccessMsg('Photo correction rejected and removed.');
      setTimeout(() => setSuccessMsg(''), 3000);
      fetchPendingCorrections();
    } catch (err) {
      setError(err.response?.data?.message || 'Failed to reject correction');
    }
  };

  const handleRunCalibration = async () => {
    setCalibrating(true);
    setError('');
    try {
      const res = await api.get('/recognition/calibration');
      setCalibrationReport(res.data?.data || null);
    } catch (err) {
      setError(err.response?.data?.message || 'Failed to run calibration');
    } finally {
      setCalibrating(false);
    }
  };

  const fetchAdminProducts = useCallback(async () => {
    setLoading(true);
    setError('');
    try {
      // Backend supports includeInactive=true for full catalog management
      let endpoint = `/products?includeInactive=true&page=${page}&size=20`;
      if (search.trim()) {
        endpoint = `/products/search?q=${encodeURIComponent(search)}&page=${page}&size=20`;
      }
      const res = await api.get(endpoint);
      const data = res.data.data;
      let list = data.content || [];
      if (statusFilter === 'ACTIVE') {
        list = list.filter((p) => p.active);
      } else if (statusFilter === 'INACTIVE') {
        list = list.filter((p) => !p.active);
      }
      setProducts(list);
      setTotalPages(data.totalPages || 0);
    } catch (err) {
      setError(err.response?.data?.message || 'Failed to load products');
    } finally {
      setLoading(false);
    }
  }, [search, statusFilter, page]);

  useEffect(() => {
    fetchAdminProducts();
    fetchPendingCorrections();
  }, [fetchAdminProducts, fetchPendingCorrections]);

  const handleDeactivate = async (id, name) => {
    if (!window.confirm(`Deactivate "${name}"? It will be hidden from staff billing.`)) return;
    try {
      await api.delete(`/products/${id}`);
      setSuccessMsg(`"${name}" deactivated successfully.`);
      setTimeout(() => setSuccessMsg(''), 3000);
      fetchAdminProducts();
    } catch (err) {
      setError(err.response?.data?.message || 'Failed to deactivate product');
    }
  };

  const handleReactivate = async (id, name) => {
    try {
      await api.post(`/products/${id}/reactivate`);
      setSuccessMsg(`"${name}" reactivated successfully.`);
      setTimeout(() => setSuccessMsg(''), 3000);
      fetchAdminProducts();
    } catch (err) {
      setError(err.response?.data?.message || 'Failed to reactivate product');
    }
  };

  return (
    <div className="space-y-6">
      {/* Header */}
      <div className="flex flex-wrap items-center justify-between gap-4">
        <div>
          <div className="flex items-center gap-3">
            <h1 className="text-2xl font-bold text-gray-900">Admin Dashboard</h1>
            <span className="bg-amber-100 text-amber-800 text-xs px-2.5 py-0.5 rounded-full font-semibold border border-amber-200">
              Admin Exclusive
            </span>
          </div>
          <p className="text-gray-500 text-sm mt-1">
            Store management, catalog administration, and audit controls.
          </p>
        </div>

        <Link
          to="/products/new"
          className="inline-flex items-center gap-2 bg-indigo-600 hover:bg-indigo-700 text-white px-4 py-2 rounded-lg text-sm font-semibold transition-colors shadow-sm"
        >
          <span>➕</span>
          <span>Add New Product</span>
        </Link>
      </div>

      {/* Notifications */}
      {successMsg && (
        <div className="p-4 bg-emerald-50 border border-emerald-200 text-emerald-800 rounded-lg text-sm flex items-center justify-between">
          <span>✅ {successMsg}</span>
          <button onClick={() => setSuccessMsg('')} className="text-emerald-600 hover:text-emerald-800 font-bold">&times;</button>
        </div>
      )}
      {error && (
        <div className="p-4 bg-red-50 border border-red-200 text-red-800 rounded-lg text-sm flex items-center justify-between">
          <span>⚠️ {error}</span>
          <button onClick={() => setError('')} className="text-red-600 hover:text-red-800 font-bold">&times;</button>
        </div>
      )}

      {/* Quick Links Section */}
      <div className="grid grid-cols-1 sm:grid-cols-2 lg:grid-cols-4 gap-4">
        <Link
          to="/price-history"
          className="bg-white p-5 rounded-xl border border-gray-200 shadow-sm hover:border-emerald-400 hover:shadow-md transition-all group"
        >
          <div className="text-2xl mb-2 group-hover:scale-110 transition-transform">📈</div>
          <h3 className="font-semibold text-gray-900 group-hover:text-emerald-700">Price History</h3>
          <p className="text-xs text-gray-500 mt-1">Audit price changes and review historical adjustments.</p>
        </Link>

        <Link
          to="/inventory"
          className="bg-white p-5 rounded-xl border border-gray-200 shadow-sm hover:border-emerald-400 hover:shadow-md transition-all group"
        >
          <div className="text-2xl mb-2 group-hover:scale-110 transition-transform">🏪</div>
          <h3 className="font-semibold text-gray-900 group-hover:text-emerald-700">Inventory Adjustments</h3>
          <p className="text-xs text-gray-500 mt-1">Record purchases, returns, and inventory stock audits.</p>
        </Link>

        <Link
          to="/voice"
          className="bg-white p-5 rounded-xl border border-gray-200 shadow-sm hover:border-emerald-400 hover:shadow-md transition-all group"
        >
          <div className="text-2xl mb-2 group-hover:scale-110 transition-transform">🎤</div>
          <h3 className="font-semibold text-gray-900 group-hover:text-emerald-700">Voice Price Assistant</h3>
          <p className="text-xs text-gray-500 mt-1">Voice-enabled price updates in English and Tamil.</p>
        </Link>

        <Link
          to="/sales"
          className="bg-white p-5 rounded-xl border border-gray-200 shadow-sm hover:border-emerald-400 hover:shadow-md transition-all group"
        >
          <div className="text-2xl mb-2 group-hover:scale-110 transition-transform">💰</div>
          <h3 className="font-semibold text-gray-900 group-hover:text-emerald-700">Sales Traceability</h3>
          <p className="text-xs text-gray-500 mt-1">View all employee sales with cashier identification.</p>
        </Link>
      </div>

      {/* Product Management Section */}
      <div className="bg-white rounded-xl border border-gray-200 shadow-sm overflow-hidden">
        <div className="p-5 border-b border-gray-100 flex flex-wrap items-center justify-between gap-4">
          <div>
            <h2 className="text-lg font-bold text-gray-900">Product Catalog Management</h2>
            <p className="text-xs text-gray-500 mt-0.5">Add, edit, deactivate, or reactivate store items.</p>
          </div>

          <div className="flex flex-wrap items-center gap-3">
            <input
              type="text"
              placeholder="Search products..."
              value={search}
              onChange={(e) => setSearch(e.target.value)}
              className="px-3.5 py-1.5 border border-gray-300 rounded-lg text-sm outline-none focus:ring-2 focus:ring-indigo-500"
            />

            <select
              value={statusFilter}
              onChange={(e) => setStatusFilter(e.target.value)}
              className="px-3 py-1.5 border border-gray-300 rounded-lg text-sm outline-none focus:ring-2 focus:ring-indigo-500 bg-white"
            >
              <option value="ALL">All Statuses</option>
              <option value="ACTIVE">Active Only</option>
              <option value="INACTIVE">Inactive Only</option>
            </select>
          </div>
        </div>

        {/* Table & Mobile Cards */}
        <div>
          {loading ? (
            <div className="p-10 text-center text-gray-400">Loading catalog...</div>
          ) : products.length === 0 ? (
            <div className="p-10 text-center text-gray-500">
              No products found matching criteria.
            </div>
          ) : (
            <>
              {/* Mobile Cards View (< md) */}
              <div className="md:hidden divide-y divide-slate-100 p-2 space-y-2">
                {products.map((p) => (
                  <div key={p.id} className="bg-slate-50 border border-slate-200/80 rounded-xl p-3 flex items-center justify-between gap-3 shadow-2xs">
                    <div className="flex items-center gap-3 min-w-0">
                      <AuthImage
                        imageId={p.primaryImageId}
                        productId={p.id}
                        fallbackUrl={p.imageUrl}
                        size="thumb"
                        alt={p.name}
                        className="w-12 h-12 object-cover rounded-lg border border-slate-200 bg-white flex-shrink-0"
                      />
                      <div className="min-w-0">
                        <div className="font-semibold text-slate-900 text-sm truncate">{p.name}</div>
                        <div className="text-xs text-slate-500 font-medium">{p.unit}</div>
                        <div className="text-sm font-bold text-emerald-700">&#8377;{Number(p.sellingPrice).toFixed(2)}</div>
                      </div>
                    </div>
                    <div className="flex flex-col gap-1.5 items-end flex-shrink-0">
                      <span
                        className={`text-[10px] px-2 py-0.5 rounded-full font-semibold ${
                          p.active
                            ? 'bg-emerald-50 text-emerald-700 border border-emerald-200'
                            : 'bg-gray-100 text-gray-600 border border-gray-200'
                        }`}
                      >
                        {p.active ? 'Active' : 'Inactive'}
                      </span>
                      <div className="flex gap-2 text-xs">
                        <button
                          onClick={() => navigate(`/products/${p.id}/edit`)}
                          className="text-indigo-600 font-semibold"
                        >
                          Edit
                        </button>
                        {p.active ? (
                          <button
                            onClick={() => handleDeactivate(p.id, p.name)}
                            className="text-red-500 font-semibold"
                          >
                            Deactivate
                          </button>
                        ) : (
                          <button
                            onClick={() => handleReactivate(p.id, p.name)}
                            className="text-emerald-600 font-semibold"
                          >
                            Reactivate
                          </button>
                        )}
                      </div>
                    </div>
                  </div>
                ))}
              </div>

              {/* Desktop Table (>= md) */}
              <div className="hidden md:block overflow-x-auto">
                <table className="w-full text-sm text-left">
                  <thead className="bg-gray-50 text-gray-600 text-xs uppercase font-semibold">
                    <tr>
                      <th className="px-5 py-3">Product Name</th>
                      <th className="px-5 py-3 text-right">Price</th>
                      <th className="px-5 py-3">Unit</th>
                      <th className="px-5 py-3 text-center">Status</th>
                      <th className="px-5 py-3 text-center">Actions</th>
                    </tr>
                  </thead>
                  <tbody className="divide-y divide-gray-100">
                    {products.map((p) => (
                      <tr key={p.id} className="hover:bg-gray-50/80 transition-colors">
                        <td className="px-5 py-3.5 font-semibold text-gray-900">
                          <div className="flex items-center gap-3">
                            <AuthImage
                              imageId={p.primaryImageId}
                              productId={p.id}
                              fallbackUrl={p.imageUrl}
                              size="thumb"
                              alt={p.name}
                              className="w-10 h-10 object-cover rounded-lg border border-gray-200 bg-white flex-shrink-0"
                            />
                            <span>{p.name}</span>
                          </div>
                        </td>
                        <td className="px-5 py-3.5 text-right font-bold text-gray-900">
                          &#8377;{Number(p.sellingPrice).toFixed(2)}
                        </td>
                        <td className="px-5 py-3.5 text-gray-600">{p.unit}</td>
                        <td className="px-5 py-3.5 text-center">
                          <span
                            className={`text-xs px-2.5 py-0.5 rounded-full font-medium ${
                              p.active
                                ? 'bg-emerald-50 text-emerald-700 border border-emerald-200'
                                : 'bg-gray-100 text-gray-600 border border-gray-200'
                            }`}
                          >
                            {p.active ? 'Active' : 'Deactivated'}
                          </span>
                        </td>
                        <td className="px-5 py-3.5 text-center">
                          <div className="flex items-center justify-center gap-2">
                            <button
                              onClick={() => navigate(`/products/${p.id}/edit`)}
                              className="px-2.5 py-1 text-xs font-semibold text-indigo-600 hover:text-indigo-800 hover:bg-indigo-50 rounded"
                            >
                              Edit
                            </button>
                            {p.active ? (
                              <button
                                onClick={() => handleDeactivate(p.id, p.name)}
                                className="px-2.5 py-1 text-xs font-semibold text-red-600 hover:text-red-800 hover:bg-red-50 rounded"
                              >
                                Deactivate
                              </button>
                            ) : (
                              <button
                                onClick={() => handleReactivate(p.id, p.name)}
                                className="px-2.5 py-1 text-xs font-semibold text-emerald-600 hover:text-emerald-800 hover:bg-emerald-50 rounded"
                              >
                                Reactivate
                              </button>
                            )}
                          </div>
                        </td>
                      </tr>
                    ))}
                  </tbody>
                </table>
              </div>
            </>
          )}
        </div>

        {/* Pagination */}
        {totalPages > 1 && (
          <div className="p-4 border-t border-gray-100 flex items-center justify-between text-sm">
            <span className="text-gray-500">
              Page {page + 1} of {totalPages}
            </span>
            <div className="flex gap-2">
              <button
                onClick={() => setPage((p) => Math.max(0, p - 1))}
                disabled={page === 0}
                className="px-3 py-1 border border-gray-300 rounded text-sm disabled:opacity-50 hover:bg-gray-50"
              >
                Previous
              </button>
              <button
                onClick={() => setPage((p) => Math.min(totalPages - 1, p + 1))}
                disabled={page >= totalPages - 1}
                className="px-3 py-1 border border-gray-300 rounded text-sm disabled:opacity-50 hover:bg-gray-50"
              >
                Next
              </button>
            </div>
          </div>
        )}
      </div>

      {/* Pending Photo Corrections Section */}
      <div className="bg-white rounded-xl border border-gray-200 shadow-sm p-5 space-y-4">
        <div className="flex items-center justify-between">
          <div>
            <h2 className="text-lg font-bold text-gray-900">
              Pending photo corrections ({pendingCorrections.length})
            </h2>
            <p className="text-xs text-gray-500">
              Review staff-submitted product photos before enabling them for recognition matching.
            </p>
          </div>
        </div>

        {pendingCorrections.length === 0 ? (
          <div className="p-6 text-center text-xs text-gray-500 bg-gray-50 rounded-lg border border-gray-100">
            No pending photo corrections.
          </div>
        ) : (
          <div className="grid grid-cols-1 sm:grid-cols-2 lg:grid-cols-3 gap-4">
            {pendingCorrections.map((corr) => (
              <div
                key={corr.imageId}
                className="border border-gray-200 rounded-xl p-3.5 bg-slate-50 flex flex-col gap-3"
              >
                <div className="flex items-center gap-3">
                  <AuthImage
                    imageId={corr.imageId}
                    size="thumb"
                    alt={corr.productName}
                    className="w-16 h-16 object-cover rounded-lg border border-gray-300 bg-white flex-shrink-0"
                  />
                  <div className="min-w-0">
                    <div className="font-bold text-sm text-gray-900 truncate">{corr.productName}</div>
                    <div className="text-xs text-gray-500">
                      Submitted by: {corr.submittedBy || 'Staff'}
                    </div>
                    <div className="text-[11px] text-gray-400">
                      {corr.createdAt ? new Date(corr.createdAt).toLocaleString() : ''}
                    </div>
                  </div>
                </div>
                <div className="flex gap-2">
                  <button
                    type="button"
                    onClick={() => handleApproveCorrection(corr.imageId)}
                    className="flex-1 bg-emerald-600 hover:bg-emerald-700 text-white py-1.5 rounded-lg text-xs font-bold"
                  >
                    Approve
                  </button>
                  <button
                    type="button"
                    onClick={() => handleRejectCorrection(corr.imageId)}
                    className="flex-1 bg-red-600 hover:bg-red-700 text-white py-1.5 rounded-lg text-xs font-bold"
                  >
                    Reject
                  </button>
                </div>
              </div>
            ))}
          </div>
        )}
      </div>

      {/* Recognition Calibration Section */}
      <div className="bg-white rounded-xl border border-gray-200 shadow-sm p-5 space-y-4">
        <div className="flex flex-wrap items-center justify-between gap-3">
          <div>
            <h2 className="text-lg font-bold text-gray-900">Recognition Calibration</h2>
            <p className="text-xs text-gray-500">
              Hold-out validation across enrolled photos. Calibrate with your own products.
            </p>
          </div>
          <button
            type="button"
            onClick={handleRunCalibration}
            disabled={calibrating}
            className="bg-indigo-600 hover:bg-indigo-700 text-white px-4 py-2 rounded-lg text-xs font-bold disabled:opacity-50"
          >
            {calibrating ? 'Running Hold-Out Test...' : 'Run Calibration'}
          </button>
        </div>

        {calibrationReport && (
          <div className="space-y-3 text-xs">
            <div className="grid grid-cols-2 sm:grid-cols-4 gap-3">
              <div className="p-3 bg-slate-50 rounded-lg border border-slate-200">
                <div className="text-slate-500">Top-1 Accuracy</div>
                <div className="text-lg font-extrabold text-emerald-700">
                  {(calibrationReport.top1Accuracy * 100).toFixed(1)}%
                </div>
              </div>
              <div className="p-3 bg-slate-50 rounded-lg border border-slate-200">
                <div className="text-slate-500">Same-Product Avg</div>
                <div className="text-lg font-extrabold text-slate-900">
                  {calibrationReport.averageSameProductSimilarity.toFixed(3)}
                </div>
              </div>
              <div className="p-3 bg-slate-50 rounded-lg border border-slate-200">
                <div className="text-slate-500">Recommended HIGH</div>
                <div className="text-lg font-extrabold text-indigo-700">
                  {calibrationReport.recommendedHighThreshold.toFixed(2)}
                </div>
              </div>
              <div className="p-3 bg-slate-50 rounded-lg border border-slate-200">
                <div className="text-slate-500">Recommended LOW</div>
                <div className="text-lg font-extrabold text-amber-700">
                  {calibrationReport.recommendedLowThreshold.toFixed(2)}
                </div>
              </div>
            </div>
            <p className="text-[11px] text-slate-500 italic">{calibrationReport.note}</p>
          </div>
        )}
      </div>
    </div>
  );
}
