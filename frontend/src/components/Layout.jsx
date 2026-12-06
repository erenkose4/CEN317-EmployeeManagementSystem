import NotificationMenu from './NotificationMenu';

export default function Layout({ children, currentUser, notifications, onReadNotification, onLogout }) {
  return (
    <div className="min-h-screen bg-gray-100 flex flex-col">
      <header className="bg-white border-b border-gray-200 sticky top-0 z-40">
        <div className="relative max-w-7xl mx-auto px-4 sm:px-6 lg:px-8 h-16 flex items-center justify-between gap-3">
          <div className="flex min-w-0 items-center gap-2 sm:gap-3">
            <div className="bg-indigo-600 text-white font-bold px-3 py-2 rounded-xl text-base shadow-sm">
              EMS
            </div>
            <div>
              <h1 className="text-sm leading-tight font-bold text-gray-800 sm:text-base">Personel Yönetim Sistemi</h1>
              <p className="hidden text-xs text-gray-400 sm:block">3-Tier Kurumsal Platform</p>
            </div>
          </div>

          <div className="flex shrink-0 items-center gap-2 sm:gap-4">
            <div className="text-right hidden sm:block">
              <span className="block text-sm font-semibold text-gray-800">{currentUser?.name}</span>
              <span className="inline-block px-2.5 py-0.5 rounded-full text-xs font-semibold bg-indigo-50 text-indigo-700">
                {currentUser?.role}
              </span>
            </div>
            <NotificationMenu notifications={notifications} onRead={onReadNotification} />
            <button
              onClick={onLogout}
              className="bg-red-50 hover:bg-red-100 text-red-600 font-medium text-sm px-2.5 py-2 sm:px-4 rounded-lg transition-colors cursor-pointer whitespace-nowrap"
            >
              Çıkış Yap
            </button>
          </div>
        </div>
      </header>

      <main className="max-w-7xl mx-auto px-4 sm:px-6 lg:px-8 py-8 w-full flex-1">
        {children}
      </main>
    </div>
  );
}
