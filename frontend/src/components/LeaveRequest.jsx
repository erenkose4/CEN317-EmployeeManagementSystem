import { useState } from 'react';

const leaveTypes = [
  ['ANNUAL', 'Yıllık izin'],
  ['SICK', 'Hastalık izni'],
  ['UNPAID', 'Ücretsiz izin'],
  ['EXCUSE', 'Mazeret izni'],
];
const statuses = {
  DRAFT: 'Taslak', PENDING_MANAGER_APPROVAL: 'Yönetici onayı bekliyor',
  PENDING_HR_APPROVAL: 'İK onayı bekliyor', APPROVED: 'Onaylandı',
  REJECTED: 'Reddedildi', CANCELLED: 'İptal edildi',
};

function localDate() {
  const now = new Date();
  return `${now.getFullYear()}-${String(now.getMonth() + 1).padStart(2, '0')}-${String(now.getDate()).padStart(2, '0')}`;
}

export default function LeaveRequest({ currentUser, requests, onCreate, onSubmit, onDecision, loading }) {
  const [startDate, setStartDate] = useState('');
  const [endDate, setEndDate] = useState('');
  const [leaveType, setLeaveType] = useState('ANNUAL');
  const [reason, setReason] = useState('');
  const roles = currentUser?.roles?.map((role) => role.name) || [];
  const isManager = roles.includes('DEPARTMENT_MANAGER') && !roles.includes('HR') && !roles.includes('SYSTEM_ADMIN');
  const isHR = roles.includes('HR');
  const canRequest = roles.includes('EMPLOYEE');

  const createRequest = async (event) => {
    event.preventDefault();
    const success = await onCreate({ leave_type: leaveType, start_date: startDate, end_date: endDate, reason });
    if (!success) return;
    setStartDate('');
    setEndDate('');
    setReason('');
  };

  return (
    <div className="space-y-6">
      {canRequest && (
        <section className="bg-white p-6 rounded-xl shadow-sm border border-gray-200">
          <h2 className="text-xl font-bold text-gray-800 mb-4">Yeni izin talebi</h2>
          <form onSubmit={createRequest} className="space-y-4">
            <div className="grid grid-cols-1 md:grid-cols-3 gap-4">
              <label className="text-sm font-medium text-gray-700">İzin türü
                <select value={leaveType} onChange={(event) => setLeaveType(event.target.value)} className="mt-1 w-full px-3 py-2 border rounded-lg bg-white">
                  {leaveTypes.map(([value, label]) => <option key={value} value={value}>{label}</option>)}
                </select>
              </label>
              <label className="text-sm font-medium text-gray-700">Başlangıç
                <input type="date" required min={localDate()} value={startDate} onChange={(event) => setStartDate(event.target.value)} className="mt-1 w-full px-3 py-2 border rounded-lg" />
              </label>
              <label className="text-sm font-medium text-gray-700">Bitiş
                <input type="date" required min={startDate || localDate()} value={endDate} onChange={(event) => setEndDate(event.target.value)} className="mt-1 w-full px-3 py-2 border rounded-lg" />
              </label>
            </div>
            <label className="block text-sm font-medium text-gray-700">Açıklama
              <textarea maxLength={500} value={reason} onChange={(event) => setReason(event.target.value)} className="mt-1 w-full px-3 py-2 border rounded-lg" rows="2" />
            </label>
            <button disabled={loading} className="bg-indigo-600 hover:bg-indigo-700 disabled:opacity-60 text-white px-5 py-2 rounded-lg">
              Talep oluştur ve gönder
            </button>
          </form>
        </section>
      )}

      <section className="bg-white rounded-xl shadow-sm border border-gray-200 overflow-hidden">
        <div className="p-6 border-b"><h2 className="text-xl font-bold text-gray-800">İzin talepleri</h2></div>
        <div className="overflow-x-auto">
          <table className="w-full text-left text-sm">
            <thead className="bg-gray-50 text-xs uppercase text-gray-500"><tr>
              <th className="py-3 px-5">Çalışan</th><th className="py-3 px-5">Tür / gün</th><th className="py-3 px-5">Tarihler</th><th className="py-3 px-5">Durum</th><th className="py-3 px-5 text-right">İşlem</th>
            </tr></thead>
            <tbody className="divide-y">
              {requests.map((request) => {
                const managerCanApprove = isManager && request.status === 'PENDING_MANAGER_APPROVAL';
                const hrCanApprove = isHR && request.status === 'PENDING_HR_APPROVAL';
                const canSubmit = request.employee_id === currentUser.id && request.status === 'DRAFT';
                return <tr key={request.id}>
                  <td className="py-4 px-5 font-medium">{request.employee_name}{request.employee_id === currentUser.id && <span className="ml-2 text-xs text-indigo-600">(Siz)</span>}</td>
                  <td className="py-4 px-5">{leaveTypes.find(([value]) => value === request.leave_type)?.[1] || request.leave_type}<div className="text-xs text-gray-400">{request.total_days} iş günü</div></td>
                  <td className="py-4 px-5">{request.start_date} – {request.end_date}</td>
                  <td className="py-4 px-5">{statuses[request.status] || request.status}</td>
                  <td className="py-4 px-5 text-right space-x-2">
                    {canSubmit && <button disabled={loading} onClick={() => onSubmit(request.id)} className="text-indigo-700 underline">Gönder</button>}
                    {(managerCanApprove || hrCanApprove) && <>
                      <button disabled={loading} onClick={() => onDecision(request.id, 'APPROVE', isManager ? 'manager' : 'hr')} className="bg-green-600 text-white px-3 py-1 rounded">Onayla</button>
                      <button disabled={loading} onClick={() => onDecision(request.id, 'REJECT', isManager ? 'manager' : 'hr')} className="bg-red-600 text-white px-3 py-1 rounded">Reddet</button>
                    </>}
                  </td>
                </tr>;
              })}
              {requests.length === 0 && <tr><td colSpan="5" className="py-10 text-center text-gray-500">Gösterilecek izin talebi yok.</td></tr>}
            </tbody>
          </table>
        </div>
      </section>
    </div>
  );
}
