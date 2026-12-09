import { Link } from 'react-router-dom';
import { leaveStatusMeta, leaveToday, leaveTypeLabel } from '../leave';

const dateFormatter = new Intl.DateTimeFormat('tr-TR', { dateStyle: 'medium', timeZone: 'UTC' });

function dateRange(start, end) {
  const formattedStart = dateFormatter.format(new Date(start));
  return start === end ? formattedStart : `${formattedStart} – ${dateFormatter.format(new Date(end))}`;
}

export default function EmployeeLeaveOverview({ requests, holidays }) {
  const today = leaveToday();
  const recentRequests = [...requests].sort((a, b) => b.id - a.id).slice(0, 3);
  const upcomingDates = [
    ...requests.filter((request) => request.status === 'APPROVED' && request.start_date >= today)
      .map((request) => ({
        key: `leave-${request.id}`,
        title: leaveTypeLabel(request.leave_type),
        start: request.start_date,
        end: request.end_date,
        label: 'Onaylı izin',
        badgeClass: 'bg-green-100 text-green-800',
      })),
    ...holidays.filter((holiday) => holiday.day >= today).map((holiday) => ({
      key: `holiday-${holiday.day}`,
      title: holiday.name,
      start: holiday.day,
      end: holiday.day,
      label: 'Şirket tatili',
      badgeClass: 'bg-indigo-50 text-indigo-700',
    })),
  ].sort((a, b) => a.start.localeCompare(b.start)).slice(0, 3);

  return (
    <div className="grid grid-cols-1 lg:grid-cols-2 gap-6">
      <section className="min-w-0 flex flex-col bg-white p-6 rounded-xl border border-gray-200 shadow-sm">
        <h3 className="text-lg font-bold text-gray-800">Son İzin Taleplerim</h3>
        {recentRequests.length > 0 ? (
          <ul className="mt-2 divide-y divide-gray-100">
            {recentRequests.map((request) => {
              const badge = leaveStatusMeta(request.status);
              return (
                <li key={request.id} className="flex flex-wrap items-center justify-between gap-x-4 gap-y-2 py-3">
                  <div>
                    <p className="text-sm font-semibold text-gray-800">{leaveTypeLabel(request.leave_type)}</p>
                    <p className="mt-1 text-sm text-gray-500">{dateRange(request.start_date, request.end_date)}</p>
                  </div>
                  <span className={`px-2.5 py-1 rounded-full text-xs font-semibold ${badge.cls}`}>
                    {badge.label}
                  </span>
                </li>
              );
            })}
          </ul>
        ) : (
          <p className="py-4 text-sm text-gray-500">Henüz bir izin talebiniz yok.</p>
        )}
        <Link to="/leave?scope=mine#leave-requests" className="mt-auto pt-3 self-start text-sm font-semibold text-indigo-700 hover:underline">
          Tüm taleplerimi gör
        </Link>
      </section>

      <section className="min-w-0 bg-white p-6 rounded-xl border border-gray-200 shadow-sm">
        <h3 className="text-lg font-bold text-gray-800">Yaklaşan Tarihler</h3>
        {upcomingDates.length > 0 ? (
          <ul className="mt-2 divide-y divide-gray-100">
            {upcomingDates.map(({ key, title, start, end, label, badgeClass }) => (
              <li key={key} className="flex flex-wrap items-center justify-between gap-x-4 gap-y-2 py-3">
                <div className="min-w-0">
                  <p className="text-sm font-semibold text-gray-800 wrap-break-word">{title}</p>
                  <p className="mt-1 text-sm text-gray-500">{dateRange(start, end)}</p>
                </div>
                <span className={`px-2.5 py-1 rounded-full text-xs font-semibold ${badgeClass}`}>
                  {label}
                </span>
              </li>
            ))}
          </ul>
        ) : (
          <p className="py-4 text-sm text-gray-500">Yaklaşan onaylı izin veya şirket tatili yok.</p>
        )}
      </section>
    </div>
  );
}
