import React from 'react';

export default function Layout({ children, onLogout, activeTab, setActiveTab, currentUser }) {
  return (
    <div className="min-h-screen bg-gray-100 flex flex-col">
      {/* Üst Navbar */}
      <header className="bg-white border-b border-gray-200 sticky top-0 z-40">
        <div className="max-w-7xl mx-auto px-4 sm:px-6 lg:px-8 h-16 flex items-center justify-between">
          <div className="flex items-center space-x-3">
            <div className="bg-indigo-600 text-white font-bold p-2 rounded-xl text-lg shadow-sm">
              EMS
            </div>
            <div>
              <h1 className="text-base font-bold text-gray-800">Personel Yönetim Sistemi</h1>
              <p className="text-xs text-gray-400">3-Tier Kurumsal Platform</p>
            </div>
          </div>

          <div className="flex items-center space-x-4">
            <div className="text-right hidden sm:block">
              <span className="block text-sm font-semibold text-gray-800">{currentUser?.name}</span>
              <span className="inline-block px-2 py-0.5 rounded-full text-xs font-semibold bg-indigo-50 text-indigo-700">
                {currentUser?.role}
              </span>
            </div>
            <button
              onClick={onLogout}
              className="bg-red-50 hover:bg-red-100 text-red-600 font-medium text-sm px-4 py-2 rounded-lg transition-colors cursor-pointer"
            >
              Çıkış Yap
            </button>
          </div>
        </div>
      </header>

      {/* Ana İçerik Alanı */}
      <main className="max-w-7xl mx-auto px-4 sm:px-6 lg:px-8 py-8 w-full flex-1">
        {children}
      </main>
    </div>
  );
}