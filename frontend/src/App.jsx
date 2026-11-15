import React, { useState, useEffect } from 'react';
import Login from './Login';
import Layout from './components/Layout';
import EmployeeList from './components/EmployeeList';
import LeaveRequest from './components/LeaveRequest';
import DashboardStats from './components/DashboardStats';
import EmployeeModal from './components/EmployeeModal';
import EmployeeDetailModal from './components/EmployeeDetailModal';
import ActivityLog from './components/ActivityLog';
import PerformanceManagement from './components/PerformanceManagement';
import { initialEmployees } from './mockData';

function App() {
  const [currentUser, setCurrentUser] = useState(() => {
    const savedUser = localStorage.getItem('sirket_current_user');
    return savedUser ? JSON.parse(savedUser) : null;
  });

  const [activeTab, setActiveTab] = useState('employees');
  
  const [employees, setEmployees] = useState(() => {
    const saved = localStorage.getItem('sirket_employees');
    return saved ? JSON.parse(saved) : initialEmployees;
  });

  const [requests, setRequests] = useState(() => {
    const saved = localStorage.getItem('sirket_requests');
    return saved ? JSON.parse(saved) : [
      { id: 1, applicantName: 'Ahmet Yılmaz', startDate: '2026-11-01', endDate: '2026-11-05', leaveType: 'Yıllık İzin', daysCount: 5, reason: 'Yıllık İzin', status: 'Beklemede' },
    ];
  });

  const [activities, setActivities] = useState(() => {
    const saved = localStorage.getItem('sirket_activities');
    return saved ? JSON.parse(saved) : [
      { text: 'Sistem başarıyla başlatıldı ve aktif edildi.', time: 'Bugün' }
    ];
  });

  const [isModalOpen, setIsModalOpen] = useState(false);
  const [selectedEmployee, setSelectedEmployee] = useState(null);

  useEffect(() => {
    localStorage.setItem('sirket_employees', JSON.stringify(employees));
  }, [employees]);

  useEffect(() => {
    localStorage.setItem('sirket_requests', JSON.stringify(requests));
  }, [requests]);

  useEffect(() => {
    localStorage.setItem('sirket_activities', JSON.stringify(activities));
  }, [activities]);

  useEffect(() => {
    if (currentUser) {
      localStorage.setItem('sirket_current_user', JSON.stringify(currentUser));
    } else {
      localStorage.removeItem('sirket_current_user');
    }
  }, [currentUser]);

  const addActivity = (text) => {
    const timeNow = new Date().toLocaleTimeString([], { hour: '2-digit', minute: '2-digit' });
    setActivities([{ text, time: timeNow }, ...activities]);
  };

  const handleLogin = (userData) => {
    setCurrentUser(userData);
    addActivity(`${userData.name} sisteme giriş yaptı.`);
  };

  const handleLogout = () => {
    setCurrentUser(null);
    localStorage.removeItem('sirket_current_user');
  };

  const handleAddEmployee = (newEmp) => {
    setEmployees([newEmp, ...employees]);
    addActivity(`Yeni personel eklendi: ${newEmp.name} (${newEmp.department})`);
  };

  const handleUpdateEmployee = (updatedEmp) => {
    setEmployees(employees.map(emp => emp.id === updatedEmp.id ? updatedEmp : emp));
    addActivity(`Personel bilgileri güncellendi: ${updatedEmp.name} (Performans: %${updatedEmp.performance})`);
  };

  if (!currentUser) {
    return <Login onLogin={handleLogin} employees={employees} />;
  }

  return (
    <Layout 
      onLogout={handleLogout} 
      activeTab={activeTab} 
      setActiveTab={setActiveTab}
      currentUser={currentUser}
    >
      <DashboardStats employees={employees} requests={requests} />
      <ActivityLog activities={activities} />

      {/* Üst Sekme Geçiş Butonları */}
      <div className="flex space-x-2 mb-6 border-b border-gray-200 pb-3">
        <button
          onClick={() => setActiveTab('employees')}
          className={`px-4 py-2 text-sm font-semibold rounded-lg transition-colors cursor-pointer ${
            activeTab === 'employees' ? 'bg-indigo-600 text-white' : 'bg-white text-gray-600 hover:bg-gray-100 border border-gray-200'
          }`}
        >
          👤 Personel Listesi
        </button>
        <button
          onClick={() => setActiveTab('performance')}
          className={`px-4 py-2 text-sm font-semibold rounded-lg transition-colors cursor-pointer ${
            activeTab === 'performance' ? 'bg-indigo-600 text-white' : 'bg-white text-gray-600 hover:bg-gray-100 border border-gray-200'
          }`}
        >
          📈 Performans Yönetimi
        </button>
        <button
          onClick={() => setActiveTab('leave')}
          className={`px-4 py-2 text-sm font-semibold rounded-lg transition-colors cursor-pointer ${
            activeTab === 'leave' ? 'bg-indigo-600 text-white' : 'bg-white text-gray-600 hover:bg-gray-100 border border-gray-200'
          }`}
        >
          🏖️ İzin Talepleri
        </button>
      </div>
      
      {activeTab === 'employees' && (
        <EmployeeList 
          employees={employees} 
          onOpenModal={() => setIsModalOpen(true)} 
          currentUser={currentUser}
          onSelectEmployee={(emp) => setSelectedEmployee(emp)}
        />
      )}

      {activeTab === 'performance' && (
        <PerformanceManagement 
          employees={employees} 
          setEmployees={setEmployees} 
          currentUser={currentUser}
          addActivity={addActivity}
        />
      )}

      {activeTab === 'leave' && (
        <LeaveRequest 
          currentUser={currentUser} 
          requests={requests} 
          setRequests={setRequests} 
          employees={employees}
          setEmployees={setEmployees}
          addActivity={addActivity}
        />
      )}

      <EmployeeModal 
        isOpen={isModalOpen} 
        onClose={() => setIsModalOpen(false)} 
        onAddEmployee={handleAddEmployee} 
      />

      <EmployeeDetailModal 
        employee={selectedEmployee} 
        onClose={() => setSelectedEmployee(null)} 
        currentUser={currentUser}
        onUpdateEmployee={handleUpdateEmployee}
      />
    </Layout>
  );
}

export default App;