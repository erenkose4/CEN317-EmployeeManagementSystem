import { useState } from 'react';

export default function EmployeeModal({ isOpen, onClose, onAddEmployee, departments = [], isAdmin }) {
  const [form, setForm] = useState({
    employee_number: '', first_name: '', last_name: '', email: '', password: '',
    job_title: '', department_id: '', hire_date: new Date().toISOString().slice(0, 10), salary: '',
    annual_leave_balance: 14, role: 'EMPLOYEE',
  });
  const [saving, setSaving] = useState(false);
  if (!isOpen) return null;
  const change = (event) => setForm({ ...form, [event.target.name]: event.target.value });

  const submit = async (event) => {
    event.preventDefault();
    setSaving(true);
    try {
      const saved = await onAddEmployee({
        employee_number: form.employee_number,
        first_name: form.first_name,
        last_name: form.last_name,
        email: form.email,
        password: form.password,
        job_title: form.job_title,
        department_id: Number(form.department_id),
        hire_date: form.hire_date,
        salary: Number(form.salary),
        annual_leave_balance: Number(form.annual_leave_balance),
        role_names: isAdmin && form.role !== 'EMPLOYEE' ? ['EMPLOYEE', form.role] : ['EMPLOYEE'],
      });
      if (saved === false) return;
      onClose();
    } finally {
      setSaving(false);
    }
  };

  const fields = [
    ['employee_number', 'Personel numarası', 'text'], ['first_name', 'Ad', 'text'],
    ['last_name', 'Soyad', 'text'], ['email', 'E-posta', 'email'], ['password', 'İlk şifre', 'password'],
    ['job_title', 'Unvan', 'text'], ['hire_date', 'İşe giriş tarihi', 'date'], ['salary', 'Maaş', 'number'],
    ['annual_leave_balance', 'Yıllık izin bakiyesi', 'number'],
  ];

  return <div className="fixed inset-0 z-50 bg-black/50 p-4 flex items-center justify-center overflow-y-auto">
    <form onSubmit={submit} className="bg-white rounded-xl shadow-lg max-w-2xl w-full p-6 space-y-4 my-auto">
      <div className="flex justify-between items-center border-b pb-3">
        <h2 className="text-lg font-bold">Backend’e çalışan ekle</h2>
        <button type="button" onClick={onClose} className="text-xl text-gray-500">×</button>
      </div>
      <div className="grid grid-cols-1 sm:grid-cols-2 gap-3">
        {fields.map(([name, label, type]) => <label key={name} className="text-sm font-medium text-gray-700">{label}
          <input name={name} type={type} required min={type === 'number' ? '0' : undefined}
            step={name === 'salary' ? '0.01' : undefined} minLength={name === 'password' ? 8 : undefined}
            value={form[name]} onChange={change} className="mt-1 w-full px-3 py-2 border rounded-lg" />
        </label>)}
        <label className="text-sm font-medium text-gray-700">Departman
          <select name="department_id" required value={form.department_id} onChange={change} className="mt-1 w-full px-3 py-2 border rounded-lg bg-white">
            <option value="">Departman seçin</option>
            {departments.map((department) => <option key={department.id} value={department.id}>{department.name}</option>)}
          </select>
        </label>
        {isAdmin && <label className="text-sm font-medium text-gray-700">Ek rol
          <select name="role" value={form.role} onChange={change} className="mt-1 w-full px-3 py-2 border rounded-lg bg-white">
            <option value="EMPLOYEE">Çalışan</option><option value="DEPARTMENT_MANAGER">Departman yöneticisi</option><option value="HR">İnsan Kaynakları</option>
          </select>
        </label>}
      </div>
      <p className="text-xs text-gray-500">Maaş, başlangıç kaydı olarak güvenli şekilde backend’e gönderilir.</p>
      <div className="flex justify-end gap-3 border-t pt-4">
        <button type="button" onClick={onClose} className="px-4 py-2 rounded-lg bg-gray-100">Vazgeç</button>
        <button disabled={saving} className="px-4 py-2 rounded-lg bg-indigo-600 text-white disabled:opacity-60">{saving ? 'Kaydediliyor…' : 'Kaydet'}</button>
      </div>
    </form>
  </div>;
}
