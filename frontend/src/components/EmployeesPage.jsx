import { useState } from 'react';
import DashboardStats, { ProfileCharts } from './DashboardStats';
import EmployeeDetailModal from './EmployeeDetailModal';
import EmployeeList from './EmployeeList';
import EmployeeModal from './EmployeeModal';

export default function EmployeesPage({
  personalView,
  currentUser,
  employees,
  requests,
  summary,
  departments,
  onAddEmployee,
  onUpdateEmployee,
  onSuspendEmployee,
}) {
  const [selectedEmployee, setSelectedEmployee] = useState(null);
  const [modalOpen, setModalOpen] = useState(false);
  const roles = currentUser.rawRoles;
  const isAdmin = roles.includes('SYSTEM_ADMIN');
  const canCreate = !personalView && (isAdmin || roles.includes('HR'));

  return (
    <div className="space-y-6">
      <DashboardStats
        employees={employees}
        requests={requests}
        summary={summary}
        roles={personalView ? undefined : roles}
      />
      <EmployeeList
        employees={employees}
        currentUser={currentUser}
        personalView={personalView}
        canCreate={canCreate}
        onOpenModal={() => setModalOpen(true)}
        onSelectEmployee={setSelectedEmployee}
      />
      {personalView && (
        <ProfileCharts
          performanceHistory={employees.find((employee) => employee.id === currentUser.id)?.performanceHistory}
          requests={requests}
        />
      )}
      {canCreate && (
        <EmployeeModal
          isOpen={modalOpen}
          onClose={() => setModalOpen(false)}
          onAddEmployee={onAddEmployee}
          departments={departments}
          isAdmin={isAdmin}
        />
      )}
      {selectedEmployee && (
        <EmployeeDetailModal
          key={selectedEmployee.id}
          employee={selectedEmployee}
          currentUser={currentUser}
          departments={departments}
          personalView={personalView}
          onClose={() => setSelectedEmployee(null)}
          onUpdateEmployee={onUpdateEmployee}
          onSuspendEmployee={onSuspendEmployee}
        />
      )}
    </div>
  );
}
