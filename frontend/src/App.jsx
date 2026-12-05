import { useCallback, useEffect, useState } from 'react';
import { Navigate, NavLink, Route, Routes, useNavigate } from 'react-router-dom';
import Login from './Login';
import Layout from './components/Layout';
import EmployeeList from './components/EmployeeList';
import LeaveRequest from './components/LeaveRequest';
import DashboardStats from './components/DashboardStats';
import EmployeeModal from './components/EmployeeModal';
import EmployeeDetailModal from './components/EmployeeDetailModal';
import ActivityLog from './components/ActivityLog';
import PerformanceManagement from './components/PerformanceManagement';
import ReportsPanel from './components/ReportsPanel';
import AuditHistory from './components/AuditHistory';
import NotificationsPanel from './components/NotificationsPanel';
import ManagementPanel from './components/ManagementPanel';
import ProtectedRoute from './components/ProtectedRoute';
import ToastContainer from './components/ToastContainer';
import { clearToken, del, get, getToken, patch, post, setToken } from './api';

const roleLabel = (roles = []) => {
  const names = roles.map((role) => role.name);
  if (names.includes('SYSTEM_ADMIN')) return 'Sistem Admini';
  if (names.includes('HR')) return 'İnsan Kaynakları';
  if (names.includes('DEPARTMENT_MANAGER')) return 'Departman Yöneticisi';
  return 'Çalışan';
};

function toEmployeeView(employee, history = []) {
  const role = roleLabel(employee.roles || []);
  const published = history.filter((record) => record.review_status === 'PUBLISHED');
  const performance = published.length
    ? Math.round(
        (published.reduce(
          (sum, row) =>
            sum +
            row.quality_score +
            row.productivity_score +
            row.teamwork_score +
            row.communication_score +
            row.initiative_score,
          0,
        ) *
          4) /
          published.length,
      )
    : null;
  return {
    ...employee,
    name: employee.full_name,
    role,
    department: employee.department?.name || '—',
    department_id: employee.department?.id,
    leaveBalance: role === 'Sistem Admini' ? null : employee.annual_leave_balance,
    performance: role === 'Sistem Admini' ? null : performance,
  };
}

export default function App() {
  const navigate = useNavigate();
  const [currentUser, setCurrentUser] = useState(null);
  const [employees, setEmployees] = useState([]);
  const [departments, setDepartments] = useState([]);
  const [requests, setRequests] = useState([]);
  const [notifications, setNotifications] = useState([]);
  const [activities, setActivities] = useState([]);
  const [summary, setSummary] = useState(null);
  const [deptLeaveStats, setDeptLeaveStats] = useState([]);
  const [monthlyTrend, setMonthlyTrend] = useState([]);
  const [selectedEmployee, setSelectedEmployee] = useState(null);
  const [modalOpen, setModalOpen] = useState(false);
  const [loginError, setLoginError] = useState('');
  const [pageError, setPageError] = useState('');
  const [toasts, setToasts] = useState([]);
  const [loginLoading, setLoginLoading] = useState(false);
  const [busy, setBusy] = useState(false);
  const [ready, setReady] = useState(() => !getToken());

  const dismissToast = useCallback((id) => {
    setToasts((prev) => prev.filter((item) => item.id !== id));
  }, []);

  const pushToast = useCallback(
    (message, type = 'success') => {
      const id = `${Date.now()}-${Math.random()}`;
      setToasts((prev) => [...prev, { id, message, type }]);
      window.setTimeout(() => dismissToast(id), 3500);
    },
    [dismissToast],
  );

  const roles = currentUser?.roles?.map((role) => role.name) || [];
  const isAdmin = roles.includes('SYSTEM_ADMIN');
  const isHR = roles.includes('HR');
  const isHrAdmin = isHR || isAdmin;
  const isDeptManager = roles.includes('DEPARTMENT_MANAGER');
  const isStandardEmployee = !isAdmin && !isHR && !isDeptManager;
  const canSeeActivityLog = isAdmin || isDeptManager;

  const unreadCount = notifications.filter((item) => !item.read_at).length;

  const navItems = [
    { path: '/overview', label: '🏠 Genel Bakış' },
    { path: '/employees', label: isStandardEmployee ? '👤 Profilim' : '👤 Personel Listesi' },
    { path: '/leave', label: '🏖️ İzin Talepleri' },
    { path: '/performance', label: '📈 Performans Yönetimi' },
    ...(isHrAdmin
      ? [
          { path: '/reports', label: '📊 Raporlar' },
          { path: '/management', label: '⚙️ Yönetim' },
          { path: '/audit', label: '🧾 İşlem Geçmişi' },
        ]
      : []),
    { path: '/notifications', label: `🔔 Bildirimler${unreadCount ? ` (${unreadCount})` : ''}` },
  ];

  const hydratePerformanceScores = useCallback(async (employeeList) => {
    const settled = await Promise.allSettled(
      employeeList.map((emp) => get(`/performance/employees/${emp.id}`)),
    );
    return employeeList.map((emp, idx) => {
      const res = settled[idx];
      const history = res.status === 'fulfilled' ? res.value : [];
      return toEmployeeView(emp, history);
    });
  }, []);

  const loadData = useCallback(
    async (user) => {
      const userRoles = user.roles?.map((role) => role.name) || [];
      const canSeeAll = userRoles.some((role) => ['HR', 'SYSTEM_ADMIN'].includes(role));
      const userIsAdmin = userRoles.includes('SYSTEM_ADMIN');
      const userIsDeptManager = userRoles.includes('DEPARTMENT_MANAGER') && !canSeeAll;

      const jobs = [
        get('/departments/').then(setDepartments),
        get('/dashboard/summary').then(setSummary),
        get('/notifications/me').then((rows) => {
          setNotifications(rows);
          if (userIsDeptManager) {
            setActivities(
              rows.slice(0, 10).map((item) => ({
                text: `${item.title}: ${item.body}`,
                time: new Date(item.created_at).toLocaleString('tr-TR'),
              })),
            );
          }
        }),
      ];

      if (userIsAdmin) {
        jobs.push(
          get('/history/audit?limit=10').then((result) =>
            setActivities(
              result.items.map((item) => ({
                text: `${item.category}: ${item.description}`,
                time: new Date(item.created_at).toLocaleString('tr-TR'),
              })),
            ),
          ),
        );
      } else if (!userIsDeptManager) {
        setActivities([]);
      }

      if (canSeeAll) {
        jobs.push(
          get('/dashboard/dept-leave-stats').then(setDeptLeaveStats),
          get('/dashboard/monthly-trend').then(setMonthlyTrend),
        );
      } else {
        setDeptLeaveStats([]);
        setMonthlyTrend([]);
      }

      if (canSeeAll) {
        jobs.push(
          get('/employees/')
            .then(hydratePerformanceScores)
            .then(setEmployees),
        );
      } else if (userIsDeptManager) {
        jobs.push(
          get('/employees/department')
            .then(hydratePerformanceScores)
            .then(setEmployees),
        );
      } else {
        jobs.push(
          get(`/employees/${user.id}`)
            .then((item) => hydratePerformanceScores([item]))
            .then(setEmployees),
        );
      }

      if (canSeeAll) {
        jobs.push(get('/api/leave-requests').then(setRequests));
      } else if (userIsDeptManager) {
        jobs.push(
          Promise.all([get('/api/me/leave-requests'), get('/api/manager/leave-requests')]).then(
            ([own, queue]) =>
              setRequests([...new Map([...own, ...queue].map((row) => [row.id, row])).values()]),
          ),
        );
      } else {
        jobs.push(get('/api/me/leave-requests').then(setRequests));
      }

      const results = await Promise.allSettled(jobs);
      const failed = results.find((result) => result.status === 'rejected');
      if (failed) setPageError(failed.reason?.message || 'Bazı bilgiler yüklenemedi.');
      else setPageError('');
    },
    [hydratePerformanceScores],
  );

  useEffect(() => {
    if (!getToken()) return;
    get('/auth/me')
      .then((user) => setCurrentUser(user))
      .catch(() => {
        clearToken();
        setCurrentUser(null);
      })
      .finally(() => setReady(true));
  }, []);

  useEffect(() => {
    const handleUnauthorized = () => {
      setCurrentUser(null);
      setEmployees([]);
      setRequests([]);
      setNotifications([]);
      setActivities([]);
      setSummary(null);
      setLoginError('Oturumunuz sona erdi, lütfen tekrar giriş yapın.');
      navigate('/login', { replace: true });
    };
    window.addEventListener('ems:unauthorized', handleUnauthorized);
    return () => window.removeEventListener('ems:unauthorized', handleUnauthorized);
  }, [navigate]);

  useEffect(() => {
    if (!currentUser) return;
    const timer = window.setTimeout(() => loadData(currentUser), 0);
    return () => window.clearTimeout(timer);
  }, [currentUser, loadData]);

  const refreshMeAndData = async () => {
    const freshUser = await get('/auth/me');
    setCurrentUser(freshUser);
    await loadData(freshUser);
  };

  const handleLogin = async ({ email, password }) => {
    setLoginLoading(true);
    setLoginError('');
    try {
      const token = await post('/auth/login/json', { email, password });
      setToken(token.access_token);
      setCurrentUser(await get('/auth/me'));
      navigate('/overview', { replace: true });
    } catch (error) {
      clearToken();
      setLoginError(error.message);
    } finally {
      setLoginLoading(false);
      setReady(true);
    }
  };

  const handleLogout = async () => {
    try {
      await post('/auth/logout', {});
    } catch {
      /* Oturum yerel olarak temizlenir */
    }
    clearToken();
    setCurrentUser(null);
    setEmployees([]);
    setRequests([]);
    setNotifications([]);
    setActivities([]);
    setSummary(null);
    setDeptLeaveStats([]);
    setMonthlyTrend([]);
    navigate('/login', { replace: true });
  };

  const perform = async (action, successMessage = '') => {
    setBusy(true);
    setPageError('');
    try {
      await action();
      if (successMessage) pushToast(successMessage, 'success');
      return true;
    } catch (error) {
      setPageError(error.message);
      pushToast(error.message, 'error');
      return false;
    } finally {
      setBusy(false);
    }
  };

  const createLeave = (body) =>
    perform(async () => {
      await post('/api/me/leave-requests?submit=true', body);
      await refreshMeAndData();
    }, 'İzin talebi oluşturuldu ve onaya gönderildi.');

  const submitLeave = (id) =>
    perform(async () => {
      await post(`/api/leave-requests/${id}/submit`, {});
      await refreshMeAndData();
    }, 'İzin talebi onaya gönderildi.');

  const cancelLeave = (id) =>
    perform(async () => {
      await post(`/api/leave-requests/${id}/cancel`, {});
      await refreshMeAndData();
    }, 'İzin talebi iptal edildi.');

  const decideLeave = (id, decision, stage, comment = null) =>
    perform(
      async () => {
        await post(`/api/leave-requests/${id}/${stage}-decision`, { decision, comment });
        await refreshMeAndData();
      },
      decision === 'APPROVE' ? 'İzin talebi onaylandı.' : 'İzin talebi reddedildi.',
    );

  const addEmployee = (body) =>
    perform(async () => {
      await post('/employees/', body);
      await loadData(currentUser);
    }, 'Yeni personel kaydı oluşturuldu.');

  const updateEmployee = (id, payload) =>
    perform(async () => {
      await patch(`/employees/${id}`, payload);
      await refreshMeAndData();
    }, 'Personel bilgileri güncellendi.');

  const suspendEmployee = (id) =>
    perform(async () => {
      await del(`/employees/${id}`);
      await loadData(currentUser);
    }, 'Personel hesabı askıya alındı.');

  const publishReview = (id, reload) =>
    perform(async () => {
      await post(`/performance/records/${id}/publish`, {});
      await reload();
      await loadData(currentUser);
    }, 'Performans değerlendirmesi yayımlandı.');

  const closeCycle = (cycleId, reload) =>
    perform(async () => {
      await post(`/performance/cycles/${cycleId}/close`, {});
      await reload();
    }, 'Değerlendirme dönemi kapatıldı.');

  const extendCycle = (cycleId, dueDate, reload) =>
    perform(async () => {
      await patch(`/performance/cycles/${cycleId}`, { due_date: dueDate });
      await reload();
    }, 'Değerlendirme döneminin son tarihi uzatıldı.');

  const markRead = (id) =>
    perform(async () => {
      await patch(`/notifications/${id}/read`, {});
      setNotifications(await get('/notifications/me'));
    }, 'Bildirim okundu olarak işaretlendi.');

  if (!ready) {
    return <div className="min-h-screen grid place-items-center text-gray-500">Bağlantı kuruluyor…</div>;
  }
  if (!currentUser) {
    return <Login onLogin={handleLogin} loading={loginLoading} error={loginError} />;
  }

  const uiCurrentUser = {
    ...currentUser,
    name: currentUser.full_name,
    role: roleLabel(currentUser.roles),
    rawRoles: roles,
  };

  return (
    <Layout onLogout={handleLogout} currentUser={uiCurrentUser}>
      <div className="space-y-6">
        {pageError && (
          <div
            role="alert"
            className="p-3 rounded-lg bg-red-50 border border-red-200 text-red-700 text-sm flex justify-between items-center gap-3"
          >
            <span>{pageError}</span>
            <button onClick={() => setPageError('')} aria-label="Kapat" className="font-bold text-lg cursor-pointer">
              ×
            </button>
          </div>
        )}

        <nav aria-label="Ana menü" className="flex flex-wrap gap-2 border-b border-gray-200 pb-3">
          {navItems.map((item) => (
            <NavLink
              key={item.path}
              to={item.path}
              className={({ isActive }) =>
                `px-4 py-2 text-sm font-semibold rounded-lg transition-colors ${
                  isActive
                    ? 'bg-indigo-600 text-white shadow-sm'
                    : 'bg-white text-gray-600 hover:bg-gray-100 border border-gray-200'
                }`
              }
            >
              {item.label}
            </NavLink>
          ))}
        </nav>

        <Routes>
          <Route path="/" element={<Navigate to="/overview" replace />} />
          <Route
            path="/overview"
            element={
              <div className="space-y-6">
                <section className="bg-white rounded-xl border border-gray-200 shadow-sm p-6 flex flex-wrap justify-between items-center gap-4">
                  <div>
                    <h2 className="text-xl font-bold text-gray-800">
                      Hoş geldiniz, {currentUser.full_name}
                    </h2>
                    <p className="text-sm text-gray-500 mt-0.5">
                      {currentUser.department?.name || '—'} · {roleLabel(currentUser.roles)}
                      {currentUser.phone ? ` · 📞 ${currentUser.phone}` : ''}
                    </p>
                  </div>
                  <button
                    disabled={busy}
                    onClick={() => perform(() => refreshMeAndData(), 'Veriler güncellendi.')}
                    className="px-4 py-2 text-sm font-medium border border-gray-300 hover:bg-gray-50 rounded-lg cursor-pointer"
                  >
                    Verileri Yenile
                  </button>
                </section>

                <DashboardStats
                  employees={employees}
                  requests={requests}
                  summary={summary}
                  roles={roles}
                  deptLeaveStats={deptLeaveStats}
                  monthlyTrend={monthlyTrend}
                  showCharts
                />

                {canSeeActivityLog && (
                  <ActivityLog
                    activities={activities}
                    title={isAdmin ? 'Şirket Aktivite Akışı (Audit)' : 'Departman Aktivite Akışı'}
                  />
                )}

                <NotificationsPanel notifications={notifications.slice(0, 5)} onRead={markRead} />
              </div>
            }
          />
          <Route
            path="/employees"
            element={
              <div className="space-y-6">
                <DashboardStats
                  employees={employees}
                  requests={requests}
                  summary={summary}
                  roles={roles}
                />
                <EmployeeList
                  employees={employees}
                  currentUser={uiCurrentUser}
                  canCreate={isHrAdmin}
                  onOpenModal={() => setModalOpen(true)}
                  onSelectEmployee={setSelectedEmployee}
                />
                <EmployeeModal
                  isOpen={modalOpen}
                  onClose={() => setModalOpen(false)}
                  onAddEmployee={addEmployee}
                  departments={departments}
                  isAdmin={isAdmin}
                />
                {selectedEmployee && (
                  <EmployeeDetailModal
                    key={selectedEmployee.id}
                    employee={selectedEmployee}
                    currentUser={uiCurrentUser}
                    departments={departments}
                    onClose={() => setSelectedEmployee(null)}
                    onUpdateEmployee={updateEmployee}
                    onSuspendEmployee={suspendEmployee}
                  />
                )}
              </div>
            }
          />
          <Route
            path="/leave"
            element={
              <LeaveRequest
                currentUser={currentUser}
                requests={requests}
                loading={busy}
                onCreate={createLeave}
                onSubmit={submitLeave}
                onCancel={cancelLeave}
                onDecision={decideLeave}
              />
            }
          />
          <Route
            path="/performance"
            element={
              <PerformanceManagement
                employees={employees}
                currentUser={currentUser}
                loading={busy}
                onPublish={publishReview}
                onCloseCycle={closeCycle}
                onExtendCycle={extendCycle}
                onNotify={pushToast}
              />
            }
          />
          <Route
            path="/reports"
            element={
              <ProtectedRoute currentUser={uiCurrentUser} allowedRoles={['HR', 'SYSTEM_ADMIN']}>
                <ReportsPanel departments={departments} />
              </ProtectedRoute>
            }
          />
          <Route
            path="/management"
            element={
              <ProtectedRoute currentUser={uiCurrentUser} allowedRoles={['HR', 'SYSTEM_ADMIN']}>
                <ManagementPanel
                  departments={departments}
                  employees={employees}
                  roles={roles}
                  onRefresh={() => loadData(currentUser)}
                />
              </ProtectedRoute>
            }
          />
          <Route
            path="/audit"
            element={
              <ProtectedRoute currentUser={uiCurrentUser} allowedRoles={['HR', 'SYSTEM_ADMIN']}>
                <AuditHistory />
              </ProtectedRoute>
            }
          />
          <Route
            path="/notifications"
            element={<NotificationsPanel notifications={notifications} onRead={markRead} />}
          />
          <Route path="*" element={<Navigate to="/overview" replace />} />
        </Routes>
      </div>
      <ToastContainer toasts={toasts} onDismiss={dismissToast} />
    </Layout>
  );
}
