import { useEffect, useMemo, useState } from 'react';
import { useLocation, useSearchParams } from 'react-router-dom';
import { get } from '../api';
import { LEAVE_TYPES, leaveStatusMeta, leaveToday, leaveTypeLabel } from '../leave';
import { canRequestLeave } from '../permissions';

export default function LeaveRequest({
  currentUser,
  requests,
  onCreate,
  onSubmit,
  onCancel,
  onDecision,
  loading,
}) {
  const { hash } = useLocation();
  const [searchParams, setSearchParams] = useSearchParams();
  const [startDate, setStartDate] = useState('');
  const [endDate, setEndDate] = useState('');
  const [leaveType, setLeaveType] = useState('ANNUAL');
  const [reason, setReason] = useState('');
  const [holidays, setHolidays] = useState([]);
  const [myGrants, setMyGrants] = useState([]);
  const [statusFilter, setStatusFilter] = useState('ALL');
  const [searchQuery, setSearchQuery] = useState('');
  const [rejectModal, setRejectModal] = useState(null);
  const [rejectReason, setRejectReason] = useState('');
  const [rejectError, setRejectError] = useState('');

  const roles = currentUser?.roles?.map((role) => role.name) || [];
  const isAdmin = roles.includes('SYSTEM_ADMIN');
  const isHR = roles.includes('HR');
  const isManager =
    roles.includes('DEPARTMENT_MANAGER') && currentUser.department?.manager_id === currentUser.id;
  const canFilter = isAdmin || isHR || isManager;
  const canRequest = canRequestLeave(roles);
  // Approvers who can also request leave see their own requests and their staff's in separate tabs.
  const showTabs = canFilter && canRequest;
  const scope = !canRequest ? 'all' : !canFilter || searchParams.get('scope') === 'mine' ? 'mine' : 'team';
  const showPersonnelSearch = scope !== 'mine';
  const teamTitle = isHR || isAdmin ? 'Personel İzin Talepleri' : 'Ekibimin İzin Talepleri';
  const today = leaveToday();

  const canDecide = (request) => {
    if (request.employee_id === currentUser.id) return null;
    if (
      request.status === 'PENDING_MANAGER_APPROVAL' &&
      (isAdmin || (isManager && request.department_id === currentUser.department.id))
    ) {
      return 'manager';
    }
    if (request.status === 'PENDING_HR_APPROVAL' && (isHR || isAdmin)) return 'hr';
    return null;
  };

  const selectScope = (nextScope) => {
    setSearchParams(nextScope === 'mine' ? { scope: 'mine' } : {}, { replace: true });
    setSearchQuery('');
  };

  useEffect(() => {
    const year = leaveToday().slice(0, 4);
    get(`/holidays/me?start_date=${year}-01-01&end_date=${year}-12-31`)
      .then(setHolidays)
      .catch(() => setHolidays([]));
    get('/leave-grants/my')
      .then(setMyGrants)
      .catch(() => setMyGrants([]));
  }, []);

  useEffect(() => {
    if (hash !== '#new-leave-request' && hash !== '#leave-requests') return;
    const heading = document.getElementById(hash.slice(1));
    heading?.focus({ preventScroll: true });
    heading?.scrollIntoView({ block: 'start' });
  }, [hash, canRequest]);

  const ownRequests = useMemo(
    () => requests.filter((request) => request.employee_id === currentUser.id),
    [requests, currentUser.id],
  );
  const teamRequests = useMemo(
    () => requests.filter((request) => request.employee_id !== currentUser.id),
    [requests, currentUser.id],
  );
  const scopedRequests = scope === 'mine' ? ownRequests : scope === 'team' ? teamRequests : requests;
  const actionableCount = teamRequests.filter((request) => canDecide(request)).length;
  const filteredRequests = useMemo(
    () =>
      scopedRequests.filter((req) => {
        if (statusFilter === 'PENDING') {
          if (!['PENDING_MANAGER_APPROVAL', 'PENDING_HR_APPROVAL'].includes(req.status)) {
            return false;
          }
        } else if (statusFilter !== 'ALL' && req.status !== statusFilter) {
          return false;
        }
        if (showPersonnelSearch && searchQuery.trim()) {
          const term = searchQuery.toLowerCase();
          if (!(req.employee_name || '').toLowerCase().includes(term)) return false;
        }
        return true;
      }),
    [scopedRequests, statusFilter, showPersonnelSearch, searchQuery],
  );

  const createRequest = async (event) => {
    event.preventDefault();
    const success = await onCreate({
      leave_type: leaveType,
      start_date: startDate,
      end_date: endDate,
      reason,
    });
    if (!success) return;
    setStartDate('');
    setEndDate('');
    setReason('');
  };

  const openRejectModal = (request, stage) => {
    setRejectModal({ id: request.id, employeeName: request.employee_name, stage });
    setRejectReason('');
    setRejectError('');
  };

  const confirmReject = async (event) => {
    event.preventDefault();
    if (!rejectReason.trim()) {
      setRejectError('Ret kararı için gerekçe yazmak zorunludur.');
      return;
    }
    const ok = await onDecision(rejectModal.id, 'REJECT', rejectModal.stage, rejectReason.trim());
    if (ok) {
      setRejectModal(null);
      setRejectReason('');
      setRejectError('');
    }
  };

  return (
    <div className="space-y-6">
      {canRequest && (
        <section className="bg-white p-6 rounded-xl shadow-sm border border-gray-200">
          <div className="flex flex-wrap items-center justify-between gap-2 mb-4">
            <h2 id="new-leave-request" tabIndex={-1} className="scroll-mt-24 text-xl font-bold text-gray-800">
              Yeni İzin Talebi Oluştur
            </h2>
            <span className="text-xs font-semibold text-indigo-700 bg-indigo-50 px-3 py-1 rounded-full">
              Mevcut Yıllık İzin Bakiyeniz: {currentUser?.annual_leave_balance ?? 0} gün
            </span>
          </div>
          <form onSubmit={createRequest} className="space-y-4">
            <div className="grid grid-cols-1 md:grid-cols-3 gap-4">
              <label className="text-sm font-medium text-gray-700">
                İzin Türü
                <select
                  value={leaveType}
                  onChange={(event) => setLeaveType(event.target.value)}
                  className="mt-1 w-full px-3 py-2 border border-gray-300 rounded-lg bg-white text-sm outline-none"
                >
                  {LEAVE_TYPES.map(([value, label]) => (
                    <option key={value} value={value}>
                      {label}
                    </option>
                  ))}
                </select>
              </label>
              <label className="text-sm font-medium text-gray-700">
                Başlangıç Tarihi
                <input
                  type="date"
                  required
                  min={today}
                  value={startDate}
                  onChange={(event) => setStartDate(event.target.value)}
                  className="mt-1 w-full px-3 py-2 border border-gray-300 rounded-lg text-sm outline-none"
                />
              </label>
              <label className="text-sm font-medium text-gray-700">
                Bitiş Tarihi
                <input
                  type="date"
                  required
                  min={startDate || today}
                  value={endDate}
                  onChange={(event) => setEndDate(event.target.value)}
                  className="mt-1 w-full px-3 py-2 border border-gray-300 rounded-lg text-sm outline-none"
                />
              </label>
            </div>
            <label className="block text-sm font-medium text-gray-700">
              İzin Nedeni
              <textarea
                maxLength={500}
                value={reason}
                placeholder="Açıklama giriniz..."
                onChange={(event) => setReason(event.target.value)}
                className="mt-1 w-full px-3 py-2 border border-gray-300 rounded-lg text-sm outline-none"
                rows="2"
              />
            </label>
            <button
              disabled={loading}
              className="bg-indigo-600 hover:bg-indigo-700 disabled:opacity-60 text-white font-medium text-sm px-6 py-2.5 rounded-lg transition-colors cursor-pointer"
            >
              Talebi Oluştur ve Gönder
            </button>
          </form>
        </section>
      )}

      {(holidays.length > 0 || myGrants.length > 0) && (
        <div className="grid grid-cols-1 md:grid-cols-2 gap-4">
          {holidays.length > 0 && (
            <div className="bg-white p-4 rounded-xl border border-gray-200 text-xs">
              <h3 className="font-bold text-gray-800 mb-2">📅 Bu Yılki Şirket Tatilleri</h3>
              <div className="flex flex-wrap gap-2">
                {holidays.map((h) => (
                  <span key={h.day} className="px-2.5 py-1 bg-indigo-50 text-indigo-700 rounded-full">
                    {h.day} · {h.name}
                  </span>
                ))}
              </div>
            </div>
          )}
          {canRequest && myGrants.length > 0 && (
            <div className="bg-white p-4 rounded-xl border border-gray-200 text-xs">
              <h3 className="font-bold text-gray-800 mb-2">🎁 Yıllık İzin Hak Edişlerim</h3>
              <div className="space-y-1">
                {myGrants.map((g) => (
                  <div key={g.id} className="flex justify-between text-gray-700">
                    <span>
                      {g.grant_year} · {g.reason}
                    </span>
                    <span className="font-semibold text-green-700">+{g.days} gün</span>
                  </div>
                ))}
              </div>
            </div>
          )}
        </div>
      )}

      <section className="bg-white rounded-xl shadow-sm border border-gray-200 overflow-hidden">
        {showTabs && (
          <div role="tablist" aria-label="İzin talebi görünümü" className="flex gap-1 px-6 pt-4 border-b border-gray-200">
            {[
              ['team', teamTitle, teamRequests.length],
              ['mine', 'Taleplerim', ownRequests.length],
            ].map(([value, label, count]) => (
              <button
                key={value}
                type="button"
                role="tab"
                aria-selected={scope === value}
                onClick={() => selectScope(value)}
                className={`-mb-px flex items-center gap-2 px-4 py-2.5 text-sm font-semibold border-b-2 cursor-pointer transition-colors ${
                  scope === value
                    ? 'border-indigo-600 text-indigo-700'
                    : 'border-transparent text-gray-500 hover:text-gray-700'
                }`}
              >
                {label}
                <span className="rounded-full bg-gray-100 px-2 py-0.5 text-xs font-medium text-gray-600">{count}</span>
                {value === 'team' && actionableCount > 0 && (
                  <span className="rounded-full bg-amber-100 px-2 py-0.5 text-xs font-medium text-amber-800">
                    {actionableCount} onay bekliyor
                  </span>
                )}
              </button>
            ))}
          </div>
        )}
        <div className="p-6 border-b border-gray-200 flex flex-col md:flex-row md:items-center justify-between gap-3">
          <div>
            <h2 id="leave-requests" tabIndex={-1} className="scroll-mt-24 text-lg font-bold text-gray-800">
              {scope === 'mine' ? 'İzin Taleplerim' : scope === 'team' ? teamTitle : 'İzin Talepleri Listesi'}
            </h2>
            <p className="text-xs text-gray-500 mt-0.5">
              İki aşamalı onay süreci (Departman Yöneticisi → İnsan Kaynakları)
            </p>
          </div>
          <div className="flex flex-wrap items-center gap-2">
            <select
              aria-label="Durum filtresi"
              value={statusFilter}
              onChange={(e) => setStatusFilter(e.target.value)}
              className="px-3 py-2 border border-gray-300 rounded-lg text-sm bg-white outline-none"
            >
              <option value="ALL">Tüm Durumlar ({scopedRequests.length})</option>
              <option value="PENDING">Onay Bekleyenler</option>
              <option value="APPROVED">Onaylandı</option>
              <option value="REJECTED">Reddedildi</option>
              <option value="CANCELLED">İptal Edildi</option>
            </select>
            {showPersonnelSearch && (
              <input
                type="text"
                value={searchQuery}
                onChange={(e) => setSearchQuery(e.target.value)}
                placeholder="Çalışan adı ara..."
                className="px-3 py-2 border border-gray-300 rounded-lg text-sm outline-none w-48"
              />
            )}
          </div>
        </div>
        <div className="overflow-x-auto">
          <table className="w-full text-left text-sm border-collapse">
            <thead className="bg-gray-50 border-b border-gray-200 text-xs font-semibold uppercase text-gray-500">
              <tr>
                {scope !== 'mine' && <th className="py-3 px-5">Talep Eden</th>}
                <th className="py-3 px-5">Tür & Süre</th>
                <th className="py-3 px-5">Tarihler</th>
                <th className="py-3 px-5">Durum & Not</th>
                <th className="py-3 px-5 text-right">İşlem</th>
              </tr>
            </thead>
            <tbody className="divide-y divide-gray-200">
              {filteredRequests.map((request) => {
                const isOwn = request.employee_id === currentUser.id;
                const stage = canDecide(request);
                const canSubmit = canRequest && isOwn && request.status === 'DRAFT';
                const canCancel =
                  isOwn &&
                  (['DRAFT', 'PENDING_MANAGER_APPROVAL', 'PENDING_HR_APPROVAL'].includes(
                    request.status,
                  ) ||
                    (request.status === 'APPROVED' && request.start_date > today));
                const badge = leaveStatusMeta(request.status);
                const reviewNote = request.hr_comment || request.manager_comment;

                return (
                  <tr key={request.id} className="hover:bg-gray-50/50">
                    {scope !== 'mine' && (
                      <td className="py-4 px-5 font-medium text-gray-900">
                        {request.employee_name}
                        {isOwn && (
                          <span className="ml-2 text-xs text-indigo-600 font-normal">(Siz)</span>
                        )}
                      </td>
                    )}
                    <td className="py-4 px-5">
                      <span className="font-semibold text-gray-800">
                        {leaveTypeLabel(request.leave_type)}
                      </span>
                      <div className="text-xs text-gray-400">{request.total_days} iş günü</div>
                    </td>
                    <td className="py-4 px-5 text-gray-700">
                      {request.start_date} – {request.end_date}
                      {request.reason && (
                        <div className="text-xs text-gray-400 truncate max-w-xs">
                          {request.reason}
                        </div>
                      )}
                    </td>
                    <td className="py-4 px-5">
                      <span
                        className={`inline-block px-2.5 py-1 rounded-full text-xs font-semibold ${badge.cls}`}
                      >
                        {badge.label}
                      </span>
                      {reviewNote && (
                        <div className="text-xs text-red-600 mt-1">Gerekçe: {reviewNote}</div>
                      )}
                    </td>
                    <td className="py-4 px-5 text-right space-x-2 whitespace-nowrap">
                      {canSubmit && (
                        <button
                          disabled={loading}
                          onClick={() => onSubmit(request.id)}
                          className="bg-indigo-600 hover:bg-indigo-700 text-white text-xs px-3 py-1.5 rounded-lg cursor-pointer"
                        >
                          Gönder
                        </button>
                      )}
                      {stage && (
                        <>
                          <button
                            disabled={loading}
                            onClick={() => onDecision(request.id, 'APPROVE', stage, null)}
                            className="bg-green-600 hover:bg-green-700 text-white text-xs px-3 py-1.5 rounded-lg cursor-pointer"
                          >
                            Onayla
                          </button>
                          <button
                            disabled={loading}
                            onClick={() => openRejectModal(request, stage)}
                            className="bg-red-600 hover:bg-red-700 text-white text-xs px-3 py-1.5 rounded-lg cursor-pointer"
                          >
                            Reddet
                          </button>
                        </>
                      )}
                      {isOwn &&
                        (isManager || isHR) &&
                        ['PENDING_MANAGER_APPROVAL', 'PENDING_HR_APPROVAL'].includes(
                          request.status,
                        ) && (
                          <span className="text-xs text-gray-400 italic mr-2">
                            Kendi talebiniz 🔒
                          </span>
                        )}
                      {canCancel && (
                        <button
                          disabled={loading}
                          onClick={() => onCancel(request.id)}
                          className="bg-gray-100 hover:bg-gray-200 text-gray-700 text-xs px-3 py-1.5 rounded-lg cursor-pointer"
                        >
                          İptal Et
                        </button>
                      )}
                    </td>
                  </tr>
                );
              })}
              {filteredRequests.length === 0 && (
                <tr>
                  <td colSpan={scope === 'mine' ? 4 : 5} className="py-10 text-center text-gray-500">
                    {scope === 'mine' && scopedRequests.length === 0
                      ? 'Henüz bir izin talebiniz yok.'
                      : 'Gösterilecek izin talebi bulunamadı.'}
                  </td>
                </tr>
              )}
            </tbody>
          </table>
        </div>
      </section>

      {rejectModal && (
        <div className="fixed inset-0 z-50 bg-black/50 p-4 flex items-center justify-center">
          <form
            onSubmit={confirmReject}
            className="bg-white rounded-xl shadow-lg max-w-md w-full p-6 space-y-4 border border-gray-200"
          >
            <div className="flex justify-between items-center border-b pb-3">
              <h3 className="text-lg font-bold text-gray-800">İzin Talebini Reddet</h3>
              <button
                type="button"
                onClick={() => setRejectModal(null)}
                className="text-xl text-gray-400 hover:text-gray-600 cursor-pointer"
              >
                ×
              </button>
            </div>
            <p className="text-sm text-gray-600">
              <strong>{rejectModal.employeeName}</strong> adlı çalışanın izin talebi için ret
              gerekçenizi yazın:
            </p>
            {rejectError && (
              <p role="alert" className="text-xs text-red-700 bg-red-50 p-2.5 rounded-lg">
                {rejectError}
              </p>
            )}
            <textarea
              required
              rows="3"
              maxLength={500}
              value={rejectReason}
              onChange={(e) => setRejectReason(e.target.value)}
              placeholder="Örn: İlgili tarihlerde proje teslim yoğunluğu nedeniyle izin uygun değildir."
              className="w-full px-3 py-2 border border-gray-300 rounded-lg text-sm outline-none focus:ring-2 focus:ring-red-500"
            />
            <div className="flex justify-end gap-2 pt-2 border-t">
              <button
                type="button"
                onClick={() => setRejectModal(null)}
                className="px-4 py-2 text-sm bg-gray-100 hover:bg-gray-200 rounded-lg cursor-pointer"
              >
                Vazgeç
              </button>
              <button
                disabled={loading}
                type="submit"
                className="px-4 py-2 text-sm bg-red-600 hover:bg-red-700 text-white font-semibold rounded-lg cursor-pointer"
              >
                Talebi Reddet
              </button>
            </div>
          </form>
        </div>
      )}
    </div>
  );
}
