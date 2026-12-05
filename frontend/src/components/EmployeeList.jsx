import { useState } from 'react';

export default function EmployeeList({
  employees,
  onOpenModal,
  currentUser,
  onSelectEmployee,
  canCreate,
}) {
  const [searchTerm, setSearchTerm] = useState('');
  const [selectedDept, setSelectedDept] = useState('Tümü');

  const userRoles = currentUser?.rawRoles || [];
  const isAdmin = userRoles.includes('SYSTEM_ADMIN');
  const isHR = userRoles.includes('HR');
  const isDeptManagerOnly = userRoles.includes('DEPARTMENT_MANAGER') && !isHR && !isAdmin;
  const isStandardEmployee = !isAdmin && !isHR && !isDeptManagerOnly;

  const canFilter = isAdmin || isHR || isDeptManagerOnly;
  const showLeaveBalanceColumn = !isStandardEmployee;

  // The API already limits managers to their assigned department.
  // HR colleagues must remain visible so the manager can edit their salary.
  const visibleEmployees = employees;

  const departments = [...new Set(visibleEmployees.map((employee) => employee.department).filter(Boolean))];

  const filteredEmployees = visibleEmployees.filter((emp) => {
    if (!canFilter) return true;
    const term = searchTerm.toLowerCase();
    const matchesSearch =
      emp.name.toLowerCase().includes(term) ||
      emp.email.toLowerCase().includes(term) ||
      (emp.phone || '').toLowerCase().includes(term);
    const matchesDept = selectedDept === 'Tümü' || emp.department === selectedDept;
    return matchesSearch && matchesDept;
  });

  const colCount = showLeaveBalanceColumn ? 6 : 5;

  return (
    <div className="bg-white rounded-xl shadow-sm border border-gray-200 overflow-hidden">
      <div className="p-6 border-b border-gray-200 flex flex-col md:flex-row md:items-center justify-between gap-4">
        <div>
          <h3 className="text-xl font-bold text-gray-800">
            {isStandardEmployee ? 'Personel Profilim' : 'Personel Listesi'}
          </h3>
          <p className="text-sm text-gray-500 mt-1">
            {isStandardEmployee
              ? 'Kendi personel profiliniz ve iletişim bilgileriniz'
              : isDeptManagerOnly
                ? 'Yönettiğiniz departmandaki çalışanlar ve iletişim bilgileri'
                : 'Şirket çalışanlarının detaylı görünümü, iletişim bilgileri ve rolleri'}
          </p>
        </div>

        <div className="flex flex-wrap items-center gap-3">
          {canFilter && (
            <>
              <select
                aria-label="Departman filtresi"
                value={selectedDept}
                onChange={(e) => setSelectedDept(e.target.value)}
                className="px-3 py-2 border border-gray-300 rounded-lg text-sm outline-none bg-white"
              >
                <option value="Tümü">Tüm Departmanlar</option>
                {departments.map((department) => (
                  <option key={department} value={department}>
                    {department}
                  </option>
                ))}
              </select>

              <input
                type="text"
                value={searchTerm}
                onChange={(e) => setSearchTerm(e.target.value)}
                placeholder="İsim, e-posta veya telefon ara..."
                className="px-4 py-2 border border-gray-300 rounded-lg text-sm outline-none w-full md:w-56"
              />
            </>
          )}

          {canCreate && (
            <button
              onClick={onOpenModal}
              className="bg-indigo-600 hover:bg-indigo-700 text-white font-medium text-sm px-4 py-2 rounded-lg transition-colors cursor-pointer whitespace-nowrap"
            >
              + Yeni Personel
            </button>
          )}
        </div>
      </div>

      <div className="overflow-x-auto">
        <table className="w-full text-left border-collapse">
          <thead>
            <tr className="bg-gray-50 border-b border-gray-200 text-xs font-semibold text-gray-500 uppercase tracking-wider">
              <th className="py-3 px-6">Ad Soyad</th>
              <th className="py-3 px-6">İletişim</th>
              <th className="py-3 px-6">Departman</th>
              <th className="py-3 px-6">Rol</th>
              <th className="py-3 px-6">Performans</th>
              {showLeaveBalanceColumn && <th className="py-3 px-6">Kalan İzin</th>}
            </tr>
          </thead>
          <tbody className="divide-y divide-gray-200 text-sm">
            {filteredEmployees.length > 0 ? (
              filteredEmployees.map((emp) => (
                <tr
                  key={emp.id}
                  onClick={() => onSelectEmployee(emp)}
                  className="hover:bg-indigo-50/50 transition-colors cursor-pointer"
                >
                  <td className="py-4 px-6 font-medium text-gray-900">
                    {emp.name}
                    <div className="text-xs text-gray-400 font-normal">{emp.job_title}</div>
                  </td>
                  <td className="py-4 px-6">
                    <div className="text-gray-700 text-xs">{emp.email}</div>
                    <div className="text-gray-400 text-xs mt-0.5">
                      {emp.phone ? `📞 ${emp.phone}` : 'Telefon girilmemiş'}
                    </div>
                  </td>
                  <td className="py-4 px-6 text-gray-600">{emp.department}</td>
                  <td className="py-4 px-6">
                    <span
                      className={`inline-block px-2.5 py-1 rounded-full text-xs font-semibold ${
                        ['Yönetici', 'Departman Yöneticisi', 'Sistem Admini'].includes(emp.role)
                          ? 'bg-purple-100 text-purple-700'
                          : emp.role === 'İnsan Kaynakları'
                            ? 'bg-blue-100 text-blue-700'
                            : 'bg-green-100 text-green-700'
                      }`}
                    >
                      {emp.role}
                    </span>
                  </td>
                  <td className="py-4 px-6">
                    <div className="flex items-center space-x-2">
                      <div className="w-16 bg-gray-200 rounded-full h-2 overflow-hidden">
                        <div
                          className="bg-indigo-600 h-full rounded-full"
                          style={{ width: `${emp.performance ?? 0}%` }}
                        />
                      </div>
                      <span className="text-xs font-semibold text-gray-700">
                        {emp.performance == null ? '—' : `%${emp.performance}`}
                      </span>
                    </div>
                  </td>
                  {showLeaveBalanceColumn && (
                    <td className="py-4 px-6 text-gray-600 font-medium">{emp.leaveBalance == null ? 'Kapsam dışı' : `${emp.leaveBalance} gün`}</td>
                  )}
                </tr>
              ))
            ) : (
              <tr>
                <td colSpan={colCount} className="py-8 text-center text-gray-500 text-sm">
                  Aranan kriterlere uygun personel bulunamadı.
                </td>
              </tr>
            )}
          </tbody>
        </table>
      </div>
    </div>
  );
}
