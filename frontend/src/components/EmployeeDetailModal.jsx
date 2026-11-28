export default function EmployeeDetailModal({ employee, onClose }) {
  if (!employee) return null;
  return <div className="fixed inset-0 bg-black/50 flex items-center justify-center p-4 z-50">
    <section role="dialog" aria-modal="true" aria-labelledby="employee-detail-title" className="bg-white rounded-xl shadow-lg max-w-md w-full p-6 border border-gray-200">
      <div className="flex justify-between items-center mb-4 border-b pb-3">
        <h2 id="employee-detail-title" className="text-lg font-bold text-gray-800">Personel Detay Kartı</h2>
        <button onClick={onClose} className="text-gray-400 hover:text-gray-600 font-bold text-lg" aria-label="Kapat">×</button>
      </div>
      <div className="bg-indigo-50 p-4 rounded-xl flex items-center space-x-4 mb-4">
        <div className="w-12 h-12 bg-indigo-600 text-white rounded-full flex items-center justify-center font-bold text-lg">{employee.name?.charAt(0)}</div>
        <div><h3 className="font-bold text-gray-900">{employee.name}</h3><p className="text-gray-500 text-xs">{employee.email}</p></div>
      </div>
      <div className="grid grid-cols-2 gap-4 bg-gray-50 p-4 rounded-xl border border-gray-200 text-sm">
        <div><span className="text-gray-400 block text-xs">Departman</span><span className="font-semibold text-gray-800">{employee.department}</span></div>
        <div><span className="text-gray-400 block text-xs">Rol</span><span className="font-semibold text-gray-800">{employee.role}</span></div>
        <div><span className="text-gray-400 block text-xs">Unvan</span><span className="font-semibold text-gray-800">{employee.job_title}</span></div>
        <div><span className="text-gray-400 block text-xs">Kalan izin</span><span className="font-semibold text-gray-800">{employee.leaveBalance} gün</span></div>
        <div><span className="text-gray-400 block text-xs">Performans</span><span className="font-semibold text-gray-800">{employee.performance == null ? 'Henüz değerlendirme yok' : `%${employee.performance}`}</span></div>
        <div><span className="text-gray-400 block text-xs">İşe giriş</span><span className="font-semibold text-gray-800">{employee.hire_date}</span></div>
      </div>
      <div className="flex justify-end pt-4 mt-4 border-t"><button onClick={onClose} className="px-4 py-2 text-sm bg-gray-200 hover:bg-gray-300 text-gray-700 font-medium rounded-lg">Kapat</button></div>
    </section>
  </div>;
}
