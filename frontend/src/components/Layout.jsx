import { Outlet } from 'react-router-dom';
import Sidebar from './Sidebar';

export default function Layout() {
  return (
    <div className="min-h-screen bg-slate-50 flex flex-col">
      <Sidebar />
      <main className="flex-1 px-4 pt-[calc(env(safe-area-inset-top,0px)+76px)] pb-28 md:p-8 md:ml-64 md:pt-8 md:pb-8 transition-all">
        <div className="max-w-7xl mx-auto space-y-5">
          <Outlet />
        </div>
      </main>
    </div>
  );
}
