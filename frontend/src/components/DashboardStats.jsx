import { useMemo } from 'react';
import {
  Area,
  AreaChart,
  Bar,
  BarChart,
  CartesianGrid,
  Cell,
  Legend,
  Pie,
  PieChart,
  ResponsiveContainer,
  Tooltip,
  XAxis,
  YAxis,
} from 'recharts';
import { PERFORMANCE_PERIODS } from '../performance';

const MONTH_NAMES = ['Oca', 'Şub', 'Mar', 'Nis', 'May', 'Haz', 'Tem', 'Ağu', 'Eyl', 'Eki', 'Kas', 'Ara'];
const PENDING_LEAVE_STATUSES = ['PENDING_MANAGER_APPROVAL', 'PENDING_HR_APPROVAL'];
const LEAVE_STATUS_GROUPS = [
  { name: 'Beklemede', statuses: PENDING_LEAVE_STATUSES, color: '#F59E0B' },
  { name: 'Onaylandı', statuses: ['APPROVED'], color: '#10B981' },
  { name: 'Reddedildi', statuses: ['REJECTED'], color: '#EF4444' },
];

function EmployeePerformanceChart({ history }) {
  const data = useMemo(
    () => [...history]
      .sort((a, b) => a.year - b.year || PERFORMANCE_PERIODS.indexOf(a.period) - PERFORMANCE_PERIODS.indexOf(b.period))
      .map(({ year, period, score }) => ({
        label: `${year} ${period === 'ANNUAL' ? 'Yıllık' : period}`,
        score,
      })),
    [history],
  );

  return (
    <section className="min-w-0 bg-white p-6 rounded-xl shadow-sm border border-gray-200">
      <h3 className="text-base font-bold text-gray-800 mb-1">Dönemlere Göre Performansım (%)</h3>
      <p className="text-xs text-gray-500 mb-4">Yayımlanmış değerlendirmelerden alınan dönem puanları</p>
      {data.length > 0 ? (
        <div className="h-56 w-full">
          <ResponsiveContainer width="100%" height="100%">
            <BarChart data={data} margin={{ top: 8, right: 16, left: -16, bottom: 8 }}>
              <CartesianGrid strokeDasharray="3 3" stroke="#E5E7EB" />
              <XAxis dataKey="label" tick={{ fontSize: 11 }} minTickGap={12} />
              <YAxis domain={[0, 100]} tick={{ fontSize: 11 }} />
              <Tooltip formatter={(value) => [`%${value}`, 'Performans']} />
              <Bar dataKey="score" fill="#4F46E5" radius={[6, 6, 0, 0]} maxBarSize={48} />
            </BarChart>
          </ResponsiveContainer>
        </div>
      ) : (
        <p className="text-sm text-gray-500 py-10 text-center">
          Henüz yayımlanmış performans değerlendirmesi bulunmuyor.
        </p>
      )}
    </section>
  );
}

function LeaveStatusChart({ requests, title, emptyMessage }) {
  const data = useMemo(
    () => LEAVE_STATUS_GROUPS.map(({ name, statuses, color }) => ({
      name,
      color,
      value: requests.filter((request) => statuses.includes(request.status)).length,
    })).filter(({ value }) => value > 0),
    [requests],
  );

  return (
    <section className="min-w-0 bg-white p-6 rounded-xl shadow-sm border border-gray-200">
      <h3 className="text-base font-bold text-gray-800 mb-1">{title}</h3>
      <p className="text-xs text-gray-500 mb-4">
        Bekleyen, onaylanan ve reddedilen izin taleplerinin oranı
      </p>
      {data.length > 0 ? (
        <div className="h-56 w-full">
          <ResponsiveContainer width="100%" height="100%">
            <PieChart>
              <Pie data={data} dataKey="value" nameKey="name" cx="50%" cy="50%" outerRadius={75} label>
                {data.map(({ name, color }) => <Cell key={name} fill={color} />)}
              </Pie>
              <Tooltip />
              <Legend />
            </PieChart>
          </ResponsiveContainer>
        </div>
      ) : (
        <p className="text-sm text-gray-500 py-10 text-center">{emptyMessage}</p>
      )}
    </section>
  );
}

export default function DashboardStats({
  employees,
  requests,
  summary,
  roles = [],
  monthlyTrend = [],
  employeePerformanceHistory = [],
  showCharts = false,
}) {
  const isAdmin = roles.includes('SYSTEM_ADMIN');
  const isHR = roles.includes('HR');
  const isManager = roles.includes('DEPARTMENT_MANAGER') && !isHR && !isAdmin;
  const isEmployee = !isAdmin && !isHR && !isManager;

  const fallbackPending = requests.filter((request) => PENDING_LEAVE_STATUSES.includes(request.status)).length;

  const avgPerfValue =
    summary?.average_performance != null ? `%${Math.round(summary.average_performance)}` : '—';

  let cards;
  if (isAdmin) {
    cards = [
      {
        label: 'Toplam Aktif Personel',
        value: summary?.total_employees ?? employees.length,
        icon: '👥',
        boxClass: 'bg-indigo-50 text-indigo-600',
      },
      {
        label: 'Toplam İzin Kaydı',
        value: summary?.total_leaves ?? requests.length,
        icon: '📋',
        boxClass: 'bg-yellow-50 text-yellow-600',
      },
      {
        label: 'Ortalama Performans',
        value: avgPerfValue,
        icon: '📈',
        boxClass: 'bg-green-50 text-green-600',
      },
    ];
  } else if (isHR) {
    cards = [
      {
        label: 'Toplam Aktif Personel',
        value: summary?.total_employees ?? employees.length,
        icon: '👥',
        boxClass: 'bg-indigo-50 text-indigo-600',
      },
      {
        label: 'İK Onayı Bekleyenler',
        value: summary?.hr_pending_approvals ?? fallbackPending,
        icon: '⏳',
        boxClass: 'bg-yellow-50 text-yellow-600',
      },
      {
        label: 'Şirket Ortalama Performans',
        value: avgPerfValue,
        icon: '📈',
        boxClass: 'bg-green-50 text-green-600',
      },
    ];
  } else if (isManager) {
    const teamCount = employees.filter(
      (emp) => !(emp.roles || []).some((r) => r.name === 'HR'),
    ).length;
    cards = [
      {
        label: 'Departman Personeli',
        value: teamCount,
        icon: '👥',
        boxClass: 'bg-indigo-50 text-indigo-600',
      },
      {
        label: 'Onayınızı Bekleyen İzinler',
        value: summary?.pending_approvals ?? fallbackPending,
        icon: '⏳',
        boxClass: 'bg-yellow-50 text-yellow-600',
      },
      {
        label: 'Departman Ort. Performans',
        value: avgPerfValue,
        icon: '📈',
        boxClass: 'bg-green-50 text-green-600',
      },
    ];
  } else {
    cards = [
      {
        label: 'Bekleyen İzin Taleplerim',
        value: summary?.pending_leaves ?? fallbackPending,
        icon: '⏳',
        boxClass: 'bg-yellow-50 text-yellow-600',
      },
      {
        label: 'Kalan Yıllık İznim',
        value:
          summary?.remaining_annual_days != null
            ? `${summary.remaining_annual_days} gün`
            : `${employees[0]?.leaveBalance ?? 0} gün`,
        icon: '🏖️',
        boxClass: 'bg-indigo-50 text-indigo-600',
      },
      {
        label: 'Performans Ortalamam',
        value: avgPerfValue,
        icon: '📈',
        boxClass: 'bg-green-50 text-green-600',
      },
    ];
  }

  const trendChartData = useMemo(
    () =>
      monthlyTrend.map((point) => ({
        label: `${MONTH_NAMES[(point.month || 1) - 1]} ${String(point.year).slice(-2)}`,
        Talep: point.total,
      })),
    [monthlyTrend],
  );

  const deptPerfData = useMemo(() => {
    const map = new Map();
    employees.forEach((emp) => {
      if (!Number.isFinite(emp.performance)) return;
      const dept = emp.department || 'Diğer';
      const cur = map.get(dept) || { sum: 0, count: 0 };
      map.set(dept, { sum: cur.sum + emp.performance, count: cur.count + 1 });
    });
    return [...map.entries()].map(([department, { sum, count }]) => ({
      department,
      Ortalama: Math.round(sum / count),
    }));
  }, [employees]);

  const managerTeamChartData = useMemo(
    () =>
      employees
        .filter((emp) => !(emp.roles || []).some((r) => ['HR', 'SYSTEM_ADMIN'].includes(r.name)))
        .map((emp) => ({
          name: emp.first_name || emp.name,
          Performans: emp.performance ?? 0,
        })),
    [employees],
  );

  return (
    <div className="space-y-6">
      <div className="grid grid-cols-1 md:grid-cols-3 gap-6">
        {cards.map((card) => (
          <div
            key={card.label}
            className="bg-white p-6 rounded-xl shadow-sm border border-gray-200 flex items-center justify-between"
          >
            <div>
              <p className="text-sm font-medium text-gray-500">{card.label}</p>
              <h4 className="text-2xl font-bold text-gray-800 mt-1">{card.value}</h4>
            </div>
            <div
              className={`w-12 h-12 rounded-lg flex items-center justify-center text-xl font-bold ${card.boxClass}`}
            >
              {card.icon}
            </div>
          </div>
        ))}
      </div>

      {showCharts && (isHR || isAdmin) && (
        <div className="grid grid-cols-1 lg:grid-cols-2 gap-6">
          <section className="bg-white p-6 rounded-xl shadow-sm border border-gray-200">
            <h3 className="text-base font-bold text-gray-800 mb-1">
              Departman Bazlı Ortalama Performans (%)
            </h3>
            <p className="text-xs text-gray-500 mb-4">
              Yayımlanmış performans değerlendirmelerine göre departman ortalamaları
            </p>
            {deptPerfData.length > 0 ? (
              <div className="h-60 w-full">
                <ResponsiveContainer width="100%" height="100%">
                  <BarChart data={deptPerfData} margin={{ top: 8, right: 16, left: -16, bottom: 8 }}>
                    <CartesianGrid strokeDasharray="3 3" stroke="#E5E7EB" />
                    <XAxis dataKey="department" tick={{ fontSize: 11 }} />
                    <YAxis domain={[0, 100]} tick={{ fontSize: 11 }} />
                    <Tooltip formatter={(value) => [`%${value}`, 'Ortalama']} />
                    <Bar dataKey="Ortalama" fill="#10B981" radius={[6, 6, 0, 0]} />
                  </BarChart>
                </ResponsiveContainer>
              </div>
            ) : (
              <p className="text-sm text-gray-500 py-12 text-center">
                Henüz yayımlanmış performans değerlendirmesi bulunmuyor.
              </p>
            )}
          </section>

          <section className="bg-white p-6 rounded-xl shadow-sm border border-gray-200">
            <h3 className="text-base font-bold text-gray-800 mb-1">Aylık İzin Talebi Trendi</h3>
            <p className="text-xs text-gray-500 mb-4">
              Aylara göre gönderilen izin taleplerinin zaman içindeki değişimi
            </p>
            {trendChartData.length > 0 ? (
              <div className="h-60 w-full">
                <ResponsiveContainer width="100%" height="100%">
                  <AreaChart data={trendChartData} margin={{ top: 8, right: 16, left: -16, bottom: 8 }}>
                    <CartesianGrid strokeDasharray="3 3" stroke="#E5E7EB" />
                    <XAxis dataKey="label" tick={{ fontSize: 11 }} />
                    <YAxis allowDecimals={false} tick={{ fontSize: 11 }} />
                    <Tooltip />
                    <Area
                      type="monotone"
                      dataKey="Talep"
                      stroke="#4F46E5"
                      fill="#EEF2FF"
                      strokeWidth={2}
                    />
                  </AreaChart>
                </ResponsiveContainer>
              </div>
            ) : (
              <p className="text-sm text-gray-500 py-12 text-center">
                Henüz aylık izin trend verisi bulunmuyor.
              </p>
            )}
          </section>

        </div>
      )}

      {showCharts && isManager && (
        <div className="grid grid-cols-1 lg:grid-cols-2 gap-6">
          <section className="bg-white p-6 rounded-xl shadow-sm border border-gray-200">
            <h3 className="text-base font-bold text-gray-800 mb-1">
              Departman Personeli Performans Dağılımı (%)
            </h3>
            <p className="text-xs text-gray-500 mb-4">
              Ekibinizdeki çalışanların yayımlanmış performans puanları
            </p>
            {managerTeamChartData.length > 0 ? (
              <div className="h-56 w-full">
                <ResponsiveContainer width="100%" height="100%">
                  <BarChart
                    data={managerTeamChartData}
                    margin={{ top: 8, right: 16, left: -16, bottom: 8 }}
                  >
                    <CartesianGrid strokeDasharray="3 3" stroke="#E5E7EB" />
                    <XAxis dataKey="name" tick={{ fontSize: 11 }} />
                    <YAxis domain={[0, 100]} tick={{ fontSize: 11 }} />
                    <Tooltip formatter={(value) => [`%${value}`, 'Performans']} />
                    <Bar dataKey="Performans" fill="#4F46E5" radius={[6, 6, 0, 0]} />
                  </BarChart>
                </ResponsiveContainer>
              </div>
            ) : (
              <p className="text-sm text-gray-500 py-10 text-center">
                Departman personeli verisi bulunamadı.
              </p>
            )}
          </section>
          <LeaveStatusChart
            requests={requests}
            title="Departman İzin Talepleri Durum Dağılımı"
            emptyMessage="Henüz departman izin talebi kaydı yok."
          />
        </div>
      )}

      {showCharts && isEmployee && (
        <div className="grid grid-cols-1 lg:grid-cols-2 gap-6">
          <EmployeePerformanceChart history={employeePerformanceHistory} />
          <LeaveStatusChart
            requests={requests}
            title="İzin Taleplerimin Durum Dağılımı"
            emptyMessage="Grafikte gösterilecek izin talebiniz bulunmuyor."
          />
        </div>
      )}
    </div>
  );
}
