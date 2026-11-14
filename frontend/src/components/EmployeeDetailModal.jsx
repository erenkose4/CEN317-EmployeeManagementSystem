import React, { useState, useEffect } from 'react';

export default function EmployeeDetailModal({ employee, onClose, currentUser, onUpdateEmployee }) {
  const [performance, setPerformance] = useState(80);

  useEffect(() => {
    if (employee) {
      setPerformance(employee.performance);
    }
  }, [employee]);

  if (!employee) return null;

  const isManagerOrHR = currentUser?.role === 'Yönetici' || currentUser?.role === 'İnsan Kaynakları';

  const handleSave = (e) => {
    e.preventDefault();
    const updated = { ...employee, performance: Number(performance) };
    onUpdateEmployee(updated);
    onClose();
  };

  return (
    <div className="fixed inset-0 bg-black/50 flex items-center justify-center p-4 z-50">
      <div className="bg-white rounded-xl shadow-lg max-w-md w-full p-6 border border-gray-200">
        <div className="flex justify-between items-center mb-4 border-b pb-3">
          <h3 className="text-lg font-bold text-gray-800">Personel Detay Kartı</h3>
          <button onClick={onClose} className="text-gray-400 hover:text-gray-600 font-bold text-lg cursor-pointer">
            ✕
          </button>
        </div>

        <form onSubmit={handleSave} className="space-y-4 text-sm">
          <div className="bg-indigo-50 p-4 rounded-xl flex items-center space-x-4">
            <div className="w-12 h-12 bg-indigo-600 text-white rounded-full flex items-center justify-center font-bold text-lg">
              {employee.name.charAt(0)}
            </div>
            <div>
              <h4 className="font-bold text-gray-900 text-base">{employee.name}</h4>
              <p className="text-gray-500 text-xs">{employee.email}</p>
            </div>
          </div>

          <div className="grid grid-cols-2 gap-4 bg-gray-50 p-4 rounded-xl border border-gray-200">
            <div>
              <span className="text-gray-400 block text-xs">Departman</span>
              <span className="font-semibold text-gray-800">{employee.department}</span>
            </div>
            <div>
              <span className="text-gray-400 block text-xs">Rol</span>
              <span className="font-semibold text-gray-800">{employee.role}</span>
            </div>
            <div>
              <span className="text-gray-400 block text-xs">Kalan İzin</span>
              <span className="font-semibold text-gray-800">{employee.leaveBalance} gün</span>
            </div>
            <div>
              <span className="text-gray-400 block text-xs mb-1">Performans (%)</span>
              {isManagerOrHR ? (
                <input
                  type="number"
                  min="0"
                  max="100"
                  value={performance}
                  onChange={(e) => setPerformance(e.target.value)}
                  className="w-full px-3 py-1 border border-indigo-500 rounded-lg text-sm outline-none bg-white font-semibold text-gray-800 focus:ring-2 focus:ring-indigo-500"
                />
              ) : (
                <span className="font-semibold text-gray-800">%{employee.performance}</span>
              )}
            </div>
          </div>

          <div className="flex justify-end space-x-3 pt-4 border-t mt-6">
            <button
              type="button"
              onClick={onClose}
              className="px-4 py-2 text-sm bg-gray-200 hover:bg-gray-300 text-gray-700 font-medium rounded-lg cursor-pointer"
            >
              Kapat
            </button>
            {isManagerOrHR && (
              <button
                type="submit"
                className="px-4 py-2 text-sm bg-indigo-600 hover:bg-indigo-700 text-white font-medium rounded-lg cursor-pointer"
              >
                Değişiklikleri Kaydet
              </button>
            )}
          </div>
        </form>
      </div>
    </div>
  );
}