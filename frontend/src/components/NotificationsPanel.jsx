export default function NotificationsPanel({ notifications, onRead }) {
  return (
    <section className="bg-white rounded-xl border border-gray-200 shadow-sm overflow-hidden">
      <div className="p-6 border-b">
        <h2 className="text-xl font-bold text-gray-800">Bildirimler</h2>
      </div>
      <div className="divide-y">
        {notifications.map((notification) => (
          <article
            key={notification.id}
            className={`px-6 py-4 flex flex-wrap items-start justify-between gap-x-4 gap-y-2 ${
              notification.read_at ? 'bg-white' : 'bg-indigo-50/40'
            }`}
          >
            <div className="min-w-0 flex-1 basis-44 wrap-break-word">
              <h3 className="font-semibold text-gray-900">{notification.title}</h3>
              <p className="text-sm text-gray-600 mt-1">{notification.body}</p>
              <time className="text-xs text-gray-400">
                {new Date(notification.created_at).toLocaleString('tr-TR')}
              </time>
            </div>
            {!notification.read_at && (
              <button
                onClick={() => onRead(notification.id)}
                className="text-sm text-indigo-700 hover:underline whitespace-nowrap cursor-pointer font-medium"
              >
                Okundu işaretle
              </button>
            )}
          </article>
        ))}
        {notifications.length === 0 && (
          <p className="p-8 text-center text-gray-500 text-sm">Yeni bildiriminiz yok.</p>
        )}
      </div>
    </section>
  );
}
