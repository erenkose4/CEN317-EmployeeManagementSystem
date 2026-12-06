import { useEffect, useState } from 'react';
import { get } from '../api';
import { employeePermissions } from '../permissions';

const ROLE_OPTIONS = [
  ['EMPLOYEE', 'Çalışan (Temel Rol)'],
  ['DEPARTMENT_MANAGER', 'Departman Yöneticisi'],
  ['HR', 'İnsan Kaynakları'],
  ['SYSTEM_ADMIN', 'Sistem Admini'],
];
const EMPTY_SALARY_HISTORY = { items: [], current_salary: null };
const salaryFormatter = new Intl.NumberFormat('tr-TR', { style: 'currency', currency: 'TRY' });

export default function EmployeeDetailModal({
  employee,
  currentUser,
  departments = [],
  onClose,
  onUpdateEmployee,
  onSuspendEmployee,
  personalView,
}) {
  const [tab, setTab] = useState('profile');
  const [career, setCareer] = useState([]);
  const [salaryData, setSalaryData] = useState(EMPTY_SALARY_HISTORY);
  const [historyError, setHistoryError] = useState('');
  const [confirmSuspend, setConfirmSuspend] = useState(false);
  const [saving, setSaving] = useState(false);
  const [form, setForm] = useState(() => ({
    first_name: employee?.first_name || '',
    last_name: employee?.last_name || '',
    email: employee?.email || '',
    phone: employee?.phone || '',
    bio: employee?.bio || '',
    job_title: employee?.job_title || '',
    department_id: String(employee?.department?.id || employee?.department_id || ''),
    salary: '',
    salary_effective_date: '',
    reason: '',
    password: '',
    role_names: (employee?.roles || []).map((r) => r.name),
  }));

  const permissions = employeePermissions(currentUser, employee, form.role_names);
  const { isAdmin, employeeIsAdmin, canEditProfile, canEditSalary } = permissions;
  const showPersonalProfile = personalView || permissions.isStandardEmployee;
  const canEdit = !showPersonalProfile && permissions.canEdit;
  const canSeeSalary = !showPersonalProfile && permissions.canSeeSalary;
  const employeeId = employee?.id;

  useEffect(() => {
    if (!employeeId) return;
    let active = true;
    get(`/history/career/${employeeId}`)
      .then((res) => {
        if (active) setCareer(res?.items || []);
      })
      .catch(() => {
        if (active) setCareer([]);
      });

    if (canSeeSalary) {
      get(`/history/salary/${employeeId}`)
        .then((res) => {
          if (active) setSalaryData(res || EMPTY_SALARY_HISTORY);
        })
        .catch(() => {
          if (active) setSalaryData(EMPTY_SALARY_HISTORY);
        });
    }
    return () => {
      active = false;
    };
  }, [employeeId, canSeeSalary]);

  if (!employee) return null;

  const salaryHistory = salaryData.items;
  const ownSalary = employeeId === currentUser?.id ? currentUser.salary : null;
  const currentSalary = employeeIsAdmin ? null : canSeeSalary ? salaryData.current_salary ?? ownSalary : ownSalary;
  const deptNameById = (id) => departments.find((d) => d.id === id)?.name || `#${id}`;

  const toggleRole = (roleName) => {
    if (roleName === 'EMPLOYEE') return;
    const exists = form.role_names.includes(roleName);
    const next = exists
      ? form.role_names.filter((r) => r !== roleName)
      : [...form.role_names, roleName];
    setForm({ ...form, role_names: next });
  };

  const handleSave = async (event) => {
    event.preventDefault();
    setSaving(true);
    setHistoryError('');
    try {
      const payload = { expected_version: employee.version };
      if (canEditProfile) {
        if (form.first_name !== employee.first_name) payload.first_name = form.first_name.trim();
        if (form.last_name !== employee.last_name) payload.last_name = form.last_name.trim();
        if (form.email !== employee.email) payload.email = form.email.trim();
        if (form.phone !== (employee.phone || '')) payload.phone = form.phone.trim();
        if (form.bio !== (employee.bio || '')) payload.bio = form.bio.trim();
        if (form.job_title !== employee.job_title) payload.job_title = form.job_title.trim();
        const currentDeptId = String(employee.department?.id || employee.department_id || '');
        if (form.department_id && form.department_id !== currentDeptId) {
          payload.department_id = Number(form.department_id);
        }
      }
      if (canEditSalary) {
        if (form.salary) {
          payload.salary = form.salary;
          if (form.salary_effective_date) payload.salary_effective_date = form.salary_effective_date;
        } else if (form.salary_effective_date) {
          setHistoryError('Geçerlilik tarihi seçtiğinizde yeni maaş tutarını girin.');
          return;
        }
      }
      if (payload.salary !== undefined || payload.job_title !== undefined || payload.department_id !== undefined) {
          if (!form.reason.trim()) {
            setHistoryError('Maaş, departman veya unvan değişikliği için gerekçe girmelisiniz.');
            return;
          }
          payload.reason = form.reason.trim();
      }
      if (isAdmin) {
        const currentRoles = [...(employee.roles || []).map((r) => r.name)].sort().join(',');
        const nextRoles = [...form.role_names].sort().join(',');
        if (currentRoles !== nextRoles) payload.role_names = form.role_names;
        if (form.password.trim()) payload.password = form.password.trim();
      }
      const ok = await onUpdateEmployee(employee.id, payload);
      if (ok) onClose();
    } finally {
      setSaving(false);
    }
  };

  const handleSuspendConfirm = async () => {
    setSaving(true);
    try {
      const ok = await onSuspendEmployee(employee.id);
      if (ok) onClose();
    } finally {
      setSaving(false);
    }
  };

  return (
    <div className="fixed inset-0 bg-black/50 flex items-center justify-center p-4 z-50 overflow-y-auto">
      <section
        role="dialog"
        aria-modal="true"
        aria-labelledby="employee-detail-title"
        className="bg-white rounded-xl shadow-lg max-w-xl w-full p-6 border border-gray-200 my-auto"
      >
        <div className="flex justify-between items-center mb-4 border-b pb-3">
          <h2 id="employee-detail-title" className="text-lg font-bold text-gray-800">
            Personel Detay Kartı
          </h2>
          <button
            onClick={onClose}
            className="text-gray-400 hover:text-gray-600 font-bold text-xl cursor-pointer"
            aria-label="Kapat"
          >
            ×
          </button>
        </div>

        <div className="bg-indigo-50 p-4 rounded-xl flex items-center justify-between gap-4 mb-4">
          <div className="flex items-center space-x-4">
            <div className="w-12 h-12 bg-indigo-600 text-white rounded-full flex items-center justify-center font-bold text-lg">
              {employee.name?.charAt(0)}
            </div>
            <div>
              <h3 className="font-bold text-gray-900">{employee.name}</h3>
              <p className="text-gray-500 text-xs">{employee.email}</p>
              {employee.phone && <p className="text-indigo-700 text-xs mt-0.5">📞 {employee.phone}</p>}
            </div>
          </div>
          <span className="px-2.5 py-1 rounded-full text-xs font-semibold bg-white text-indigo-700 border border-indigo-200">
            {employee.employee_number}
          </span>
        </div>

        <div className="flex flex-wrap gap-2 border-b pb-3 mb-4 text-xs font-semibold">
          <button
            type="button"
            onClick={() => setTab('profile')}
            className={`px-3 py-1.5 rounded-lg cursor-pointer ${
              tab === 'profile' ? 'bg-indigo-600 text-white' : 'bg-gray-100 text-gray-600'
            }`}
          >
            Profil & İletişim
          </button>
          {canEdit && (
            <button
              type="button"
              onClick={() => setTab('edit')}
              className={`px-3 py-1.5 rounded-lg cursor-pointer ${
                tab === 'edit' ? 'bg-indigo-600 text-white' : 'bg-gray-100 text-gray-600'
              }`}
            >
              Düzenle
            </button>
          )}
          <button
            type="button"
            onClick={() => setTab('career')}
            className={`px-3 py-1.5 rounded-lg cursor-pointer ${
              tab === 'career' ? 'bg-indigo-600 text-white' : 'bg-gray-100 text-gray-600'
            }`}
          >
            Kariyer Geçmişi ({career.length})
          </button>
          {canSeeSalary && (
            <button
              type="button"
              onClick={() => setTab('salary')}
              className={`px-3 py-1.5 rounded-lg cursor-pointer ${
                tab === 'salary' ? 'bg-indigo-600 text-white' : 'bg-gray-100 text-gray-600'
              }`}
            >
              Maaş Geçmişi ({salaryHistory.length})
            </button>
          )}
        </div>

        {tab === 'profile' && (
          <div className="space-y-4">
            <div className="grid grid-cols-2 gap-4 bg-gray-50 p-4 rounded-xl border border-gray-200 text-sm">
              <div>
                <span className="text-gray-400 block text-xs">Departman</span>
                <span className="font-semibold text-gray-800">{employee.department}</span>
              </div>
              <div>
                <span className="text-gray-400 block text-xs">Rol</span>
                <span className="font-semibold text-gray-800">{employee.role}</span>
              </div>
              <div>
                <span className="text-gray-400 block text-xs">Unvan</span>
                <span className="font-semibold text-gray-800">{employee.job_title}</span>
              </div>
              <div>
                <span className="text-gray-400 block text-xs">Telefon</span>
                <span className="font-semibold text-gray-800">{employee.phone || 'Belirtilmemiş'}</span>
              </div>
              <div>
                <span className="text-gray-400 block text-xs">Performans</span>
                <span className="font-semibold text-gray-800">
                  {employeeIsAdmin ? 'Kapsam dışı' : employee.performance == null ? 'Henüz değerlendirme yok' : `%${employee.performance}`}
                </span>
              </div>
              <div>
                <span className="text-gray-400 block text-xs">İşe giriş</span>
                <span className="font-semibold text-gray-800">{employee.hire_date}</span>
              </div>
              {currentSalary != null && (
                <div>
                  <span className="text-gray-400 block text-xs">Güncel Brüt Maaş</span>
                  <span className="font-semibold text-gray-800">{salaryFormatter.format(currentSalary)}</span>
                </div>
              )}
              {!showPersonalProfile && !employeeIsAdmin && (
                <div>
                  <span className="text-gray-400 block text-xs">Kalan izin</span>
                  <span className="font-semibold text-gray-800">{employee.leaveBalance} gün</span>
                </div>
              )}
              <div>
                <span className="text-gray-400 block text-xs">Durum</span>
                <span className="font-semibold text-green-700">{employee.status}</span>
              </div>
            </div>
            <div className="bg-gray-50 p-4 rounded-xl border border-gray-200 text-sm">
              <span className="text-gray-400 block text-xs mb-1">Hakkında / İletişim Notu</span>
              <p className="text-gray-700">{employee.bio || 'Henüz ek iletişim notu eklenmemiş.'}</p>
            </div>
          </div>
        )}

        {tab === 'edit' && canEdit && (
          <form onSubmit={handleSave} className="space-y-3 text-sm">
            {historyError && (
              <p role="alert" className="p-2.5 rounded-lg bg-red-50 text-red-700 text-xs">
                {historyError}
              </p>
            )}
            {canEditProfile && (
              <>
                <div className="grid grid-cols-2 gap-3">
                  <label className="text-xs font-medium text-gray-700">
                    Ad
                    <input
                      value={form.first_name}
                      onChange={(e) => setForm({ ...form, first_name: e.target.value })}
                      className="mt-1 w-full px-3 py-1.5 border rounded-lg"
                    />
                  </label>
                  <label className="text-xs font-medium text-gray-700">
                    Soyad
                    <input
                      value={form.last_name}
                      onChange={(e) => setForm({ ...form, last_name: e.target.value })}
                      className="mt-1 w-full px-3 py-1.5 border rounded-lg"
                    />
                  </label>
                  <label className="text-xs font-medium text-gray-700">
                    E-posta
                    <input
                      type="email"
                      value={form.email}
                      onChange={(e) => setForm({ ...form, email: e.target.value })}
                      className="mt-1 w-full px-3 py-1.5 border rounded-lg"
                    />
                  </label>
                  <label className="text-xs font-medium text-gray-700">
                    Telefon
                    <input
                      value={form.phone}
                      maxLength={30}
                      placeholder="05XX XXX XX XX"
                      onChange={(e) => setForm({ ...form, phone: e.target.value })}
                      className="mt-1 w-full px-3 py-1.5 border rounded-lg"
                    />
                  </label>
                  <label className="text-xs font-medium text-gray-700">
                    Unvan
                    <input
                      value={form.job_title}
                      onChange={(e) => setForm({ ...form, job_title: e.target.value })}
                      className="mt-1 w-full px-3 py-1.5 border rounded-lg"
                    />
                  </label>
                  <label className="text-xs font-medium text-gray-700">
                    Departman
                    <select
                      value={form.department_id}
                      onChange={(e) => setForm({ ...form, department_id: e.target.value })}
                      className="mt-1 w-full px-3 py-1.5 border rounded-lg bg-white"
                    >
                      {departments.map((d) => (
                        <option key={d.id} value={d.id}>
                          {d.name}
                        </option>
                      ))}
                    </select>
                  </label>
                </div>
                <label className="block text-xs font-medium text-gray-700">
                  Hakkında / İletişim Notu
                  <textarea
                    rows="2"
                    maxLength={500}
                    value={form.bio}
                    onChange={(e) => setForm({ ...form, bio: e.target.value })}
                    className="mt-1 w-full px-3 py-1.5 border rounded-lg"
                  />
                </label>
              </>
            )}
            {canEditSalary && (
                <div className="grid grid-cols-1 sm:grid-cols-2 gap-3 border-t pt-3">
                  <label className="text-xs font-medium text-gray-700">
                    Yeni Brüt Maaş (TL)
                    <input
                      type="number"
                      min="0.01"
                      max="9999999999.99"
                      step="0.01"
                      value={form.salary}
                      onChange={(e) => setForm({ ...form, salary: e.target.value })}
                      className="mt-1 w-full px-3 py-1.5 border rounded-lg"
                    />
                  </label>
                  <label className="text-xs font-medium text-gray-700">
                    Geçerlilik Tarihi (boşsa bugün)
                    <input
                      type="date"
                      min={employee.hire_date}
                      value={form.salary_effective_date}
                      onChange={(e) => setForm({ ...form, salary_effective_date: e.target.value })}
                      className="mt-1 w-full px-3 py-1.5 border rounded-lg"
                    />
                  </label>
                </div>
            )}
            {(canEditProfile || canEditSalary) && (
                <label className="block text-xs font-medium text-gray-700">
                  Değişiklik Gerekçesi (maaş, departman veya unvan değişiyorsa zorunlu)
                  <input
                    value={form.reason}
                    maxLength={500}
                    placeholder="Örn: Yıllık maaş artışı"
                    onChange={(e) => setForm({ ...form, reason: e.target.value })}
                    className="mt-1 w-full px-3 py-1.5 border rounded-lg"
                  />
                </label>
            )}

            {isAdmin && (
              <div className="space-y-3 border-t pt-3">
                <div>
                  <span className="block text-xs font-medium text-gray-700 mb-1.5">Rol Yetkileri</span>
                  <div className="grid grid-cols-2 gap-2">
                    {ROLE_OPTIONS.map(([code, label]) => (
                      <label
                        key={code}
                        className="flex items-center gap-2 text-xs bg-gray-50 p-2 rounded-lg border"
                      >
                        <input
                          type="checkbox"
                          checked={form.role_names.includes(code)}
                          disabled={code === 'EMPLOYEE'}
                          onChange={() => toggleRole(code)}
                        />
                        <span>{label}</span>
                      </label>
                    ))}
                  </div>
                </div>
                <label className="block text-xs font-medium text-gray-700">
                  Yeni Şifre Belirle (İsteğe bağlı, en az 8 karakter)
                  <input
                    type="password"
                    minLength={8}
                    value={form.password}
                    placeholder="Boş bırakırsanız şifre değişmez"
                    onChange={(e) => setForm({ ...form, password: e.target.value })}
                    className="mt-1 w-full px-3 py-1.5 border rounded-lg"
                  />
                </label>
              </div>
            )}

            {confirmSuspend ? (
              <div className="p-3 rounded-lg bg-red-50 border border-red-200 flex items-center justify-between gap-2 text-xs">
                <span className="text-red-800 font-medium">
                  <strong>{employee.name}</strong> hesabını askıya almak istediğinize emin misiniz?
                </span>
                <div className="flex gap-2 shrink-0">
                  <button
                    type="button"
                    disabled={saving}
                    onClick={() => setConfirmSuspend(false)}
                    className="px-2.5 py-1.5 bg-white border border-gray-300 rounded-lg cursor-pointer"
                  >
                    Vazgeç
                  </button>
                  <button
                    type="button"
                    disabled={saving}
                    onClick={handleSuspendConfirm}
                    className="px-2.5 py-1.5 bg-red-600 text-white font-semibold rounded-lg cursor-pointer"
                  >
                    Evet, Askıya Al
                  </button>
                </div>
              </div>
            ) : (
              <div className="flex items-center justify-between pt-3 border-t">
                {isAdmin && employee.id !== currentUser?.id ? (
                  <button
                    type="button"
                    disabled={saving}
                    onClick={() => setConfirmSuspend(true)}
                    className="px-3 py-2 text-xs bg-red-50 hover:bg-red-100 text-red-700 font-semibold rounded-lg cursor-pointer"
                  >
                    Hesabı Askıya Al
                  </button>
                ) : (
                  <span />
                )}
                <button
                  disabled={saving}
                  type="submit"
                  className="px-4 py-2 text-xs bg-indigo-600 hover:bg-indigo-700 text-white font-semibold rounded-lg cursor-pointer disabled:opacity-50"
                >
                  {saving ? 'Kaydediliyor…' : 'Değişiklikleri Kaydet'}
                </button>
              </div>
            )}
          </form>
        )}

        {tab === 'career' && (
          <div className="space-y-2 max-h-60 overflow-y-auto text-sm">
            {career.length > 0 ? (
              career.map((row) => (
                <div key={row.id} className="p-3 bg-gray-50 rounded-lg border border-gray-200">
                  <div className="flex justify-between font-semibold text-gray-800">
                    <span>
                      {row.job_title} · {deptNameById(row.department_id)}
                    </span>
                    <span className="text-xs text-gray-500">{row.effective_date}</span>
                  </div>
                  <p className="text-xs text-gray-600 mt-1">{row.reason}</p>
                </div>
              ))
            ) : (
              <p className="text-center text-gray-500 py-6 text-xs">Kariyer geçmişi kaydı bulunamadı.</p>
            )}
          </div>
        )}

        {tab === 'salary' && canSeeSalary && (
          <div className="space-y-2 max-h-60 overflow-y-auto text-sm">
            {salaryHistory.length > 0 ? (
              salaryHistory.map((row) => (
                <div key={row.id} className="p-3 bg-gray-50 rounded-lg border border-gray-200">
                  <div className="flex justify-between font-semibold text-gray-800">
                    <span>{salaryFormatter.format(row.amount)}</span>
                    <span className="text-xs text-gray-500">{row.effective_date}</span>
                  </div>
                  <p className="text-xs text-gray-600 mt-1">{row.reason}</p>
                </div>
              ))
            ) : (
              <p className="text-center text-gray-500 py-6 text-xs">Maaş geçmişi kaydı bulunamadı.</p>
            )}
          </div>
        )}

        <div className="flex justify-end pt-4 mt-4 border-t">
          <button
            onClick={onClose}
            className="px-4 py-2 text-sm bg-gray-200 hover:bg-gray-300 text-gray-700 font-medium rounded-lg cursor-pointer"
          >
            Kapat
          </button>
        </div>
      </section>
    </div>
  );
}
