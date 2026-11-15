import React from 'react';

export default function ActivityLog({ activities }) {
  return (
    <div className="bg-white p-6 rounded-xl shadow-sm border border-gray-200 mb-6">
      <h3 className="text-lg font-bold text-gray-800 mb-4">Şirket Aktivite Akışı</h3>
      <div className="space-y-3 max-h-48 overflow-y-auto pr-2">
        {activities && activities.length > 0 ? (
          activities.map((act, idx) => (
            <div key={idx} className="flex items-center justify-between text-sm py-2 border-b border-gray-100 last:border-0">
              <span className="text-gray-700">{act.text}</span>
              <span className="text-xs text-gray-400 whitespace-nowrap ml-4">{act.time}</span>
            </div>
          ))
        ) : (
          <p className="text-sm text-gray-500">Henüz bir aktivite bulunmuyor.</p>
        )}
      </div>
    </div>
  );
}