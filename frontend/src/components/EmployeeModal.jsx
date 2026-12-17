import { useState } from 'react';

const initialForm = () => ({
  employee_number: '',
  first_name: '',
  last_name: '',
  email: '',
  password: '',
  job_title: '',
  department_id: '',
  hire_date: new Date().toISOString().slice(0, 10),
  salary: '',
  annual_leave_balance: 14,
  phone: '',
  bio: '',
  role: 'EMPLOYEE',
});

export default function EmployeeModal({ isOpen, onClose, onAddEmployee, departments = [], isAdmin }) {
  const [form, setForm] = useState(initialForm);
  const [saving, setSaving] = useState(false);

  if (!isOpen) return null;

  const change = (event) => setForm({ ...form, [event.target.name]: event.target.value });

  const submit = async (event) => {
    event.preventDefault();
    setSaving(true);
    try {
      const saved = await onAddEmployee({
        employee_number: form.employee_number.trim(),
        first_name: form.first_name.trim(),
        last_name: form.last_name.trim(),
        email: form.email.trim(),
        password: form.password,
        job_title: form.job_title.trim(),
        department_id: Number(form.department_id),
        hire_date: form.hire_date,
        salary: isAdmin && form.role === 'SYSTEM_ADMIN' ? null : form.salary,
        annual_leave_balance: isAdmin && form.role === 'SYSTEM_ADMIN' ? 0 : Number(form.annual_leave_balance),
        phone: form.phone.trim(),
        bio: form.bio.trim(),
        role_names: isAdmin && form.role !== 'EMPLOYEE' ? ['EMPLOYEE', form.role] : ['EMPLOYEE'],
      });
      if (saved === false) return;
      setForm(initialForm());
      onClose();
    } finally {
      setSaving(false);
    }
  };

  const fields = [
    ['employee_number', 'Personel numarası', 'text', 'Örn: EMP105', true],
    ['first_name', 'Ad', 'text', 'Örn: Caner', true],
    ['last_name', 'Soyad', 'text', 'Örn: Çalışkan', true],
    ['email', 'E-posta', 'email', 'caner@sirket.com', true],
    ['password', 'İlk şifre (en az 8 karakter)', 'password', '••••••••', true],
    ['phone', 'Telefon', 'tel', '05XX XXX XX XX', false],
    ['job_title', 'Unvan', 'text', 'Örn: Yazılım Mühendisi', true],
    ['hire_date', 'İşe giriş tarihi', 'date', '', true],
    ['salary', 'Maaş (TL)', 'number', 'Örn: 55000', true],
    ['annual_leave_balance', 'Yıllık izin bakiyesi (gün)', 'number', '14', true],
  ];

  return (
    <div className="fixed inset-0 z-50 bg-black/50 p-4 flex items-center justify-center overflow-y-auto">
      <form
        onSubmit={submit}
        className="bg-white rounded-xl shadow-lg max-w-2xl w-full p-6 space-y-4 my-auto border border-gray-200"
      >
        <div className="flex justify-between items-center border-b pb-3">
          <h2 className="text-lg font-bold text-gray-800">Yeni Personel Ekle</h2>
          <button
            type="button"
            onClick={onClose}
            aria-label="Kapat"
            className="text-xl text-gray-500 hover:text-gray-700 cursor-pointer"
          >
            ×
          </button>
        </div>

        <div className="grid grid-cols-1 sm:grid-cols-2 gap-3">
          {fields.filter(([name]) => form.role !== 'SYSTEM_ADMIN' || !['salary', 'annual_leave_balance'].includes(name)).map(([name, label, type, placeholder, isReq]) => (
            <label key={name} className="text-sm font-medium text-gray-700">
              {label}
              <input
                name={name}
                type={type}
                required={isReq}
                placeholder={placeholder}
                min={name === 'salary' ? '0.01' : type === 'number' ? '0' : undefined}
                step={name === 'salary' ? '0.01' : undefined}
                minLength={name === 'password' ? 8 : undefined}
                maxLength={name === 'phone' ? 30 : undefined}
                value={form[name]}
                onChange={change}
                className="mt-1 w-full px-3 py-2 border border-gray-300 rounded-lg text-sm outline-none focus:ring-2 focus:ring-indigo-500"
              />
            </label>
          ))}

          <label className="text-sm font-medium text-gray-700">
            Departman
            <select
              name="department_id"
              required
              value={form.department_id}
              onChange={change}
              className="mt-1 w-full px-3 py-2 border border-gray-300 rounded-lg bg-white text-sm outline-none"
            >
              <option value="">Departman seçin</option>
              {departments.map((department) => (
                <option key={department.id} value={department.id}>
                  {department.name}
                </option>
              ))}
            </select>
          </label>

          {isAdmin && (
            <label className="text-sm font-medium text-gray-700">
              Ek rol
              <select
                name="role"
                value={form.role}
                onChange={change}
                className="mt-1 w-full px-3 py-2 border border-gray-300 rounded-lg bg-white text-sm outline-none"
              >
                <option value="EMPLOYEE">Çalışan</option>
                <option value="DEPARTMENT_MANAGER">Departman Yöneticisi</option>
                <option value="HR">İnsan Kaynakları</option>
                <option value="SYSTEM_ADMIN">Sistem Admini</option>
              </select>
            </label>
          )}
          {isAdmin && form.role === 'DEPARTMENT_MANAGER' && (
            <p className="sm:col-span-2 text-xs text-gray-500">
              Seçilen departmanın yöneticisi yoksa bu kişi otomatik olarak departman yöneticisi atanır.
              Yöneticisi varsa mevcut yönetici değişmez.
            </p>
          )}
        </div>

        <label className="block text-sm font-medium text-gray-700">
          Kısa Hakkında / İletişim Notu
          <textarea
            name="bio"
            rows="2"
            maxLength={500}
            placeholder="Ofis dahili numarası, uzmanlık alanı veya notlar..."
            value={form.bio}
            onChange={change}
            className="mt-1 w-full px-3 py-2 border border-gray-300 rounded-lg text-sm outline-none focus:ring-2 focus:ring-indigo-500"
          />
        </label>

        <div className="flex justify-end gap-3 border-t pt-4">
          <button
            type="button"
            onClick={onClose}
            className="px-4 py-2 rounded-lg bg-gray-100 hover:bg-gray-200 text-sm font-medium text-gray-700 cursor-pointer"
          >
            Vazgeç
          </button>
          <button
            disabled={saving}
            className="px-4 py-2 rounded-lg bg-indigo-600 hover:bg-indigo-700 text-white text-sm font-medium disabled:opacity-60 cursor-pointer"
          >
            {saving ? 'Kaydediliyor…' : 'Kaydet'}
          </button>
        </div>
      </form>
    </div>
  );
}
