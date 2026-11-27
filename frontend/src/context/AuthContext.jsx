import { createContext, useContext, useState, useEffect } from 'react';

const AuthContext = createContext(null);

export function AuthProvider({ children }) {
  const [user, setUser] = useState(null);
  const [loading, setLoading] = useState(true);

  useEffect(() => {
    const token = localStorage.getItem('token');
    const employeeId = localStorage.getItem('employeeId');
    const name = localStorage.getItem('name');
    const role = localStorage.getItem('role');

    if (token && (employeeId || name)) {
      setUser({
        token,
        employeeId: employeeId || '',
        name: name || employeeId || 'User',
        role: role || 'STAFF',
      });
    }
    setLoading(false);
  }, []);

  const login = (data) => {
    const employeeId = data.employeeId || data.username || '';
    const name = data.name || employeeId;
    const role = data.role || 'STAFF';

    localStorage.setItem('token', data.token);
    localStorage.setItem('employeeId', employeeId);
    localStorage.setItem('name', name);
    localStorage.setItem('role', role);

    setUser({
      token: data.token,
      employeeId,
      name,
      role,
    });
  };

  const logout = () => {
    localStorage.removeItem('token');
    localStorage.removeItem('employeeId');
    localStorage.removeItem('name');
    localStorage.removeItem('role');
    setUser(null);
  };

  const isAdmin = user?.role === 'ADMIN';

  if (loading) return null;

  return (
    <AuthContext.Provider value={{ user, isAdmin, login, logout }}>
      {children}
    </AuthContext.Provider>
  );
}

export function useAuth() {
  const ctx = useContext(AuthContext);
  if (!ctx) throw new Error('useAuth must be used within AuthProvider');
  return ctx;
}
