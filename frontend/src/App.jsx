import { useCallback, useEffect, useState } from 'react';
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
import { clearToken, get, getToken, patch, post, setToken } from './api';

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
    ? Math.round(published.reduce((sum, row) => sum + row.quality_score + row.productivity_score + row.teamwork_score + row.communication_score + row.initiative_score, 0) * 4 / published.length)
    : null;
  return {
    ...employee,
    name: employee.full_name,
    role,
    department: employee.department?.name || '—',
    leaveBalance: employee.annual_leave_balance,
    performance,
  };
}

export default function App() {
  const [currentUser, setCurrentUser] = useState(null);
  const [employees, setEmployees] = useState([]);
  const [departments, setDepartments] = useState([]);
  const [requests, setRequests] = useState([]);
  const [notifications, setNotifications] = useState([]);
  const [activities, setActivities] = useState([]);
  const [activeTab, setActiveTab] = useState('employees');
  const [selectedEmployee, setSelectedEmployee] = useState(null);
  const [modalOpen, setModalOpen] = useState(false);
  const [loginError, setLoginError] = useState('');
  const [pageError, setPageError] = useState('');
  const [loginLoading, setLoginLoading] = useState(false);
  const [busy, setBusy] = useState(false);
  const [ready, setReady] = useState(() => !getToken());

  const roles = currentUser?.roles?.map((role) => role.name) || [];
  const isHrAdmin = roles.some((role) => ['HR', 'SYSTEM_ADMIN'].includes(role));
  const navItems = [
    { id: 'overview', label: 'Genel bakış' },
    { id: 'employees', label: 'Çalışanlar' },
    { id: 'leave', label: 'İzinler' },
    { id: 'performance', label: 'Performans' },
    ...(isHrAdmin ? [{ id: 'reports', label: 'Raporlar' }, { id: 'audit', label: 'İşlem geçmişi' }] : []),
    { id: 'notifications', label: `Bildirimler${notifications.some((item) => !item.read_at) ? ' •' : ''}` },
  ];

  const loadData = useCallback(async (user) => {
    const userRoles = user.roles?.map((role) => role.name) || [];
    const canSeeAll = userRoles.some((role) => ['HR', 'SYSTEM_ADMIN'].includes(role));
    const isDeptManager = userRoles.includes('DEPARTMENT_MANAGER') && !canSeeAll;
    const jobs = [
      get('/departments/').then(setDepartments),
      get('/notifications/me').then((rows) => {
        setNotifications(rows);
        if (!canSeeAll) setActivities(rows.slice(0, 10).map((item) => ({
          text: `${item.title}: ${item.body}`,
          time: new Date(item.created_at).toLocaleString('tr-TR'),
        })));
      }),
    ];
    if (canSeeAll) jobs.push(get('/history/audit?limit=10').then((result) => setActivities(
      result.items.map((item) => ({ text: item.description, time: new Date(item.created_at).toLocaleString('tr-TR') })),
    )));
    if (canSeeAll) jobs.push(get('/employees/').then((rows) => setEmployees(rows.map((item) => toEmployeeView(item)))));
    else if (isDeptManager) jobs.push(get('/employees/department').then((rows) => setEmployees(rows.map((item) => toEmployeeView(item)))));
    else jobs.push(get(`/employees/${user.id}`).then((item) => setEmployees([toEmployeeView(item)])));

    if (canSeeAll) jobs.push(get('/api/leave-requests').then(setRequests));
    else if (isDeptManager) jobs.push(Promise.all([
      get('/api/me/leave-requests'), get('/api/manager/leave-requests'),
    ]).then(([own, queue]) => setRequests([...new Map([...own, ...queue].map((row) => [row.id, row])).values()])));
    else jobs.push(get('/api/me/leave-requests').then(setRequests));

    const results = await Promise.allSettled(jobs);
    const failed = results.find((result) => result.status === 'rejected');
    if (failed) setPageError(failed.reason?.message || 'Bazı bilgiler yüklenemedi.');
    else setPageError('');
  }, []);

  useEffect(() => {
    if (!getToken()) return;
    get('/auth/me')
      .then((user) => setCurrentUser(user))
      .catch(() => { clearToken(); setCurrentUser(null); })
      .finally(() => setReady(true));
  }, []);

  useEffect(() => {
    if (!currentUser) return;
    const timer = window.setTimeout(() => loadData(currentUser), 0);
    return () => window.clearTimeout(timer);
  }, [currentUser, loadData]);

  const handleLogin = async ({ email, password }) => {
    setLoginLoading(true);
    setLoginError('');
    try {
      const token = await post('/auth/login/json', { email, password });
      setToken(token.access_token);
      setCurrentUser(await get('/auth/me'));
    } catch (error) {
      clearToken();
      setLoginError(error.message);
    } finally { setLoginLoading(false); setReady(true); }
  };

  const handleLogout = async () => {
    try { await post('/auth/logout', {}); } catch { /* Expired sessions are cleared locally. */ }
    clearToken();
    setCurrentUser(null);
    setEmployees([]); setRequests([]); setNotifications([]);
    setActivities([]);
    setActiveTab('employees');
  };

  const perform = async (action) => {
    setBusy(true); setPageError('');
    try { await action(); return true; }
    catch (error) { setPageError(error.message); return false; }
    finally { setBusy(false); }
  };

  const createLeave = (body) => perform(async () => {
    const draft = await post('/api/me/leave-requests', body);
    await post(`/api/leave-requests/${draft.id}/submit`, {});
    await loadData(currentUser);
  });
  const submitLeave = (id) => perform(async () => {
    await post(`/api/leave-requests/${id}/submit`, {});
    await loadData(currentUser);
  });
  const decideLeave = (id, decision, stage) => perform(async () => {
    const comment = decision === 'REJECT' ? window.prompt('Ret gerekçesini yazın:') : null;
    if (decision === 'REJECT' && !comment?.trim()) throw new Error('Ret işlemi için gerekçe girmelisiniz.');
    await post(`/api/leave-requests/${id}/${stage}-decision`, { decision, comment });
    await loadData(currentUser);
  });
  const addEmployee = (body) => perform(async () => {
    await post('/employees/', body);
    await loadData(currentUser);
  });
  const publishReview = (id, reload) => perform(async () => {
    await post(`/performance/records/${id}/publish`, {});
    await reload();
  });
  const markRead = (id) => perform(async () => {
    await patch(`/notifications/${id}/read`, {});
    setNotifications(await get('/notifications/me'));
  });

  if (!ready) return <div className="min-h-screen grid place-items-center text-gray-500">Bağlantı kuruluyor…</div>;
  if (!currentUser) return <Login onLogin={handleLogin} loading={loginLoading} error={loginError} />;

  const pageTitle = navItems.find((item) => item.id === activeTab)?.label || 'Genel bakış';
  return <Layout onLogout={handleLogout} activeTab={activeTab} setActiveTab={setActiveTab} currentUser={{
    ...currentUser, name: currentUser.full_name, role: roleLabel(currentUser.roles), navItems, pageTitle,
  }}>
    <div className="space-y-5">
      {pageError && <div role="alert" className="p-3 rounded-lg bg-red-50 text-red-700 flex justify-between gap-3"><span>{pageError}</span><button onClick={() => setPageError('')} aria-label="Kapat">×</button></div>}
      <DashboardStats employees={employees} requests={requests} />
      <ActivityLog activities={activities} />
      <div className="flex flex-wrap gap-2 mb-6 border-b border-gray-200 pb-3">
        {navItems.filter((item) => item.id !== 'overview').map((item) => <button key={item.id} onClick={() => setActiveTab(item.id)}
          className={`px-4 py-2 text-sm font-semibold rounded-lg transition-colors ${activeTab === item.id ? 'bg-indigo-600 text-white' : 'bg-white text-gray-600 hover:bg-gray-100 border border-gray-200'}`}>
          {{ employees: '👤 Personel Listesi', performance: '📈 Performans Yönetimi', leave: '🏖️ İzin Talepleri', reports: '📊 Raporlar', audit: '🧾 İşlem Geçmişi', notifications: '🔔 Bildirimler' }[item.id] || item.label}
        </button>)}
      </div>
      {activeTab === 'overview' && <>
        <DashboardStats employees={employees} requests={requests} />
        <section className="bg-white rounded-xl border p-6"><div className="flex justify-between items-center"><div><h2 className="text-lg font-bold">Hoş geldiniz, {currentUser.full_name}</h2><p className="text-sm text-gray-500">{currentUser.department?.name} · {roleLabel(currentUser.roles)}</p></div><button onClick={() => perform(() => loadData(currentUser))} className="px-3 py-2 border rounded-lg">Yenile</button></div></section>
        <NotificationsPanel notifications={notifications.slice(0, 5)} onRead={markRead} />
      </>}
      {activeTab === 'employees' && <>
        <EmployeeList employees={employees} currentUser={{ ...currentUser, name: currentUser.full_name, role: roleLabel(currentUser.roles) }} canCreate={roles.includes('HR')}
          onOpenModal={() => setModalOpen(true)} onSelectEmployee={setSelectedEmployee} />
        <EmployeeModal isOpen={modalOpen} onClose={() => setModalOpen(false)} onAddEmployee={addEmployee}
          departments={departments} isAdmin={roles.includes('SYSTEM_ADMIN')} />
        <EmployeeDetailModal employee={selectedEmployee} onClose={() => setSelectedEmployee(null)} />
      </>}
      {activeTab === 'leave' && <LeaveRequest currentUser={currentUser} requests={requests} loading={busy}
        onCreate={createLeave} onSubmit={submitLeave} onDecision={decideLeave} />}
      {activeTab === 'performance' && <PerformanceManagement employees={employees} currentUser={currentUser} loading={busy} onPublish={publishReview} />}
      {activeTab === 'reports' && isHrAdmin && <ReportsPanel departments={departments} />}
      {activeTab === 'audit' && isHrAdmin && <AuditHistory />}
      {activeTab === 'notifications' && <NotificationsPanel notifications={notifications} onRead={markRead} />}
    </div>
  </Layout>;
}
