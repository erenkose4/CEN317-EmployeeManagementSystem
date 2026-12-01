export default function ActivityLog({ activities, title = 'Şirket Aktivite Akışı' }) {
  return (
    <div className="bg-white p-6 rounded-xl shadow-sm border border-gray-200">
      <div className="flex items-center justify-between mb-4">
        <h3 className="text-lg font-bold text-gray-800">{title}</h3>
        <span className="text-xs font-medium text-indigo-600 bg-indigo-50 px-2.5 py-1 rounded-full">
          Yönetici / Admin Görünümü
        </span>
      </div>
      <div className="space-y-3 max-h-48 overflow-y-auto pr-2">
        {activities && activities.length > 0 ? (
          activities.map((act, idx) => (
            <div
              key={idx}
              className="flex items-center justify-between text-sm py-2 border-b border-gray-100 last:border-0 gap-4"
            >
              <span className="text-gray-700">{act.text}</span>
              <span className="text-xs text-gray-400 whitespace-nowrap">{act.time}</span>
            </div>
          ))
        ) : (
          <p className="text-sm text-gray-500">Henüz bir aktivite bulunmuyor.</p>
        )}
      </div>
    </div>
  );
}
