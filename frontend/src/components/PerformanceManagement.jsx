import React, { useState } from 'react';

export default function PerformanceManagement({ employees, setEmployees, currentUser, addActivity }) {
  const [searchTerm, setSearchTerm] = useState('');

  const isManager = currentUser?.role === 'Yönetici';
  const isHR = currentUser?.role === 'İnsan Kaynakları';
  const isManagerOrHR = isManager || isHR;

  const handleScoreChange = (id, newScore) => {
    const targetEmp = employees.find(emp => emp.id === id);
    if (!targetEmp) return;

    // 1. Kimse kendi puanını değiştiremez!
    if (targetEmp.email === currentUser.email) return;

    // 2. İK sadece "Personel" rolündekilerin puanını değiştirebilir (Yöneticininkini değiştiremez)
    if (isHR && targetEmp.role !== 'Personel') return;

    // 3. Genel yetki kontrolü
    if (!isManagerOrHR) return;

    const score = Math.max(0, Math.min(100, Number(newScore)));
    
    setEmployees(employees.map(emp => {
      if (emp.id === id) {
        const updated = { ...emp, performance: score };
        if (addActivity) {
          addActivity(`${emp.name} personelinin performansı %${score} olarak güncellendi (${currentUser.name}).`);
        }
        return updated;
      }
      return emp;
    }));
  };

  const filteredEmployees = employees.filter(emp => 
    emp.name.toLowerCase().includes(searchTerm.toLowerCase()) ||
    emp.department.toLowerCase().includes(searchTerm.toLowerCase())
  );

  return (
    <div className="bg-white rounded-xl shadow-sm border border-gray-200 overflow-hidden">
      <div className="p-6 border-b border-gray-200 flex flex-col md:flex-row md:items-center justify-between gap-4">
        <div>
          <h3 className="text-xl font-bold text-gray-800">Personel Performans Yönetimi</h3>
          <p className="text-sm text-gray-500 mt-1">
            {isManagerOrHR ? 'Çalışanların performans puanlarını görüntüleyin ve güncelleyin' : 'Şirket çalışanlarının performans puanları'}
          </p>
        </div>
        
        <div>
          <input
            type="text"
            value={searchTerm}
            onChange={(e) => setSearchTerm(e.target.value)}
            placeholder="İsim veya departman ara..."
            className="px-4 py-2 border border-gray-300 rounded-lg text-sm outline-none w-full md:w-64"
          />
        </div>
      </div>

      <div className="overflow-x-auto">
        <table className="w-full text-left border-collapse">
          <thead>
            <tr className="bg-gray-50 border-b border-gray-200 text-xs font-semibold text-gray-500 uppercase tracking-wider">
              <th className="py-3 px-6">Çalışan</th>
              <th className="py-3 px-6">Departman / Rol</th>
              <th className="py-3 px-6">Mevcut Performans</th>
              <th className="py-3 px-6 text-right">Performans İşlemi</th>
            </tr>
          </thead>
          <tbody className="divide-y divide-gray-200 text-sm">
            {filteredEmployees.length > 0 ? (
              filteredEmployees.map((emp) => {
                const isSelf = emp.email === currentUser?.email;
                const canEdit = isManagerOrHR && !isSelf && !(isHR && emp.role !== 'Personel');

                return (
                  <tr key={emp.id} className="hover:bg-gray-50/50 transition-colors">
                    <td className="py-4 px-6 font-medium text-gray-900">
                      {emp.name}
                      {isSelf && <span className="ml-2 text-xs text-indigo-600 font-normal">(Siz)</span>}
                      <div className="text-xs text-gray-400 font-normal">{emp.email}</div>
                    </td>
                    <td className="py-4 px-6">
                      <span className="text-gray-800 font-medium">{emp.department}</span>
                      <div className="text-xs text-gray-400">{emp.role}</div>
                    </td>
                    <td className="py-4 px-6">
                      <div className="flex items-center space-x-3">
                        <div className="w-24 bg-gray-200 rounded-full h-2.5 overflow-hidden">
                          <div 
                            className={`h-full rounded-full ${
                              emp.performance >= 80 ? 'bg-green-500' :
                              emp.performance >= 50 ? 'bg-indigo-600' : 'bg-orange-500'
                            }`}
                            style={{ width: `${emp.performance}%` }}
                          ></div>
                        </div>
                        <span className="text-xs font-bold text-gray-700">%{emp.performance}</span>
                      </div>
                    </td>
                    <td className="py-4 px-6 text-right">
                      {canEdit ? (
                        <div className="flex items-center justify-end space-x-2">
                          <input
                            type="number"
                            min="0"
                            max="100"
                            value={emp.performance}
                            onChange={(e) => handleScoreChange(emp.id, e.target.value)}
                            className="w-20 px-3 py-1 border border-indigo-500 rounded-lg text-sm text-center font-semibold bg-white outline-none focus:ring-2 focus:ring-indigo-500"
                          />
                          <span className="text-xs text-gray-400">%</span>
                        </div>
                      ) : (
                        <span className="inline-block px-3 py-1 bg-gray-100 text-gray-500 rounded-full text-xs font-medium">
                          {isSelf ? 'Kendi Puanınız 🔒' : 'Yetkiniz Yok 🔒'}
                        </span>
                      )}
                    </td>
                  </tr>
                );
              })
            ) : (
              <tr>
                <td colSpan="4" className="py-8 text-center text-gray-500 text-sm">
                  Personel bulunamadı.
                </td>
              </tr>
            )}
          </tbody>
        </table>
      </div>
    </div>
  );
}