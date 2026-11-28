import { useCallback, useEffect, useMemo, useState } from 'react';
import { get, post } from '../api';

const periods = ['Q1', 'Q2', 'Q3', 'Q4', 'ANNUAL'];
const scoreFields = [
  ['quality_score', 'İş kalitesi'], ['productivity_score', 'Verimlilik'],
  ['teamwork_score', 'Takım çalışması'], ['communication_score', 'İletişim'], ['initiative_score', 'İnisiyatif'],
];

export default function PerformanceManagement({ employees, currentUser, onPublish, loading }) {
  const roles = currentUser.roles?.map((role) => role.name) || [];
  const canReview = roles.some((role) => ['HR', 'SYSTEM_ADMIN', 'DEPARTMENT_MANAGER'].includes(role));
  const canManageCycles = roles.some((role) => ['HR', 'SYSTEM_ADMIN'].includes(role));
  const [cycles, setCycles] = useState([]);
  const [selectedEmployeeId, setSelectedEmployeeId] = useState('');
  const defaultReviewee = canReview ? employees.find((item) => item.id !== currentUser.id) : null;
  const employeeId = selectedEmployeeId || String(defaultReviewee?.id || currentUser.id);
  const [records, setRecords] = useState([]);
  const [error, setError] = useState('');
  const [cycleForm, setCycleForm] = useState({ period_year: new Date().getFullYear(), period_type: 'Q1', due_date: '' });
  const [reviewForm, setReviewForm] = useState({ period_year: '', period_type: '', quality_score: 3, productivity_score: 3, teamwork_score: 3, communication_score: 3, initiative_score: 3, comments: '', goals: '' });
  const employee = useMemo(() => employees.find((item) => String(item.id) === employeeId), [employees, employeeId]);

  const load = useCallback(async () => {
    setError('');
    try {
      const [cycleRows, recordRows] = await Promise.all([
        get('/performance/cycles'),
        get(`/performance/employees/${employeeId}`),
      ]);
      setCycles(cycleRows);
      setRecords(recordRows);
    } catch (requestError) {
      setError(requestError.message);
    }
  }, [employeeId]);
  useEffect(() => {
    const timer = window.setTimeout(load, 0);
    return () => window.clearTimeout(timer);
  }, [load]);

  const createCycle = async (event) => {
    event.preventDefault();
    setError('');
    try {
      await post('/performance/cycles', { ...cycleForm, period_year: Number(cycleForm.period_year) });
      await load();
    } catch (requestError) { setError(requestError.message); }
  };

  const createReview = async (event) => {
    event.preventDefault();
    setError('');
    try {
      await post('/performance', {
        employee_id: Number(employeeId),
        period_year: Number(reviewForm.period_year),
        period_type: reviewForm.period_type,
        ...Object.fromEntries(scoreFields.map(([key]) => [key, Number(reviewForm[key])])),
        comments: reviewForm.comments || null,
        goals: reviewForm.goals,
      });
      await load();
    } catch (requestError) { setError(requestError.message); }
  };

  const chooseCycle = (cycle) => setReviewForm({ ...reviewForm, period_year: String(cycle.period_year), period_type: cycle.period_type });

  return <div className="space-y-6">
    {error && <p role="alert" className="p-3 rounded-lg bg-red-50 text-red-700">{error}</p>}
    {canManageCycles && <section className="bg-white rounded-xl border p-6">
      <h2 className="text-lg font-bold mb-4">Değerlendirme dönemi aç</h2>
      <form onSubmit={createCycle} className="grid grid-cols-1 md:grid-cols-4 gap-3 items-end">
        <label className="text-sm">Yıl<input required type="number" min="2000" max="2100" value={cycleForm.period_year} onChange={(event) => setCycleForm({ ...cycleForm, period_year: event.target.value })} className="mt-1 w-full border rounded-lg px-3 py-2" /></label>
        <label className="text-sm">Dönem<select value={cycleForm.period_type} onChange={(event) => setCycleForm({ ...cycleForm, period_type: event.target.value })} className="mt-1 w-full border rounded-lg px-3 py-2 bg-white">{periods.map((period) => <option key={period}>{period}</option>)}</select></label>
        <label className="text-sm">Son tarih<input required type="date" value={cycleForm.due_date} onChange={(event) => setCycleForm({ ...cycleForm, due_date: event.target.value })} className="mt-1 w-full border rounded-lg px-3 py-2" /></label>
        <button disabled={loading} className="px-4 py-2 rounded-lg bg-indigo-600 text-white">Dönemi aç</button>
      </form>
    </section>}

    <section className="bg-white rounded-xl border p-6">
      <div className="flex flex-col md:flex-row md:items-center justify-between gap-3 mb-4">
        <div><h2 className="text-lg font-bold">Performans değerlendirmeleri</h2><p className="text-sm text-gray-500">Yalnızca yayımlanan kayıtlar çalışanın kendi geçmişinde görünür.</p></div>
        {employees.length > 1 && <label className="text-sm">Çalışan<select value={employeeId} onChange={(event) => setSelectedEmployeeId(event.target.value)} className="ml-2 border rounded-lg px-3 py-2 bg-white">{employees.map((item) => <option key={item.id} value={item.id}>{item.full_name}</option>)}</select></label>}
      </div>

      {canReview && employee && employee.id !== currentUser.id && <div className="mb-6 rounded-lg bg-gray-50 p-4">
        <h3 className="font-semibold mb-3">Taslak değerlendirme oluştur · {employee.full_name}</h3>
        {cycles.filter((cycle) => cycle.status === 'OPEN').length === 0 ? <p className="text-sm text-gray-500">Açık değerlendirme dönemi bulunmuyor.</p> : <>
          <div className="flex flex-wrap gap-2 mb-3">{cycles.filter((cycle) => cycle.status === 'OPEN').map((cycle) => <button type="button" key={cycle.id} onClick={() => chooseCycle(cycle)} className={`text-xs px-3 py-1 rounded-full border ${reviewForm.period_year == cycle.period_year && reviewForm.period_type === cycle.period_type ? 'bg-indigo-600 text-white' : 'bg-white'}`}>{cycle.period_year} · {cycle.period_type}</button>)}</div>
          <form onSubmit={createReview} className="space-y-3">
            <div className="grid grid-cols-2 md:grid-cols-5 gap-3">{scoreFields.map(([key, label]) => <label key={key} className="text-xs">{label}<select required value={reviewForm[key]} onChange={(event) => setReviewForm({ ...reviewForm, [key]: event.target.value })} className="mt-1 w-full border rounded px-2 py-2 bg-white">{[1, 2, 3, 4, 5].map((score) => <option key={score} value={score}>{score}</option>)}</select></label>)}</div>
            <label className="block text-sm">Hedefler<input value={reviewForm.goals} maxLength={2000} onChange={(event) => setReviewForm({ ...reviewForm, goals: event.target.value })} className="mt-1 w-full border rounded px-3 py-2" /></label>
            <label className="block text-sm">Yorum<textarea value={reviewForm.comments} maxLength={2000} onChange={(event) => setReviewForm({ ...reviewForm, comments: event.target.value })} className="mt-1 w-full border rounded px-3 py-2" /></label>
            <button disabled={loading || !reviewForm.period_year} className="px-4 py-2 rounded-lg bg-indigo-600 text-white disabled:opacity-50">Taslak oluştur</button>
          </form>
        </>}
      </div>}

      <div className="space-y-3">
        {records.map((record) => <article key={record.id} className="border rounded-lg p-4 flex flex-col md:flex-row md:items-center justify-between gap-3">
          <div><div className="font-semibold">{record.period_year} · {record.period_type} <span className="ml-2 text-xs rounded-full bg-gray-100 px-2 py-1">{record.review_status === 'PUBLISHED' ? 'Yayımlandı' : 'Taslak'}</span></div>
            <div className="mt-2 text-sm text-gray-600">{scoreFields.map(([key, label]) => `${label}: ${record[key]}/5`).join(' · ')}</div>
            {record.comments && <p className="mt-2 text-sm">{record.comments}</p>}
          </div>
          {canReview && record.review_status === 'DRAFT' && <button disabled={loading} onClick={() => onPublish(record.id, load)} className="px-4 py-2 rounded-lg bg-green-600 text-white">Yayımla</button>}
        </article>)}
        {records.length === 0 && <p className="py-8 text-center text-sm text-gray-500">Bu çalışan için değerlendirme kaydı bulunmuyor.</p>}
      </div>
    </section>
  </div>;
}
