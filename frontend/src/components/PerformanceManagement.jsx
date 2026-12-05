import { useCallback, useEffect, useMemo, useState } from 'react';
import {
  PolarAngleAxis,
  PolarGrid,
  PolarRadiusAxis,
  Radar,
  RadarChart,
  ResponsiveContainer,
  Tooltip,
} from 'recharts';
import { get, patch, post } from '../api';

const periods = ['Q1', 'Q2', 'Q3', 'Q4', 'ANNUAL'];
const scoreFields = [
  ['quality_score', 'İş kalitesi'],
  ['productivity_score', 'Verimlilik'],
  ['teamwork_score', 'Takım çalışması'],
  ['communication_score', 'İletişim'],
  ['initiative_score', 'İnisiyatif'],
];

function recordPercent(record) {
  const sum =
    record.quality_score +
    record.productivity_score +
    record.teamwork_score +
    record.communication_score +
    record.initiative_score;
  return Math.round(sum * 4);
}

export default function PerformanceManagement({
  employees,
  currentUser,
  onPublish,
  onCloseCycle,
  onExtendCycle,
  onNotify,
  loading,
}) {
  const roles = currentUser.roles?.map((role) => role.name) || [];
  const isAdmin = roles.includes('SYSTEM_ADMIN');
  const isHR = roles.includes('HR');
  const isDeptManagerOnly = roles.includes('DEPARTMENT_MANAGER') && !isHR && !isAdmin;
  const canReview = isHR || isAdmin || isDeptManagerOnly;
  const canManageCycles = isHR || isAdmin;

  const visibleEmployees = useMemo(
    () =>
      employees.filter((emp) => {
        if (isDeptManagerOnly) {
          const empRoles = (emp.roles || []).map((r) => r.name);
          if (empRoles.includes('HR')) return false;
        }
        return true;
      }),
    [employees, isDeptManagerOnly],
  );

  const [cycles, setCycles] = useState([]);
  const [deadlineEdit, setDeadlineEdit] = useState(null);
  const [searchTerm, setSearchTerm] = useState('');
  const [selectedEmployeeId, setSelectedEmployeeId] = useState('');
  const defaultReviewee = canReview
    ? visibleEmployees.find((item) => item.id !== currentUser.id && !item.roles?.some((role) => role.name === 'SYSTEM_ADMIN'))
    : null;
  const employeeId = selectedEmployeeId || String(defaultReviewee?.id || currentUser.id);
  const [records, setRecords] = useState([]);
  const [error, setError] = useState('');
  const [editingRecord, setEditingRecord] = useState(null);
  const [cycleForm, setCycleForm] = useState({
    period_year: new Date().getFullYear(),
    period_type: 'Q1',
    due_date: '',
  });
  const [reviewForm, setReviewForm] = useState({
    period_year: '',
    period_type: '',
    quality_score: 3,
    productivity_score: 3,
    teamwork_score: 3,
    communication_score: 3,
    initiative_score: 3,
    comments: '',
    goals: '',
  });

  const filteredEmployees = useMemo(() => {
    if (!canReview || !searchTerm.trim()) return visibleEmployees;
    const term = searchTerm.toLowerCase();
    return visibleEmployees.filter(
      (item) =>
        item.full_name.toLowerCase().includes(term) ||
        (item.department || '').toLowerCase().includes(term),
    );
  }, [visibleEmployees, searchTerm, canReview]);

  const employee = useMemo(
    () => visibleEmployees.find((item) => String(item.id) === employeeId),
    [visibleEmployees, employeeId],
  );

  const radarData = useMemo(() => {
    if (!records || records.length === 0) return [];
    const latest = records[0];
    return scoreFields.map(([key, label]) => ({
      subject: label,
      Puan: latest[key],
      fullMark: 5,
    }));
  }, [records]);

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
      await post('/performance/cycles', {
        ...cycleForm,
        period_year: Number(cycleForm.period_year),
      });
      if (onNotify) onNotify('Yeni performans değerlendirme dönemi açıldı.');
      await load();
    } catch (requestError) {
      setError(requestError.message);
    }
  };

  const saveDeadline = async (event) => {
    event.preventDefault();
    const updated = await onExtendCycle(deadlineEdit.id, deadlineEdit.date, load);
    if (updated) setDeadlineEdit(null);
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
      setReviewForm({
        ...reviewForm,
        comments: '',
        goals: '',
      });
      if (onNotify) onNotify('Taslak performans değerlendirmesi kaydedildi.');
      await load();
    } catch (requestError) {
      setError(requestError.message);
    }
  };

  const saveEdit = async (event) => {
    event.preventDefault();
    if (!editingRecord) return;
    setError('');
    try {
      await patch(`/performance/records/${editingRecord.id}`, {
        expected_version: editingRecord.version,
        ...Object.fromEntries(scoreFields.map(([key]) => [key, Number(editingRecord[key])])),
        comments: editingRecord.comments || null,
        goals: editingRecord.goals || '',
      });
      setEditingRecord(null);
      if (onNotify) onNotify('Taslak değerlendirme güncellendi.');
      await load();
    } catch (requestError) {
      setError(requestError.message);
    }
  };

  const chooseCycle = (cycle) =>
    setReviewForm({
      ...reviewForm,
      period_year: String(cycle.period_year),
      period_type: cycle.period_type,
    });

  const isSelf = Number(employeeId) === currentUser.id;
  const isAdminSubject = employee?.roles?.some((role) => role.name === 'SYSTEM_ADMIN') || (isSelf && isAdmin);

  return (
    <div className="space-y-6">
      {error && (
        <p role="alert" className="p-3 rounded-lg bg-red-50 border border-red-200 text-red-700 text-sm">
          {error}
        </p>
      )}

      {isAdminSubject && <p className="p-3 bg-indigo-50 rounded-lg text-sm">Admin performans değerlendirmesi kapsamı dışındadır. Varsa eski kayıtlar yalnızca görüntülenebilir.</p>}
      {canManageCycles && (
        <section className="bg-white rounded-xl border border-gray-200 shadow-sm p-6 space-y-4">
          <h2 className="text-lg font-bold text-gray-800">Değerlendirme Dönemleri</h2>
          <form onSubmit={createCycle} className="grid grid-cols-1 md:grid-cols-4 gap-3 items-end">
            <label className="text-sm font-medium text-gray-700">
              Yıl
              <input
                required
                type="number"
                min="2000"
                max="2100"
                value={cycleForm.period_year}
                onChange={(event) => setCycleForm({ ...cycleForm, period_year: event.target.value })}
                className="mt-1 w-full border border-gray-300 rounded-lg px-3 py-2 text-sm"
              />
            </label>
            <label className="text-sm font-medium text-gray-700">
              Dönem
              <select
                value={cycleForm.period_type}
                onChange={(event) => setCycleForm({ ...cycleForm, period_type: event.target.value })}
                className="mt-1 w-full border border-gray-300 rounded-lg px-3 py-2 bg-white text-sm"
              >
                {periods.map((period) => (
                  <option key={period}>{period}</option>
                ))}
              </select>
            </label>
            <label className="text-sm font-medium text-gray-700">
              Son tarih
              <input
                required
                type="date"
                value={cycleForm.due_date}
                onChange={(event) => setCycleForm({ ...cycleForm, due_date: event.target.value })}
                className="mt-1 w-full border border-gray-300 rounded-lg px-3 py-2 text-sm"
              />
            </label>
            <button
              disabled={loading}
              className="px-4 py-2 rounded-lg bg-indigo-600 hover:bg-indigo-700 text-white text-sm font-medium cursor-pointer"
            >
              Dönemi Aç
            </button>
          </form>

          {cycles.length > 0 && (
            <div className="flex flex-wrap gap-2 pt-2 border-t border-gray-100">
              {cycles.map((cycle) => (
                <div
                  key={cycle.id}
                  className="flex flex-wrap items-center gap-2 text-xs px-3 py-1.5 rounded-lg border bg-gray-50"
                >
                  <span className="font-semibold text-gray-800">
                    {cycle.period_year} · {cycle.period_type}
                  </span>
                  <span className="text-gray-400">({cycle.due_date})</span>
                  <span
                    className={`px-2 py-0.5 rounded-full font-semibold ${
                      cycle.status === 'OPEN'
                        ? 'bg-green-100 text-green-700'
                        : 'bg-gray-200 text-gray-600'
                    }`}
                  >
                    {cycle.status === 'OPEN' ? 'Açık' : 'Kapalı'}
                  </span>
                  {cycle.status === 'OPEN' && onExtendCycle && (
                    deadlineEdit?.id === cycle.id ? (
                      <form onSubmit={saveDeadline} className="flex flex-wrap items-center gap-2">
                        <input
                          type="date"
                          aria-label="Yeni son tarih"
                          required
                          min={cycle.due_date}
                          disabled={loading}
                          value={deadlineEdit.date}
                          onChange={(event) => setDeadlineEdit({ ...deadlineEdit, date: event.target.value })}
                          className="border border-gray-300 rounded px-2 py-1 bg-white"
                        />
                        <button disabled={loading} className="text-indigo-700 hover:underline font-medium">
                          Uzat
                        </button>
                        <button
                          type="button"
                          disabled={loading}
                          onClick={() => setDeadlineEdit(null)}
                          className="text-gray-600 hover:underline"
                        >
                          Vazgeç
                        </button>
                      </form>
                    ) : (
                      <button
                        type="button"
                        disabled={loading}
                        onClick={() => setDeadlineEdit({ id: cycle.id, date: '' })}
                        className="text-indigo-700 hover:underline font-medium cursor-pointer"
                      >
                        Son Tarihi Uzat
                      </button>
                    )
                  )}
                  {cycle.status === 'OPEN' && onCloseCycle && (
                    <button
                      type="button"
                      disabled={loading}
                      onClick={() => onCloseCycle(cycle.id, load)}
                      className="text-red-600 hover:underline font-medium cursor-pointer ml-1"
                    >
                      Kapat
                    </button>
                  )}
                </div>
              ))}
            </div>
          )}
        </section>
      )}

      <section className="bg-white rounded-xl border border-gray-200 shadow-sm p-6">
        <div className="flex flex-col md:flex-row md:items-center justify-between gap-3 mb-4">
          <div>
            <h2 className="text-lg font-bold text-gray-800">Personel Performans Yönetimi</h2>
            <p className="text-sm text-gray-500">
              Yalnızca yayımlanan kayıtlar çalışanın kendi geçmişinde görünür.
            </p>
          </div>
          {canReview && visibleEmployees.length > 1 && (
            <div className="flex flex-wrap items-center gap-2">
              <input
                type="text"
                value={searchTerm}
                onChange={(e) => setSearchTerm(e.target.value)}
                placeholder="İsim veya departman ara..."
                className="px-3 py-2 border border-gray-300 rounded-lg text-sm outline-none w-48"
              />
              <select
                aria-label="Çalışan seç"
                value={employeeId}
                onChange={(event) => {
                  setSelectedEmployeeId(event.target.value);
                  setEditingRecord(null);
                }}
                className="border border-gray-300 rounded-lg px-3 py-2 bg-white text-sm"
              >
                {filteredEmployees.map((item) => (
                  <option key={item.id} value={item.id}>
                    {item.full_name} {item.id === currentUser.id ? '(Siz)' : ''}
                  </option>
                ))}
              </select>
            </div>
          )}
        </div>

        {canReview && isSelf && (
          <div className="mb-5 px-4 py-3 rounded-lg bg-gray-50 border border-gray-200 text-sm text-gray-600 flex items-center justify-between">
            <span>Kendi performansınızı düzenleyemez veya puanlayamazsınız.</span>
            <span className="px-3 py-1 bg-gray-200 text-gray-700 rounded-full text-xs font-semibold">
              Kendi Puanınız 🔒
            </span>
          </div>
        )}

        {radarData.length > 0 && (
          <div className="mb-6 bg-gray-50 border border-gray-200 rounded-xl p-4">
            <h3 className="text-sm font-bold text-gray-800 mb-1">
              Yetkinlik Profili Grafiği ({records[0].period_year} · {records[0].period_type})
            </h3>
            <p className="text-xs text-gray-500 mb-2">5 temel yetkinlik ölçütü üzerinden 1–5 puan dağılımı</p>
            <div className="h-60 w-full">
              <ResponsiveContainer width="100%" height="100%">
                <RadarChart cx="50%" cy="50%" outerRadius="72%" data={radarData}>
                  <PolarGrid />
                  <PolarAngleAxis dataKey="subject" tick={{ fontSize: 11 }} />
                  <PolarRadiusAxis angle={90} domain={[0, 5]} tick={{ fontSize: 10 }} />
                  <Radar
                    name={records[0].employee_name}
                    dataKey="Puan"
                    stroke="#4F46E5"
                    fill="#4F46E5"
                    fillOpacity={0.35}
                  />
                  <Tooltip />
                </RadarChart>
              </ResponsiveContainer>
            </div>
          </div>
        )}

        {canReview && employee && !isSelf && !isAdminSubject && (
          <div className="mb-6 rounded-xl bg-gray-50 border border-gray-200 p-4">
            <h3 className="font-semibold text-gray-800 mb-3">
              Taslak Değerlendirme Oluştur · {employee.full_name}
            </h3>
            {cycles.filter((cycle) => cycle.status === 'OPEN').length === 0 ? (
              <p className="text-sm text-gray-500">Açık değerlendirme dönemi bulunmuyor.</p>
            ) : (
              <>
                <div className="flex flex-wrap gap-2 mb-3">
                  {cycles
                    .filter((cycle) => cycle.status === 'OPEN')
                    .map((cycle) => (
                      <button
                        type="button"
                        key={cycle.id}
                        onClick={() => chooseCycle(cycle)}
                        className={`text-xs px-3 py-1.5 rounded-full border font-medium cursor-pointer ${
                          reviewForm.period_year == cycle.period_year &&
                          reviewForm.period_type === cycle.period_type
                            ? 'bg-indigo-600 text-white border-indigo-600'
                            : 'bg-white text-gray-700 border-gray-300'
                        }`}
                      >
                        {cycle.period_year} · {cycle.period_type}
                      </button>
                    ))}
                </div>
                <form onSubmit={createReview} className="space-y-3">
                  <div className="grid grid-cols-2 md:grid-cols-5 gap-3">
                    {scoreFields.map(([key, label]) => (
                      <label key={key} className="text-xs font-medium text-gray-700">
                        {label} (1-5)
                        <select
                          required
                          value={reviewForm[key]}
                          onChange={(event) =>
                            setReviewForm({ ...reviewForm, [key]: event.target.value })
                          }
                          className="mt-1 w-full border border-gray-300 rounded-lg px-2 py-2 bg-white text-sm"
                        >
                          {[1, 2, 3, 4, 5].map((score) => (
                            <option key={score} value={score}>
                              {score}
                            </option>
                          ))}
                        </select>
                      </label>
                    ))}
                  </div>
                  <label className="block text-sm font-medium text-gray-700">
                    Hedefler
                    <input
                      value={reviewForm.goals}
                      maxLength={2000}
                      placeholder="Sonraki dönem hedefleri..."
                      onChange={(event) =>
                        setReviewForm({ ...reviewForm, goals: event.target.value })
                      }
                      className="mt-1 w-full border border-gray-300 rounded-lg px-3 py-2 text-sm bg-white"
                    />
                  </label>
                  <label className="block text-sm font-medium text-gray-700">
                    Yorum
                    <textarea
                      value={reviewForm.comments}
                      maxLength={2000}
                      rows="2"
                      placeholder="Değerlendirme notları..."
                      onChange={(event) =>
                        setReviewForm({ ...reviewForm, comments: event.target.value })
                      }
                      className="mt-1 w-full border border-gray-300 rounded-lg px-3 py-2 text-sm bg-white"
                    />
                  </label>
                  <button
                    disabled={loading || !reviewForm.period_year}
                    className="px-5 py-2 rounded-lg bg-indigo-600 hover:bg-indigo-700 text-white text-sm font-medium disabled:opacity-50 cursor-pointer"
                  >
                    Taslak Oluştur
                  </button>
                </form>
              </>
            )}
          </div>
        )}

        <div className="space-y-3">
          {records.map((record) => {
            const pct = recordPercent(record);
            const isEditing = editingRecord?.id === record.id;

            return (
              <article key={record.id} className="border border-gray-200 rounded-xl p-4 space-y-3">
                <div className="flex flex-col md:flex-row md:items-center justify-between gap-3">
                  <div className="space-y-1 flex-1">
                    <div className="flex items-center flex-wrap gap-2">
                      <span className="font-bold text-gray-900">
                        {record.period_year} · {record.period_type}
                      </span>
                      <span
                        className={`text-xs rounded-full px-2.5 py-0.5 font-semibold ${
                          record.review_status === 'PUBLISHED'
                            ? 'bg-green-100 text-green-700'
                            : 'bg-yellow-100 text-yellow-800'
                        }`}
                      >
                        {record.review_status === 'PUBLISHED' ? 'Yayımlandı' : 'Taslak'}
                      </span>
                    </div>

                    <div className="flex items-center gap-3 max-w-xs pt-1">
                      <div className="flex-1 bg-gray-200 rounded-full h-2.5 overflow-hidden">
                        <div
                          className={`h-full rounded-full ${
                            pct >= 80
                              ? 'bg-green-500'
                              : pct >= 50
                                ? 'bg-indigo-600'
                                : 'bg-orange-500'
                          }`}
                          style={{ width: `${pct}%` }}
                        />
                      </div>
                      <span className="text-xs font-bold text-gray-800">%{pct}</span>
                    </div>

                    <div className="text-xs text-gray-600 pt-1">
                      {scoreFields.map(([key, label]) => `${label}: ${record[key]}/5`).join(' · ')}
                    </div>
                    {record.goals && (
                      <p className="text-xs text-indigo-700">
                        <span className="font-semibold">Hedefler:</span> {record.goals}
                      </p>
                    )}
                    {record.comments && <p className="text-sm text-gray-700">{record.comments}</p>}
                  </div>

                  {canReview && !isAdminSubject && record.review_status === 'DRAFT' && !isEditing && (
                    <div className="flex items-center gap-2">
                      <button
                        type="button"
                        disabled={loading}
                        onClick={() => setEditingRecord({ ...record })}
                        className="px-3 py-2 rounded-lg border border-gray-300 text-gray-700 hover:bg-gray-50 text-xs font-semibold cursor-pointer"
                      >
                        Düzenle
                      </button>
                      <button
                        type="button"
                        disabled={loading}
                        onClick={() => onPublish(record.id, load)}
                        className="px-4 py-2 rounded-lg bg-green-600 hover:bg-green-700 text-white text-xs font-semibold cursor-pointer"
                      >
                        Yayımla
                      </button>
                    </div>
                  )}
                </div>

                {isEditing && (
                  <form onSubmit={saveEdit} className="border-t pt-3 space-y-3 bg-indigo-50/40 p-3 rounded-lg">
                    <div className="grid grid-cols-2 md:grid-cols-5 gap-2">
                      {scoreFields.map(([key, label]) => (
                        <label key={key} className="text-xs font-medium text-gray-700">
                          {label}
                          <select
                            value={editingRecord[key]}
                            onChange={(e) =>
                              setEditingRecord({ ...editingRecord, [key]: Number(e.target.value) })
                            }
                            className="mt-1 w-full border rounded px-2 py-1.5 bg-white text-xs"
                          >
                            {[1, 2, 3, 4, 5].map((s) => (
                              <option key={s} value={s}>
                                {s}
                              </option>
                            ))}
                          </select>
                        </label>
                      ))}
                    </div>
                    <input
                      value={editingRecord.goals || ''}
                      placeholder="Hedefler"
                      onChange={(e) => setEditingRecord({ ...editingRecord, goals: e.target.value })}
                      className="w-full border rounded-lg px-3 py-1.5 text-sm bg-white"
                    />
                    <textarea
                      rows="2"
                      value={editingRecord.comments || ''}
                      placeholder="Yorum"
                      onChange={(e) =>
                        setEditingRecord({ ...editingRecord, comments: e.target.value })
                      }
                      className="w-full border rounded-lg px-3 py-1.5 text-sm bg-white"
                    />
                    <div className="flex justify-end gap-2">
                      <button
                        type="button"
                        onClick={() => setEditingRecord(null)}
                        className="px-3 py-1.5 text-xs bg-gray-200 rounded-lg cursor-pointer"
                      >
                        Vazgeç
                      </button>
                      <button
                        type="submit"
                        disabled={loading}
                        className="px-4 py-1.5 text-xs bg-indigo-600 text-white font-semibold rounded-lg cursor-pointer"
                      >
                        Taslağı Güncelle
                      </button>
                    </div>
                  </form>
                )}
              </article>
            );
          })}
          {records.length === 0 && (
            <p className="py-8 text-center text-sm text-gray-500">
              Bu çalışan için değerlendirme kaydı bulunmuyor.
            </p>
          )}
        </div>
      </section>
    </div>
  );
}
