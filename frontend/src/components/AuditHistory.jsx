import { useEffect, useState } from 'react';
import { get } from '../api';

export default function AuditHistory() {
  const [category, setCategory] = useState('');
  const [page, setPage] = useState(0);
  const [result, setResult] = useState({ items: [], total: 0, limit: 20 });
  const [error, setError] = useState('');

  useEffect(() => {
    const query = new URLSearchParams({ limit: '20', offset: String(page * 20) });
    if (category) query.set('category', category);
    get(`/history/audit?${query}`)
      .then(setResult)
      .catch((requestError) => setError(requestError.message));
  }, [category, page]);

  return (
    <section className="bg-white rounded-xl border border-gray-200 shadow-sm overflow-hidden">
      <div className="p-6 border-b flex flex-wrap items-center justify-between gap-3">
        <div>
          <h2 className="text-xl font-bold text-gray-800">İşlem Geçmişi</h2>
          <p className="text-sm text-gray-500">Parola ve maaş değerleri güvenlik nedeniyle gösterilmez.</p>
        </div>
        <select
          aria-label="Kategori filtresi"
          value={category}
          onChange={(event) => {
            setCategory(event.target.value);
            setPage(0);
          }}
          className="border border-gray-300 rounded-lg px-3 py-2 bg-white text-sm"
        >
          <option value="">Tüm kategoriler</option>
          {['AUTH', 'EMPLOYEE', 'DEPARTMENT', 'LEAVE', 'PERFORMANCE'].map((value) => (
            <option key={value}>{value}</option>
          ))}
        </select>
      </div>
      {error && (
        <p role="alert" className="m-5 p-3 rounded-lg bg-red-50 text-red-700 text-sm">
          {error}
        </p>
      )}
      <div className="divide-y">
        {result.items.map((event) => (
          <article key={event.id} className="px-6 py-4 flex flex-wrap justify-between gap-2">
            <div>
              <span className="font-semibold text-gray-900">
                {event.category} · {event.action}
              </span>
              <p className="text-sm text-gray-600">
                {event.description} · Kayıt #{event.subject_id ?? '—'} · İşlemi yapan #{event.actor_id ?? '—'}
              </p>
            </div>
            <time className="text-xs text-gray-500">
              {new Date(event.created_at).toLocaleString('tr-TR')}
            </time>
          </article>
        ))}
        {result.items.length === 0 && !error && (
          <p className="p-8 text-center text-gray-500 text-sm">Kayıt bulunamadı.</p>
        )}
      </div>
      <div className="p-4 border-t flex items-center justify-between text-sm">
        <span className="text-gray-600">Toplam {result.total} kayıt</span>
        <div className="flex gap-2">
          <button
            disabled={page === 0}
            onClick={() => setPage(page - 1)}
            className="px-3 py-1 border rounded-lg disabled:opacity-40 cursor-pointer"
          >
            Önceki
          </button>
          <button
            disabled={(page + 1) * 20 >= result.total}
            onClick={() => setPage(page + 1)}
            className="px-3 py-1 border rounded-lg disabled:opacity-40 cursor-pointer"
          >
            Sonraki
          </button>
        </div>
      </div>
    </section>
  );
}
