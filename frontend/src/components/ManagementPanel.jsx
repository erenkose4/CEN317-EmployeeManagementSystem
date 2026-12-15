import { useCallback, useEffect, useRef, useState } from 'react';
import { managerCandidates } from '../permissions';
import { get, patch, post } from '../api';

export default function ManagementPanel({ departments = [], employees = [], roles = [], onRefresh }) {
  const isHR = roles.includes('HR') || roles.includes('SYSTEM_ADMIN');
  const [error, setError] = useState('');
  const [notice, setNotice] = useState('');
  const [busy, setBusy] = useState(false);

  const [deptForm, setDeptForm] = useState({ code: '', name: '', description: '' });
  const [editDeptId, setEditDeptId] = useState('');
  const [editDeptDetail, setEditDeptDetail] = useState(null);
  const departmentRequest = useRef(0);
  const [holidays, setHolidays] = useState([]);
  const [holidayForm, setHolidayForm] = useState({ holiday_date: '', name: '' });
  const [grantForm, setGrantForm] = useState({
    employee_id: '',
    grant_year: new Date().getFullYear(),
    days: 14,
    reason: 'Yıllık izin hak edişi',
  });

  const loadHolidays = useCallback(() => {
    const year = new Date().getFullYear();
    get(`/holidays/me?start_date=${year}-01-01&end_date=${year}-12-31`)
      .then(setHolidays)
      .catch(() => setHolidays([]));
  }, []);

  useEffect(() => {
    loadHolidays();
  }, [loadHolidays]);

  const loadDepartmentDetail = async (deptId) => {
    const request = ++departmentRequest.current;
    setEditDeptId(deptId);
    setEditDeptDetail(null);
    setError('');
    setNotice('');
    if (!deptId) return;
    try {
      const detail = await get(`/departments/${deptId}`);
      if (request === departmentRequest.current) setEditDeptDetail(detail);
    } catch (err) {
      if (request === departmentRequest.current) setError(err.message);
    }
  };

  const runAction = async (fn, successMsg) => {
    setBusy(true);
    setError('');
    setNotice('');
    try {
      await fn();
      setNotice(successMsg);
      if (onRefresh) await onRefresh();
    } catch (err) {
      setError(err.message);
    } finally {
      setBusy(false);
    }
  };

  const createDepartment = (e) => {
    e.preventDefault();
    runAction(async () => {
      await post('/departments/', {
        code: deptForm.code.trim().toUpperCase(),
        name: deptForm.name.trim(),
        description: deptForm.description.trim() || null,
      });
      setDeptForm({ code: '', name: '', description: '' });
    }, 'Yeni departman oluşturuldu.');
  };

  const updateDepartment = (e) => {
    e.preventDefault();
    if (!editDeptDetail) return;
    runAction(async () => {
      const updated = await patch(`/departments/${editDeptDetail.id}`, {
        expected_version: editDeptDetail.version,
        name: editDeptDetail.name.trim(),
        description: editDeptDetail.description?.trim() || null,
        manager_id: editDeptDetail.manager_id ? Number(editDeptDetail.manager_id) : null,
      });
      setEditDeptDetail(updated);
    }, 'Departman bilgileri güncellendi.');
  };

  const addHoliday = (e) => {
    e.preventDefault();
    runAction(async () => {
      await post('/holidays/', {
        holiday_date: holidayForm.holiday_date,
        name: holidayForm.name.trim(),
      });
      setHolidayForm({ holiday_date: '', name: '' });
      loadHolidays();
    }, 'Şirket tatili eklendi.');
  };

  const addGrant = (e) => {
    e.preventDefault();
    runAction(async () => {
      await post('/leave-grants/', {
        employee_id: Number(grantForm.employee_id),
        grant_year: Number(grantForm.grant_year),
        days: Number(grantForm.days),
        reason: grantForm.reason.trim(),
      });
      setGrantForm({ ...grantForm, employee_id: '' });
    }, 'Çalışana yıllık izin hakkı tanımlandı.');
  };

  const deptManagers = managerCandidates(employees, editDeptDetail?.id);

  return (
    <div className="space-y-6">
      {error && (
        <p role="alert" className="p-3 rounded-lg bg-red-50 border border-red-200 text-red-700 text-sm">
          {error}
        </p>
      )}
      {notice && (
        <p className="p-3 rounded-lg bg-green-50 border border-green-200 text-green-700 text-sm">
          {notice}
        </p>
      )}

      {isHR && (
        <section className="bg-white rounded-xl border border-gray-200 shadow-sm p-6 space-y-5">
          <div>
            <h2 className="text-lg font-bold text-gray-800">Departman Yönetimi</h2>
            <p className="text-xs text-gray-500 mt-1">
              Yeni departman ekleyin veya mevcut departmanlara yönetici atayın (İK veya sistem admini).
            </p>
          </div>

          <form onSubmit={createDepartment} className="grid grid-cols-1 md:grid-cols-4 gap-3 items-end">
            <label className="text-xs font-medium text-gray-700">
              Departman Kodu (A-Z, 0-9, _)
              <input
                required
                pattern="[A-Za-z0-9_]+"
                placeholder="Örn: SALES_TR"
                value={deptForm.code}
                onChange={(e) => setDeptForm({ ...deptForm, code: e.target.value })}
                className="mt-1 w-full border border-gray-300 rounded-lg px-3 py-2 text-sm"
              />
            </label>
            <label className="text-xs font-medium text-gray-700">
              Departman Adı
              <input
                required
                placeholder="Örn: Satış"
                value={deptForm.name}
                onChange={(e) => setDeptForm({ ...deptForm, name: e.target.value })}
                className="mt-1 w-full border border-gray-300 rounded-lg px-3 py-2 text-sm"
              />
            </label>
            <label className="text-xs font-medium text-gray-700">
              Açıklama
              <input
                placeholder="İsteğe bağlı"
                value={deptForm.description}
                onChange={(e) => setDeptForm({ ...deptForm, description: e.target.value })}
                className="mt-1 w-full border border-gray-300 rounded-lg px-3 py-2 text-sm"
              />
            </label>
            <button
              disabled={busy}
              className="px-4 py-2 rounded-lg bg-indigo-600 hover:bg-indigo-700 text-white text-sm font-medium cursor-pointer"
            >
              Departman Ekle
            </button>
          </form>

          <div className="border-t pt-4 space-y-3">
            <label className="block text-xs font-medium text-gray-700 max-w-xs">
              Güncellenecek Departmanı Seçin
              <select
                disabled={busy}
                value={editDeptId}
                onChange={(e) => loadDepartmentDetail(e.target.value)}
                className="mt-1 w-full border border-gray-300 rounded-lg px-3 py-2 bg-white text-sm"
              >
                <option value="">Seçiniz...</option>
                {departments.map((d) => (
                  <option key={d.id} value={d.id}>
                    {d.name} ({d.code})
                  </option>
                ))}
              </select>
            </label>

            {editDeptDetail && (
              <form onSubmit={updateDepartment} className="grid grid-cols-1 md:grid-cols-4 gap-3 items-end bg-gray-50 p-4 rounded-xl border">
                <label className="text-xs font-medium text-gray-700">
                  Departman Adı
                  <input
                    required
                    value={editDeptDetail.name}
                    onChange={(e) => setEditDeptDetail({ ...editDeptDetail, name: e.target.value })}
                    className="mt-1 w-full border rounded-lg px-3 py-2 text-sm bg-white"
                  />
                </label>
                <label className="text-xs font-medium text-gray-700">
                  Açıklama
                  <input
                    value={editDeptDetail.description || ''}
                    onChange={(e) =>
                      setEditDeptDetail({ ...editDeptDetail, description: e.target.value })
                    }
                    className="mt-1 w-full border rounded-lg px-3 py-2 text-sm bg-white"
                  />
                </label>
                <label className="text-xs font-medium text-gray-700">
                  Departman Yöneticisi
                  <select
                    value={editDeptDetail.manager_id || ''}
                    onChange={(e) =>
                      setEditDeptDetail({
                        ...editDeptDetail,
                        manager_id: e.target.value ? Number(e.target.value) : null,
                      })
                    }
                    className="mt-1 w-full border rounded-lg px-3 py-2 text-sm bg-white"
                  >
                    <option value="">Atanmamış</option>
                    {editDeptDetail.manager_id != null &&
                      !deptManagers.some((manager) => manager.id === editDeptDetail.manager_id) && (
                        <option disabled value={editDeptDetail.manager_id}>Mevcut yönetici</option>
                      )}
                    {deptManagers.map((m) => (
                      <option key={m.id} value={m.id}>
                        {m.name}
                      </option>
                    ))}
                  </select>
                  {deptManagers.length === 0 && editDeptDetail.manager_id == null && (
                    <span className="block mt-1 text-gray-500">
                      Bu departmanda yönetici rolüne sahip aktif çalışan yok.
                    </span>
                  )}
                </label>
                <button
                  disabled={busy}
                  className="px-4 py-2 rounded-lg bg-green-600 hover:bg-green-700 text-white text-sm font-medium cursor-pointer"
                >
                  Güncelle
                </button>
              </form>
            )}
          </div>
        </section>
      )}

      <div className="grid grid-cols-1 lg:grid-cols-2 gap-6">
        <section className="bg-white rounded-xl border border-gray-200 shadow-sm p-6 space-y-4">
          <div>
            <h2 className="text-lg font-bold text-gray-800">Yıllık İzin Hakkı Tanımla</h2>
            <p className="text-xs text-gray-500 mt-1">
              Aktif çalışanlara ilgili yıl için ek yıllık izin günü tanımlayın.
            </p>
          </div>
          <form onSubmit={addGrant} className="space-y-3">
            <label className="block text-xs font-medium text-gray-700">
              Çalışan
              <select
                required
                value={grantForm.employee_id}
                onChange={(e) => setGrantForm({ ...grantForm, employee_id: e.target.value })}
                className="mt-1 w-full border border-gray-300 rounded-lg px-3 py-2 bg-white text-sm"
              >
                <option value="">Çalışan seçin</option>
                {employees.filter((emp) => !emp.roles?.some((role) => role.name === 'SYSTEM_ADMIN')).map((emp) => (
                  <option key={emp.id} value={emp.id}>
                    {emp.name} ({emp.department}) — Mevcut: {emp.leaveBalance} gün
                  </option>
                ))}
              </select>
            </label>
            <div className="grid grid-cols-2 gap-3">
              <label className="text-xs font-medium text-gray-700">
                Hak Ediş Yılı
                <input
                  required
                  type="number"
                  min="2000"
                  max="2100"
                  value={grantForm.grant_year}
                  onChange={(e) => setGrantForm({ ...grantForm, grant_year: e.target.value })}
                  className="mt-1 w-full border border-gray-300 rounded-lg px-3 py-2 text-sm"
                />
              </label>
              <label className="text-xs font-medium text-gray-700">
                Gün Sayısı
                <input
                  required
                  type="number"
                  min="1"
                  max="366"
                  value={grantForm.days}
                  onChange={(e) => setGrantForm({ ...grantForm, days: e.target.value })}
                  className="mt-1 w-full border border-gray-300 rounded-lg px-3 py-2 text-sm"
                />
              </label>
            </div>
            <label className="block text-xs font-medium text-gray-700">
              Açıklama / Gerekçe
              <input
                required
                value={grantForm.reason}
                onChange={(e) => setGrantForm({ ...grantForm, reason: e.target.value })}
                className="mt-1 w-full border border-gray-300 rounded-lg px-3 py-2 text-sm"
              />
            </label>
            <button
              disabled={busy}
              className="px-4 py-2 rounded-lg bg-indigo-600 hover:bg-indigo-700 text-white text-sm font-medium cursor-pointer"
            >
              İzin Hakkı Ekle
            </button>
          </form>
        </section>

        <section className="bg-white rounded-xl border border-gray-200 shadow-sm p-6 space-y-4">
          <div>
            <h2 className="text-lg font-bold text-gray-800">Şirket Tatilleri</h2>
            <p className="text-xs text-gray-500 mt-1">
              Tanımlanan resmi/şirket tatilleri izin iş günü hesabından otomatik düşülür.
            </p>
          </div>
          <form onSubmit={addHoliday} className="grid grid-cols-1 sm:grid-cols-3 gap-3 items-end">
            <label className="text-xs font-medium text-gray-700">
              Tarih
              <input
                required
                type="date"
                value={holidayForm.holiday_date}
                onChange={(e) => setHolidayForm({ ...holidayForm, holiday_date: e.target.value })}
                className="mt-1 w-full border border-gray-300 rounded-lg px-3 py-2 text-sm"
              />
            </label>
            <label className="text-xs font-medium text-gray-700">
              Tatil Adı
              <input
                required
                placeholder="Örn: Cumhuriyet Bayramı"
                value={holidayForm.name}
                onChange={(e) => setHolidayForm({ ...holidayForm, name: e.target.value })}
                className="mt-1 w-full border border-gray-300 rounded-lg px-3 py-2 text-sm"
              />
            </label>
            <button
              disabled={busy}
              className="px-4 py-2 rounded-lg bg-indigo-600 hover:bg-indigo-700 text-white text-sm font-medium cursor-pointer"
            >
              Tatil Ekle
            </button>
          </form>

          <div className="divide-y max-h-44 overflow-y-auto text-sm border-t pt-2">
            {holidays.length > 0 ? (
              holidays.map((h) => (
                <div key={h.day} className="py-2 flex justify-between">
                  <span className="font-medium text-gray-800">{h.name}</span>
                  <span className="text-xs text-gray-500">{h.day}</span>
                </div>
              ))
            ) : (
              <p className="text-xs text-gray-500 py-4 text-center">Bu yıl için kayıtlı şirket tatili yok.</p>
            )}
          </div>
        </section>
      </div>
    </div>
  );
}
