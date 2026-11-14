package tr.edu.cu.ems.security;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static tr.edu.cu.ems.security.Permission.*;

import java.util.EnumSet;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;
import tr.edu.cu.ems.domain.enums.RoleName;

/** Yetki matrisinin değişmezleri (en az yetki ve görevler ayrılığı ilkeleri). */
class RolePermissionMatrixTest {

    private static Set<Permission> effective(RoleName role) {
        return RolePermissionMatrix.effectivePermissionsOf(role);
    }

    @Test
    void everyRoleIsDefinedInTheMatrix() {
        for (RoleName role : RoleName.values()) {
            assertFalse(RolePermissionMatrix.additionalPermissionsOf(role).isEmpty(), "Matriste tanımsız rol: " + role);
        }
    }

    @Test
    void everyPermissionIsGrantedToAtLeastOneRole() {
        Set<Permission> granted = EnumSet.noneOf(Permission.class);
        for (RoleName role : RoleName.values()) {
            granted.addAll(RolePermissionMatrix.additionalPermissionsOf(role));
        }
        for (Permission p : Permission.values()) {
            assertTrue(granted.contains(p), "Hiçbir role verilmemiş (ölü) izin: " + p);
        }
    }

    @Test
    void employeeBaselineContainsOnlyOwnScopeAndDepartmentList() {
        for (Permission p : effective(RoleName.EMPLOYEE)) {
            assertTrue(p.getScope() == Permission.Scope.OWN || p == DEPARTMENT_LIST,
                    "EMPLOYEE tabanında kendi kapsamı dışında izin var: " + p);
        }
    }

    @Test
    void everyRoleIncludesTheEmployeeBaseline() {
        for (RoleName role : RoleName.values()) {
            assertTrue(effective(role).containsAll(effective(RoleName.EMPLOYEE)), "Taban eksik: " + role);
        }
        // Rol listesi boş bile olsa taban korunur.
        assertEquals(effective(RoleName.EMPLOYEE), RolePermissionMatrix.permissionsOf(List.of()));
    }

    @Test
    void systemAdminCannotTouchHrSalaryLeaveOrPerformanceData() {
        Set<Permission> admin = effective(RoleName.SYSTEM_ADMIN);
        for (Permission p : List.of(EMPLOYEE_READ_ALL, EMPLOYEE_READ_DEPARTMENT, EMPLOYEE_CREATE, EMPLOYEE_UPDATE,
                EMPLOYEE_TERMINATE, SALARY_READ_ALL, SALARY_UPDATE, DEPARTMENT_MANAGE,
                LEAVE_READ_ALL, LEAVE_READ_DEPARTMENT, LEAVE_DECIDE_MANAGER, LEAVE_DECIDE_HR,
                PERFORMANCE_READ_ALL, PERFORMANCE_READ_DEPARTMENT, PERFORMANCE_WRITE_ALL,
                PERFORMANCE_WRITE_DEPARTMENT, REPORT_COMPANY, REPORT_DEPARTMENT)) {
            assertFalse(admin.contains(p), "Sistem Admin'in olmaması gereken izin: " + p);
        }
    }

    @Test
    void onlySystemAdminManagesAccountsAndRoles() {
        for (RoleName role : RoleName.values()) {
            boolean expected = role == RoleName.SYSTEM_ADMIN;
            for (Permission p : List.of(ACCOUNT_READ_ALL, ACCOUNT_STATUS_MANAGE, ACCOUNT_PASSWORD_RESET, ROLE_ASSIGN)) {
                assertEquals(expected, effective(role).contains(p), role + " / " + p);
            }
        }
    }

    @Test
    void onlyHrReadsOrChangesOtherPeoplesSalary() {
        for (RoleName role : RoleName.values()) {
            boolean expected = role == RoleName.HR;
            assertEquals(expected, effective(role).contains(SALARY_READ_ALL), role + " / SALARY_READ_ALL");
            assertEquals(expected, effective(role).contains(SALARY_UPDATE), role + " / SALARY_UPDATE");
        }
    }

    @Test
    void departmentManagerHasNoCompanyWideOrSystemPermissions() {
        for (Permission p : effective(RoleName.DEPARTMENT_MANAGER)) {
            assertTrue(p.getScope() == Permission.Scope.OWN || p.getScope() == Permission.Scope.DEPARTMENT
                            || p == DEPARTMENT_LIST,
                    "Departman yöneticisinde kapsam dışı izin: " + p);
        }
    }

    @Test
    void hrHasNoSystemPermissions() {
        for (Permission p : effective(RoleName.HR)) {
            assertTrue(p.getScope() != Permission.Scope.SYSTEM, "HR'da sistem izni var: " + p);
        }
    }

    @Test
    void permissionSetsAreUnmodifiable() {
        try {
            RolePermissionMatrix.additionalPermissionsOf(RoleName.EMPLOYEE).add(ROLE_ASSIGN);
            throw new AssertionError("Matris dışarıdan değiştirilebilir durumda");
        } catch (UnsupportedOperationException expected) {
            // beklenen davranış
        }
    }
}
