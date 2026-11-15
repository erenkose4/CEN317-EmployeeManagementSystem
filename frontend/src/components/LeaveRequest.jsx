import React, { useState } from 'react';

export default function LeaveRequest({ currentUser, requests, setRequests, employees, setEmployees, addActivity }) {
  const [startDate, setStartDate] = useState('');
  const [endDate, setEndDate] = useState('');
  const [leaveType, setLeaveType] = useState('Yıllık İzin');
  const [reason, setReason] = useState('');

  const today = new Date().toISOString().split('T')[0];
  const isManagerOrHR = currentUser?.role === 'Yönetici' || currentUser?.role === 'İnsan Kaynakları';

  const handleSubmit = (e) => {
    e.preventDefault();
    if (!startDate || !endDate || !reason) return;

    if (startDate < today) {
      alert('Geçmiş bir tarihe izin talebi oluşturamazsınız!');
      return;
    }

    if (endDate < startDate) {
      alert('Bitiş tarihi başlangıç tarihinden önce olamaz!');
      return;
    }

    const start = new Date(startDate);
    const end = new Date(endDate);
    const diffTime = Math.abs(end - start);
    const diffDays = Math.ceil(diffTime / (1000 * 60 * 60 * 24)) + 1;

    const newRequest = {
      id: Date.now(),
      applicantName: currentUser?.name || 'Anonim',
      startDate,
      endDate,
      leaveType,
      daysCount: diffDays,
      reason,
      status: 'Beklemede',
    };

    setRequests([newRequest, ...requests]);
    if (addActivity) {
      addActivity(`${currentUser?.name} yeni bir ${leaveType} talebi oluşturdu (${diffDays} gün).`);
    }
    setStartDate('');
    setEndDate('');
    setReason('');
  };

  const handleStatusChange = (id, newStatus) => {
    const targetRequest = requests.find(r => r.id === id);
    if (!targetRequest) return;

    if (newStatus === 'Onaylandı') {
      setEmployees(employees.map(emp => {
        if (emp.name === targetRequest.applicantName) {
          return { ...emp, leaveBalance: Math.max(0, emp.leaveBalance - targetRequest.daysCount) };
        }
        return emp;
      }));
    }

    setRequests(requests.map(req => req.id === id ? { ...req, status: newStatus } : req));
    if (addActivity) {
      addActivity(`${targetRequest.applicantName} kişisinin izin talebi ${newStatus.toLowerCase()} ($currentUser?.name tarafından).`);
    }
  };

  return (
    <div className="space-y-6">
      <div className="bg-white p-6 rounded-xl shadow-sm border border-gray-200">
        <h3 className="text-xl font-bold text-gray-800 mb-4">Yeni İzin Talebi Oluştur</h3>
        <form onSubmit={handleSubmit} className="space-y-4">
          <div className="grid grid-cols-1 md:grid-cols-3 gap-4">
            <div>
              <label className="block text-sm font-medium text-gray-700 mb-1">İzin Türü</label>
              <select
                value={leaveType}
                onChange={(e) => setLeaveType(e.target.value)}
                className="w-full px-3 py-2 border border-gray-300 rounded-lg outline-none bg-white text-sm"
              >
                <option value="Yıllık İzin">Yıllık İzin</option>
                <option value="Mazeret İzni">Mazeret İzni</option>
                <option value="Hastalık İzni">Hastalık İzni</option>
              </select>
            </div>
            <div>
              <label className="block text-sm font-medium text-gray-700 mb-1">Başlangıç Tarihi</label>
              <input
                type="date"
                required
                min={today}
                value={startDate}
                onChange={(e) => setStartDate(e.target.value)}
                className="w-full px-4 py-2 border border-gray-300 rounded-lg outline-none text-sm"
              />
            </div>
            <div>
              <label className="block text-sm font-medium text-gray-700 mb-1">Bitiş Tarihi</label>
              <input
                type="date"
                required
                min={startDate || today}
                value={endDate}
                onChange={(e) => setEndDate(e.target.value)}
                className="w-full px-4 py-2 border border-gray-300 rounded-lg outline-none text-sm"
              />
            </div>
          </div>
          <div>
            <label className="block text-sm font-medium text-gray-700 mb-1">İzin Nedeni</label>
            <textarea
              required
              rows="3"
              value={reason}
              onChange={(e) => setReason(e.target.value)}
              placeholder="Açıklama giriniz..."
              className="w-full px-4 py-2 border border-gray-300 rounded-lg outline-none text-sm"
            ></textarea>
          </div>
          <button
            type="submit"
            className="bg-indigo-600 hover:bg-indigo-700 text-white font-medium px-6 py-2 rounded-lg transition-colors cursor-pointer text-sm"
          >
            Talebi Gönder
          </button>
        </form>
      </div>

      <div className="bg-white rounded-xl shadow-sm border border-gray-200 overflow-hidden">
        <div className="p-6 border-b border-gray-200">
          <h3 className="text-lg font-bold text-gray-800">İzin Talepleri Listesi</h3>
        </div>
        <table className="w-full text-left border-collapse">
          <thead>
            <tr className="bg-gray-50 border-b border-gray-200 text-xs font-semibold text-gray-500 uppercase">
              <th className="py-3 px-6">Talep Eden</th>
              <th className="py-3 px-6">Tür & Süre</th>
              <th className="py-3 px-6">Tarihler</th>
              <th className="py-3 px-6">Durum</th>
              {isManagerOrHR && <th className="py-3 px-6 text-right">İşlem</th>}
            </tr>
          </thead>
          <tbody className="divide-y divide-gray-200 text-sm">
            {requests.map((req) => {
              const isOwnRequest = req.applicantName === currentUser?.name;

              return (
                <tr key={req.id}>
                  <td className="py-4 px-6 font-medium text-gray-800">
                    {req.applicantName}
                    {isOwnRequest && <span className="ml-2 text-xs text-indigo-600 font-normal">(Siz)</span>}
                  </td>
                  <td className="py-4 px-6">
                    <span className="font-semibold">{req.leaveType}</span>
                    <div className="text-xs text-gray-400">{req.daysCount} gün</div>
                  </td>
                  <td className="py-4 px-6">{req.startDate} - {req.endDate}</td>
                  <td className="py-4 px-6">
                    <span className={`px-2.5 py-1 rounded-full text-xs font-semibold ${
                      req.status === 'Onaylandı' ? 'bg-green-100 text-green-800' :
                      req.status === 'Reddedildi' ? 'bg-red-100 text-red-800' :
                      'bg-yellow-100 text-yellow-800'
                    }`}>
                      {req.status}
                    </span>
                  </td>
                  {isManagerOrHR && (
                    <td className="py-4 px-6 text-right space-x-2">
                      {req.status === 'Beklemede' && (
                        isOwnRequest ? (
                          <span className="text-xs text-gray-400 italic">Kendi talebiniz onaylanamaz</span>
                        ) : (
                          <>
                            <button
                              onClick={() => handleStatusChange(req.id, 'Onaylandı')}
                              className="bg-green-600 hover:bg-green-700 text-white text-xs px-3 py-1 rounded transition-colors cursor-pointer"
                            >
                              Onayla
                            </button>
                            <button
                              onClick={() => handleStatusChange(req.id, 'Reddedildi')}
                              className="bg-red-600 hover:bg-red-700 text-white text-xs px-3 py-1 rounded transition-colors cursor-pointer"
                            >
                              Reddet
                            </button>
                          </>
                        )
                      )}
                    </td>
                  )}
                </tr>
              );
            })}
          </tbody>
        </table>
      </div>
    </div>
  );
}