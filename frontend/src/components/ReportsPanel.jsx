import { useState } from 'react';
import { download, get } from '../api';

const periods = ['Q1', 'Q2', 'Q3', 'Q4', 'ANNUAL'];

export default function ReportsPanel({ departments }) {
  const [filters, setFilters] = useState({ year: new Date().getFullYear(), period: 'Q1', compare_year: '', compare_period: '', department_id: '' });
  const [items, setItems] = useState([]);
  const [error, setError] = useState('');
  const [busy, setBusy] = useState(false);
  const params = () => {
    const query = new URLSearchParams({ year: String(filters.year), period: filters.period });
    if (filters.compare_year) query.set('compare_year', filters.compare_year);
    if (filters.compare_year && filters.compare_period) query.set('compare_period', filters.compare_period);
    if (filters.department_id) query.set('department_id', filters.department_id);
    return query.toString();
  };
  const run = async () => {
    setBusy(true); setError('');
    try { setItems((await get(`/reports/performance?${params()}`)).items); }
    catch (requestError) { setError(requestError.message); }
    finally { setBusy(false); }
  };
  const exportFile = async (type) => {
    setBusy(true); setError('');
    try { await download(`/reports/performance/export.${type}?${params()}`, `performance-report.${type}`); }
    catch (requestError) { setError(requestError.message); }
    finally { setBusy(false); }
  };

  return <section className="bg-white rounded-xl border shadow-sm p-6 space-y-5">
    <div><h2 className="text-xl font-bold">Performans raporu</h2><p className="text-sm text-gray-500 mt-1">Yıl ve dönem sonuçlarını karşılaştırın veya dosya olarak indirin.</p></div>
    {error && <p role="alert" className="p-3 rounded bg-red-50 text-red-700">{error}</p>}
    <div className="grid grid-cols-1 sm:grid-cols-2 lg:grid-cols-5 gap-3">
      <label className="text-sm">Yıl<input type="number" min="2000" max="2100" value={filters.year} onChange={(event) => setFilters({ ...filters, year: event.target.value })} className="mt-1 w-full border rounded px-3 py-2" /></label>
      <label className="text-sm">Dönem<select value={filters.period} onChange={(event) => setFilters({ ...filters, period: event.target.value })} className="mt-1 w-full border rounded px-3 py-2 bg-white">{periods.map((period) => <option key={period}>{period}</option>)}</select></label>
      <label className="text-sm">Karşılaştırma yılı<input type="number" min="2000" max="2100" value={filters.compare_year} onChange={(event) => setFilters({ ...filters, compare_year: event.target.value })} className="mt-1 w-full border rounded px-3 py-2" placeholder="İsteğe bağlı" /></label>
      <label className="text-sm">Karşılaştırma dönemi<select disabled={!filters.compare_year} value={filters.compare_period} onChange={(event) => setFilters({ ...filters, compare_period: event.target.value })} className="mt-1 w-full border rounded px-3 py-2 bg-white"><option value="">Aynı dönem</option>{periods.map((period) => <option key={period}>{period}</option>)}</select></label>
      <label className="text-sm">Departman<select value={filters.department_id} onChange={(event) => setFilters({ ...filters, department_id: event.target.value })} className="mt-1 w-full border rounded px-3 py-2 bg-white"><option value="">Tüm departmanlar</option>{departments.map((department) => <option key={department.id} value={department.id}>{department.name}</option>)}</select></label>
    </div>
    <div className="flex flex-wrap gap-2">
      <button disabled={busy} onClick={run} className="px-4 py-2 rounded-lg bg-indigo-600 text-white">Raporu göster</button>
      <button disabled={busy} onClick={() => exportFile('csv')} className="px-4 py-2 rounded-lg border">CSV indir</button>
      <button disabled={busy} onClick={() => exportFile('xlsx')} className="px-4 py-2 rounded-lg border">XLSX indir</button>
    </div>
    {items.length > 0 && <div className="overflow-x-auto"><table className="w-full text-sm text-left"><thead className="bg-gray-50"><tr>{['Yıl', 'Dönem', 'Kayıt', 'Kalite', 'Verimlilik', 'Takım', 'İletişim', 'İnisiyatif', 'Genel (%)'].map((heading) => <th key={heading} className="px-3 py-2">{heading}</th>)}</tr></thead><tbody className="divide-y">{items.map((row) => <tr key={`${row.year}-${row.period}`}><td className="px-3 py-2">{row.year}</td><td className="px-3 py-2">{row.period}</td><td className="px-3 py-2">{row.record_count}</td><td className="px-3 py-2">{row.quality_score ?? '—'}</td><td className="px-3 py-2">{row.productivity_score ?? '—'}</td><td className="px-3 py-2">{row.teamwork_score ?? '—'}</td><td className="px-3 py-2">{row.communication_score ?? '—'}</td><td className="px-3 py-2">{row.initiative_score ?? '—'}</td><td className="px-3 py-2">{row.overall_average ?? '—'}</td></tr>)}</tbody></table></div>}
    {items.length === 0 && <p className="text-sm text-gray-500">Henüz rapor yüklenmedi veya seçilen filtrelerde kayıt yok.</p>}
  </section>;
}
