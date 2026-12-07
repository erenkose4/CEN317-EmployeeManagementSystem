import { useMemo, useState } from 'react';
import {
  Bar,
  BarChart,
  CartesianGrid,
  Legend,
  ResponsiveContainer,
  Tooltip,
  XAxis,
  YAxis,
} from 'recharts';
import { download, get } from '../api';
import { PERFORMANCE_PERIODS } from '../performance';

const SERIES_COLORS = ['#4F46E5', '#10B981'];

export default function ReportsPanel({ departments, employees }) {
  const [filters, setFilters] = useState({
    year: new Date().getFullYear(),
    period: 'Q1',
    compare_year: '',
    compare_period: '',
    department_id: '',
    employee_id: '',
  });
  const [report, setReport] = useState(null);
  const [error, setError] = useState('');
  const [busy, setBusy] = useState(false);

  const params = new URLSearchParams({ year: String(filters.year), period: filters.period });
  if (filters.compare_year) params.set('compare_year', filters.compare_year);
  if (filters.compare_year && filters.compare_period) params.set('compare_period', filters.compare_period);
  if (filters.department_id) params.set('department_id', filters.department_id);
  if (filters.employee_id) params.set('employee_id', filters.employee_id);
  const query = params.toString();
  const items = report?.query === query ? report.items : null;
  const reportEmployees = employees.filter((employee) => !employee.roles.some((role) => role.name === 'SYSTEM_ADMIN'));

  const run = async () => {
    setBusy(true);
    setError('');
    try {
      const result = await get(`/reports/performance?${query}`);
      setReport({ query, items: result.items });
    } catch (requestError) {
      setError(requestError.message);
    } finally {
      setBusy(false);
    }
  };

  const exportFile = async (type) => {
    setBusy(true);
    setError('');
    try {
      const filename = filters.employee_id ? `performance-report-employee-${filters.employee_id}` : 'performance-report';
      await download(`/reports/performance/export.${type}?${query}`, `${filename}.${type}`);
    } catch (requestError) {
      setError(requestError.message);
    } finally {
      setBusy(false);
    }
  };

  const competencyChartData = useMemo(() => {
    if (!items?.length) return [];
    const metrics = [
      ['quality_score', 'İş Kalitesi'],
      ['productivity_score', 'Verimlilik'],
      ['teamwork_score', 'Takım Çalışması'],
      ['communication_score', 'İletişim'],
      ['initiative_score', 'İnisiyatif'],
    ];
    return metrics.map(([key, label]) => {
      const point = { metric: label };
      items.forEach((row) => {
        point[`${row.year} ${row.period}`] = row[key] ?? 0;
      });
      return point;
    });
  }, [items]);

  return (
    <section className="bg-white rounded-xl border border-gray-200 shadow-sm p-6 space-y-5">
      <div>
        <h2 className="text-xl font-bold text-gray-800">Performans Raporları</h2>
        <p className="text-sm text-gray-500 mt-1">
          Dönem sonuçlarını çalışan veya departman bazında inceleyin, CSV ya da XLSX olarak indirin.
        </p>
      </div>
      {error && (
        <p role="alert" className="p-3 rounded-lg bg-red-50 text-red-700 text-sm">
          {error}
        </p>
      )}
      <div className="grid grid-cols-1 sm:grid-cols-2 lg:grid-cols-3 xl:grid-cols-6 gap-3">
        <label className="text-sm font-medium text-gray-700">
          Yıl
          <input
            type="number"
            min="2000"
            max="2100"
            value={filters.year}
            onChange={(event) => setFilters({ ...filters, year: event.target.value })}
            className="mt-1 w-full border border-gray-300 rounded-lg px-3 py-2 text-sm"
          />
        </label>
        <label className="text-sm font-medium text-gray-700">
          Dönem
          <select
            value={filters.period}
            onChange={(event) => setFilters({ ...filters, period: event.target.value })}
            className="mt-1 w-full border border-gray-300 rounded-lg px-3 py-2 bg-white text-sm"
          >
            {PERFORMANCE_PERIODS.map((period) => (
              <option key={period}>{period}</option>
            ))}
          </select>
        </label>
        <label className="text-sm font-medium text-gray-700">
          Karşılaştırma yılı
          <input
            type="number"
            min="2000"
            max="2100"
            value={filters.compare_year}
            onChange={(event) => setFilters({ ...filters, compare_year: event.target.value })}
            className="mt-1 w-full border border-gray-300 rounded-lg px-3 py-2 text-sm"
            placeholder="İsteğe bağlı"
          />
        </label>
        <label className="text-sm font-medium text-gray-700">
          Karşılaştırma dönemi
          <select
            disabled={!filters.compare_year}
            value={filters.compare_period}
            onChange={(event) => setFilters({ ...filters, compare_period: event.target.value })}
            className="mt-1 w-full border border-gray-300 rounded-lg px-3 py-2 bg-white text-sm disabled:bg-gray-100"
          >
            <option value="">Aynı dönem</option>
            {PERFORMANCE_PERIODS.map((period) => (
              <option key={period}>{period}</option>
            ))}
          </select>
        </label>
        <label className="text-sm font-medium text-gray-700">
          Çalışan
          <select
            value={filters.employee_id}
            onChange={(event) => setFilters({ ...filters, employee_id: event.target.value })}
            className="mt-1 w-full border border-gray-300 rounded-lg px-3 py-2 bg-white text-sm"
          >
            <option value="">Tüm çalışanlar</option>
            {reportEmployees.map((employee) => (
              <option key={employee.id} value={employee.id}>
                {employee.name} · {employee.employee_number}
              </option>
            ))}
          </select>
        </label>
        <label className="text-sm font-medium text-gray-700">
          Departman
          <select
            value={filters.department_id}
            onChange={(event) => setFilters({ ...filters, department_id: event.target.value })}
            className="mt-1 w-full border border-gray-300 rounded-lg px-3 py-2 bg-white text-sm"
          >
            <option value="">Tüm departmanlar</option>
            {departments.map((department) => (
              <option key={department.id} value={department.id}>
                {department.name}
              </option>
            ))}
          </select>
        </label>
      </div>
      <div className="flex flex-wrap gap-2">
        <button
          disabled={busy}
          onClick={run}
          className="px-4 py-2 rounded-lg bg-indigo-600 hover:bg-indigo-700 text-white text-sm font-medium cursor-pointer"
        >
          Raporu Göster
        </button>
        <button
          disabled={busy}
          onClick={() => exportFile('csv')}
          className="px-4 py-2 rounded-lg border border-gray-300 hover:bg-gray-50 text-sm font-medium cursor-pointer"
        >
          CSV İndir
        </button>
        <button
          disabled={busy}
          onClick={() => exportFile('xlsx')}
          className="px-4 py-2 rounded-lg border border-gray-300 hover:bg-gray-50 text-sm font-medium cursor-pointer"
        >
          XLSX İndir
        </button>
      </div>

      {items?.length > 0 && (
        <div className="space-y-5">
          {items[0].employee_name && (
            <h3 className="text-base font-bold text-gray-800">
              {items[0].employee_name} · {items[0].employee_number}
            </h3>
          )}
          <div className="grid grid-cols-1 md:grid-cols-2 gap-4">
            {items.map((row) => (
              <div
                key={`bar-${row.year}-${row.period}`}
                className="p-4 rounded-xl bg-gray-50 border border-gray-200"
              >
                <div className="flex justify-between text-sm font-bold text-gray-800 mb-2">
                  <span>
                    {row.year} · {row.period} ({row.record_count} değerlendirme)
                  </span>
                  <span className="text-indigo-700">
                    {row.overall_average != null ? `%${row.overall_average}` : 'Veri yok'}
                  </span>
                </div>
                <div className="w-full bg-gray-200 rounded-full h-3 overflow-hidden">
                  <div
                    className="bg-indigo-600 h-full rounded-full transition-all"
                    style={{ width: `${row.overall_average ?? 0}%` }}
                  />
                </div>
              </div>
            ))}
          </div>

          <div className="bg-gray-50 border border-gray-200 rounded-xl p-4">
            <h3 className="text-sm font-bold text-gray-800 mb-1">
              Yetkinlik Kriterleri Karşılaştırma Grafiği (1–5 Ölçeği)
            </h3>
            <p className="text-xs text-gray-500 mb-3">
              Seçilen dönem(ler) için 5 yetkinlik boyutunun ortalama puanları
            </p>
            <div className="h-64 w-full">
              <ResponsiveContainer width="100%" height="100%">
                <BarChart
                  data={competencyChartData}
                  margin={{ top: 8, right: 16, left: -16, bottom: 8 }}
                >
                  <CartesianGrid strokeDasharray="3 3" stroke="#E5E7EB" />
                  <XAxis dataKey="metric" tick={{ fontSize: 11 }} />
                  <YAxis domain={[0, 5]} tick={{ fontSize: 11 }} />
                  <Tooltip />
                  <Legend />
                  {items.map((row, idx) => (
                    <Bar
                      key={`${row.year}-${row.period}`}
                      dataKey={`${row.year} ${row.period}`}
                      fill={SERIES_COLORS[idx % SERIES_COLORS.length]}
                      radius={[5, 5, 0, 0]}
                    />
                  ))}
                </BarChart>
              </ResponsiveContainer>
            </div>
          </div>

          <div className="overflow-x-auto">
            <table className="w-full text-sm text-left border-collapse">
              <thead className="bg-gray-50 border-b text-xs uppercase text-gray-500">
                <tr>
                  {[
                    'Yıl',
                    'Dönem',
                    'Kayıt',
                    'Kalite',
                    'Verimlilik',
                    'Takım',
                    'İletişim',
                    'İnisiyatif',
                    'Genel (%)',
                  ].map((heading) => (
                    <th key={heading} className="px-3 py-2.5">
                      {heading}
                    </th>
                  ))}
                </tr>
              </thead>
              <tbody className="divide-y">
                {items.map((row) => (
                  <tr key={`${row.year}-${row.period}`}>
                    <td className="px-3 py-2.5 font-medium">{row.year}</td>
                    <td className="px-3 py-2.5">{row.period}</td>
                    <td className="px-3 py-2.5">{row.record_count}</td>
                    <td className="px-3 py-2.5">{row.quality_score ?? '—'}</td>
                    <td className="px-3 py-2.5">{row.productivity_score ?? '—'}</td>
                    <td className="px-3 py-2.5">{row.teamwork_score ?? '—'}</td>
                    <td className="px-3 py-2.5">{row.communication_score ?? '—'}</td>
                    <td className="px-3 py-2.5">{row.initiative_score ?? '—'}</td>
                    <td className="px-3 py-2.5 font-semibold text-indigo-700">
                      {row.overall_average != null ? `%${row.overall_average}` : '—'}
                    </td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        </div>
      )}
      {!items?.length && (
        <p className="text-sm text-gray-500">Henüz rapor yüklenmedi veya seçilen filtrelerde kayıt yok.</p>
      )}
    </section>
  );
}
