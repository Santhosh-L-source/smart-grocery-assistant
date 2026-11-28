import { useState, useEffect, useCallback } from 'react';
import { Link, useNavigate } from 'react-router-dom';
import { useAuth } from '../context/AuthContext';
import api from '../services/api';
import AuthImage from '../components/AuthImage';

function ProductThumb({ product, size = 'w-12 h-12' }) {
  return (
    <AuthImage
      imageId={product.primaryImageId}
      productId={product.id}
      fallbackUrl={product.imageUrl}
      size="thumb"
      alt={product.name}
      className={`${size} object-cover rounded-lg border border-slate-200 bg-white flex-shrink-0`}
    />
  );
}

export default function Products() {
  const navigate = useNavigate();
  const { user } = useAuth();
  const isAdmin = user?.role === 'ADMIN';
  const [products, setProducts] = useState([]);
  const [search, setSearch] = useState('');
  const [page, setPage] = useState(0);
  const [totalPages, setTotalPages] = useState(0);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState('');
  const [successMsg, setSuccessMsg] = useState('');

  const fetchProducts = useCallback(async () => {
    setLoading(true);
    setError('');
    try {
      const endpoint = search.trim()
        ? `/products/search?q=${encodeURIComponent(search)}&page=${page}&size=20`
        : `/products?page=${page}&size=20`;
      const res = await api.get(endpoint);
      const data = res.data.data;
      setProducts(data.content);
      setTotalPages(data.totalPages);
    } catch (err) {
      setError(err.response?.data?.message || 'Failed to load products');
    } finally {
      setLoading(false);
    }
  }, [search, page]);

  useEffect(() => {
    fetchProducts();
  }, [fetchProducts]);

  useEffect(() => {
    setPage(0);
  }, [search]);

  const handleDeactivate = async (id, name) => {
    if (!window.confirm(`Deactivate "${name}"? This will hide it from active products.`)) return;
    try {
      await api.delete(`/products/${id}`);
      setSuccessMsg(`"${name}" deactivated successfully`);
      setTimeout(() => setSuccessMsg(''), 3000);
      fetchProducts();
    } catch (err) {
      setError(err.response?.data?.message || 'Failed to deactivate product');
    }
  };

  return (
    <div>
      <div className="flex flex-wrap justify-between items-center mb-6 gap-3">
        <h1 className="text-2xl font-bold text-gray-800">Products</h1>

        {isAdmin && (
          <Link
            to="/products/new"
            className="bg-indigo-600 text-white px-4 py-2 rounded-lg hover:bg-indigo-700 transition-colors text-sm font-medium"
          >
            + Add Product
          </Link>
        )}
      </div>

      {successMsg && (
        <div className="mb-4 p-3 bg-green-50 border border-green-200 text-green-700 rounded-lg text-sm">
          {successMsg}
        </div>
      )}
      {error && (
        <div className="mb-4 p-3 bg-red-50 border border-red-200 text-red-700 rounded-lg text-sm">
          {error}
        </div>
      )}

      <div className="mb-4">
        <input
          type="text"
          placeholder="Search products by name..."
          value={search}
          onChange={(e) => setSearch(e.target.value)}
          className="w-full px-4 py-2 border border-gray-300 rounded-lg focus:ring-2 focus:ring-indigo-500 focus:border-transparent outline-none text-sm"
        />
      </div>

      <div className="bg-white rounded-lg shadow overflow-hidden">
        {loading ? (
          <div className="p-8 text-center text-gray-500">Loading...</div>
        ) : products.length === 0 ? (
          <div className="p-8 text-center text-gray-500">
            {search ? 'No products match your search.' : 'No products yet. Add your first product!'}
          </div>
        ) : (
          <div>
            {/* Mobile Cards View (< md) */}
            <div className="md:hidden divide-y divide-slate-100 p-2 space-y-2">
              {products.map((p) => (
                <div key={p.id} className="bg-slate-50 border border-slate-200/80 rounded-xl p-3 flex items-center justify-between gap-3 shadow-2xs">
                  <div className="flex items-center gap-3 min-w-0">
                    <ProductThumb product={p} size="w-12 h-12" />
                    <div className="min-w-0">
                      <div className="font-semibold text-slate-900 text-sm truncate">{p.name}</div>
                      <div className="text-xs text-slate-500 font-medium">{p.unit}</div>
                      <div className="text-sm font-bold text-emerald-700">&#8377;{Number(p.sellingPrice).toFixed(2)}</div>
                    </div>
                  </div>
                  <div className="flex flex-col gap-1 items-end flex-shrink-0">
                    <button
                      onClick={() => navigate('/billing', { state: { addProduct: p, addQuantity: 1 } })}
                      className="px-2.5 py-1 bg-emerald-600 text-white rounded-lg text-xs font-semibold hover:bg-emerald-700 shadow-2xs"
                    >
                      + Bill
                    </button>
                    {isAdmin && (
                      <div className="flex gap-2 text-[11px]">
                        <Link to={`/products/${p.id}/edit`} className="text-indigo-600 font-medium">Edit</Link>
                        <button onClick={() => handleDeactivate(p.id, p.name)} className="text-red-500 font-medium">Del</button>
                      </div>
                    )}
                  </div>
                </div>
              ))}
            </div>

            {/* Desktop Table (>= md) */}
            <div className="hidden md:block overflow-x-auto">
              <table className="w-full text-sm">
                <thead className="bg-gray-50 text-gray-600 uppercase text-xs">
                  <tr>
                    <th className="px-4 py-3 text-left">Name</th>
                    <th className="px-4 py-3 text-right">Price</th>
                    <th className="px-4 py-3 text-left">Unit</th>
                    {isAdmin && <th className="px-4 py-3 text-center">Actions</th>}
                  </tr>
                </thead>
                <tbody className="divide-y divide-gray-100">
                  {products.map((p) => (
                    <tr key={p.id} className="hover:bg-gray-50">
                      <td className="px-4 py-3 font-medium text-gray-800">
                        <div className="flex items-center gap-3">
                          <ProductThumb product={p} size="w-9 h-9" />
                          <span>{p.name}</span>
                        </div>
                      </td>
                      <td className="px-4 py-3 text-right font-medium">&#8377;{Number(p.sellingPrice).toFixed(2)}</td>
                      <td className="px-4 py-3 text-gray-600">{p.unit}</td>
                      {isAdmin && (
                        <td className="px-4 py-3 text-center space-x-2">
                          <Link
                            to={`/products/${p.id}/edit`}
                            className="text-indigo-600 hover:text-indigo-800 text-xs font-medium"
                          >
                            Edit
                          </Link>
                          <button
                            onClick={() => handleDeactivate(p.id, p.name)}
                            className="text-red-600 hover:text-red-800 text-xs font-medium"
                          >
                            Deactivate
                          </button>
                        </td>
                      )}
                    </tr>
                  ))}
                </tbody>
              </table>
            </div>
          </div>
        )}

        {totalPages > 1 && (
          <div className="flex justify-center items-center gap-4 py-4 border-t border-gray-100">
            <button
              onClick={() => setPage((p) => Math.max(0, p - 1))}
              disabled={page === 0}
              className="px-3 py-1 text-sm border rounded disabled:opacity-50 disabled:cursor-not-allowed hover:bg-gray-50"
            >
              Previous
            </button>
            <span className="text-sm text-gray-600">
              Page {page + 1} of {totalPages}
            </span>
            <button
              onClick={() => setPage((p) => Math.min(totalPages - 1, p + 1))}
              disabled={page >= totalPages - 1}
              className="px-3 py-1 text-sm border rounded disabled:opacity-50 disabled:cursor-not-allowed hover:bg-gray-50"
            >
              Next
            </button>
          </div>
        )}
      </div>
    </div>
  );
}
