// Display permissions use the same role and department rules as the API.
export function canRequestLeave(roles) {
  return roles.includes('EMPLOYEE') && !roles.includes('SYSTEM_ADMIN');
}

export function employeePermissions(currentUser, employee, selectedRoles) {
  const userRoles = currentUser?.rawRoles || currentUser?.roles?.map((role) => role.name) || [];
  const isAdmin = userRoles.includes('SYSTEM_ADMIN');
  const isHR = userRoles.includes('HR');
  const isDeptManager = userRoles.includes('DEPARTMENT_MANAGER');
  const employeeRoles = employee?.roles?.map((role) => role.name) || [];
  const employeeIsAdmin = employeeRoles.includes('SYSTEM_ADMIN');
  const employeeIsHR = employeeRoles.includes('HR');
  const nextRoles = selectedRoles || employeeRoles;
  const targetDepartmentId = employee?.department?.id || employee?.department_id;
  const managesTarget = isDeptManager &&
    currentUser?.department?.id === targetDepartmentId &&
    currentUser?.department?.manager_id === currentUser?.id;
  const canEditProfile = isHR || isAdmin;
  const canEditSalary = !nextRoles.includes('SYSTEM_ADMIN') && (
    (isAdmin && employeeIsAdmin) ||
    (!employeeIsAdmin && employee?.id !== currentUser?.id &&
      (isAdmin || (employeeIsHR ? managesTarget : isHR)))
  );
  return {
    isAdmin,
    isStandardEmployee: !isAdmin && !isHR && !isDeptManager,
    employeeIsAdmin,
    canEditProfile,
    canEditSalary,
    canEdit: canEditProfile || canEditSalary,
    canSeeSalary: isHR || isAdmin || (!employeeIsAdmin && employeeIsHR && managesTarget),
  };
}
