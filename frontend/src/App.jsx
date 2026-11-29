import { BrowserRouter, Routes, Route, Navigate } from 'react-router-dom';
import { AuthProvider, useAuth } from './context/AuthContext';
import { LanguageProvider } from './context/LanguageContext';
import PrivateRoute from './components/PrivateRoute';
import AdminRoute from './components/AdminRoute';
import Layout from './components/Layout';
import Dashboard from './pages/Dashboard';
import AdminDashboard from './pages/AdminDashboard';
import Products from './pages/Products';
import ProductForm from './pages/ProductForm';
import ScanAndBill from './pages/ScanAndBill';
import Billing from './pages/Billing';
import VoiceAssistant from './pages/VoiceAssistant';
import PriceHistory from './pages/PriceHistory';
import Inventory from './pages/Inventory';
import Sales from './pages/Sales';
import Login from './pages/Login';

function HomeRoute() {
  const { user } = useAuth();
  if (user?.role === 'ADMIN') {
    return <Navigate to="/admin" replace />;
  }
  return <Navigate to="/scan" replace />;
}

export default function App() {
  return (
    <LanguageProvider>
      <AuthProvider>
        <BrowserRouter>
          <Routes>
            <Route path="/login" element={<Login />} />
            <Route element={<PrivateRoute><Layout /></PrivateRoute>}>
              {/* Common / Staff Accessible Routes */}
              <Route index element={<HomeRoute />} />
              <Route path="scan" element={<ScanAndBill />} />
              <Route path="billing" element={<Billing />} />

              <Route path="products" element={<Products />} />

              {/* Admin-Only Routes */}
              <Route element={<AdminRoute />}>
                <Route path="dashboard" element={<Dashboard />} />
                <Route path="admin" element={<AdminDashboard />} />
                <Route path="sales" element={<Sales />} />
                <Route path="products/new" element={<ProductForm />} />
                <Route path="products/:id/edit" element={<ProductForm />} />
                <Route path="voice" element={<VoiceAssistant />} />
                <Route path="price-history" element={<PriceHistory />} />
                <Route path="inventory" element={<Inventory />} />
              </Route>
            </Route>
          </Routes>
        </BrowserRouter>
      </AuthProvider>
    </LanguageProvider>
  );
}
