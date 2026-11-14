package tr.edu.cu.ems.security;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.BiPredicate;
import org.junit.jupiter.api.Test;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import tr.edu.cu.ems.domain.enums.RoleName;

/**
 * Kapsamlı yetki kurallarının senaryo testleri. Veritabanı yoktur; sahiplik bilgisi sahte
 * bir OwnershipLookup'tan gelir. Her senaryo, endpoint'te beklenen 200/403 kararına karşılık gelir.
 */
class AuthorizationPoliciesTest {

    // ---- departmanlar
    static final long IT = 10, HRD = 20;

    // ---- kişiler (id, departman, roller, yönettiği departman)
    static final AuthenticatedEmployee EMP      = user(1, IT, null);                                  // IT çalışanı
    static final AuthenticatedEmployee COLLEAGUE = user(2, IT, null);                                 // IT çalışanı
    static final AuthenticatedEmployee EMP_HRD  = user(3, HRD, null);                                 // HRD çalışanı
    static final AuthenticatedEmployee MGR_IT   = user(4, IT, (Long) IT, RoleName.DEPARTMENT_MANAGER);// IT yöneticisi
    static final AuthenticatedEmployee MGR_HRD  = user(5, HRD, (Long) HRD, RoleName.DEPARTMENT_MANAGER);
    static final AuthenticatedEmployee HR       = user(6, HRD, null, RoleName.HR);
    static final AuthenticatedEmployee HR2      = user(7, HRD, null, RoleName.HR);
    static final AuthenticatedEmployee ADMIN    = user(8, IT, null, RoleName.SYSTEM_ADMIN);
    /** Rolü var ama departments.manager_id olarak kayıtlı DEĞİL (veri kayması senaryosu). */
    static final AuthenticatedEmployee FAKE_MGR = user(9, IT, null, RoleName.DEPARTMENT_MANAGER);

    // ---- kaynaklar
    static final Map<Long, Long> EMPLOYEE_DEPT = Map.of(1L, IT, 2L, IT, 3L, HRD, 4L, IT, 5L, HRD,
            6L, HRD, 7L, HRD, 8L, IT, 9L, IT);
    static final Map<Long, Long> LEAVE_OWNER = Map.of(100L, 1L, 101L, 4L, 102L, 3L, 103L, 6L);
    static final Map<Long, Long> PERF_EMPLOYEE = Map.of(200L, 1L, 201L, 3L);

    static final OwnershipLookup LOOKUP = new OwnershipLookup() {
        @Override public Optional<Long> departmentOfEmployee(Long id) { return Optional.ofNullable(EMPLOYEE_DEPT.get(id)); }
        @Override public Optional<Long> ownerOfLeaveRequest(Long id) { return Optional.ofNullable(LEAVE_OWNER.get(id)); }
        @Override public Optional<Long> employeeOfPerformanceRecord(Long id) { return Optional.ofNullable(PERF_EMPLOYEE.get(id)); }
    };

    final AuthorizationPolicies authz = new AuthorizationPolicies(LOOKUP);

    static AuthenticatedEmployee user(long id, long departmentId, Long managedDepartmentId, RoleName... roles) {
        return AuthenticatedEmployee.of(id, "u" + id + "@ems.local", "hash", "Kullanici " + id,
                departmentId, managedDepartmentId, List.of(roles), true);
    }

    static Authentication auth(AuthenticatedEmployee u) {
        return UsernamePasswordAuthenticationToken.authenticated(u, null, u.getAuthorities());
    }

    /** {@code policy(kullanıcı, kaynakId)} sonucunun beklenen değerle eşleştiğini doğrular. */
    private void check(String senaryo, BiPredicate<Authentication, Long> policy,
                       AuthenticatedEmployee u, Long resourceId, boolean expected) {
        assertEquals(expected, policy.test(auth(u), resourceId), senaryo);
    }

    // ===================================================================== çalışan görüntüleme
    @Test
    void viewEmployee() {
        BiPredicate<Authentication, Long> p = authz::canViewEmployee;
        check("çalışan kendini görür", p, EMP, 1L, true);
        check("çalışan iş arkadaşını GÖREMEZ", p, EMP, 2L, false);
        check("yönetici kendi departman çalışanını görür", p, MGR_IT, 1L, true);
        check("yönetici BAŞKA departman çalışanını GÖREMEZ", p, MGR_IT, 3L, false);
        check("rolü var ama kayıtlı yönetici değil: GÖREMEZ", p, FAKE_MGR, 1L, false);
        check("HR herkesi görür", p, HR, 3L, true);
        check("HR olmayan kaynakta geçer (servis 404 döner)", p, HR, 999L, true);
        check("Sistem Admin başkasının İK kaydını GÖREMEZ", p, ADMIN, 1L, false);
        check("Sistem Admin kendini görür", p, ADMIN, 8L, true);
        check("yönetici olmayan kaynakta 403 (varlık sızdırmaz)", p, MGR_IT, 999L, false);
    }

    // ===================================================================== maaş
    @Test
    void salary() {
        check("çalışan kendi maaşını görür", authz::canViewSalary, EMP, 1L, true);
        check("çalışan başkasının maaşını GÖREMEZ", authz::canViewSalary, EMP, 2L, false);
        check("yönetici kendi departmanının maaşını GÖREMEZ", authz::canViewSalary, MGR_IT, 1L, false);
        check("yönetici kendi maaşını görür", authz::canViewSalary, MGR_IT, 4L, true);
        check("HR herkesin maaşını görür", authz::canViewSalary, HR, 1L, true);
        check("Sistem Admin başkasının maaşını GÖREMEZ", authz::canViewSalary, ADMIN, 1L, false);

        check("HR başkasının maaşını günceller", authz::canUpdateSalary, HR, 1L, true);
        check("HR KENDİ maaşını güncelleyemez", authz::canUpdateSalary, HR, 6L, false);
        check("yönetici maaş güncelleyemez", authz::canUpdateSalary, MGR_IT, 1L, false);
        check("Sistem Admin maaş güncelleyemez", authz::canUpdateSalary, ADMIN, 1L, false);
        check("çalışan kendi maaşını güncelleyemez", authz::canUpdateSalary, EMP, 1L, false);
    }

    // ===================================================================== işten çıkarma / hesap
    @Test
    void terminationAndAccountManagement() {
        check("HR başkasını işten çıkarır", authz::canTerminateEmployee, HR, 1L, true);
        check("HR kendini işten çıkaramaz", authz::canTerminateEmployee, HR, 6L, false);
        check("yönetici işten çıkaramaz", authz::canTerminateEmployee, MGR_IT, 1L, false);

        check("Admin başkasına rol atar", authz::canAssignRoles, ADMIN, 1L, true);
        check("Admin KENDİNE rol atayamaz", authz::canAssignRoles, ADMIN, 8L, false);
        check("HR rol ATAYAMAZ", authz::canAssignRoles, HR, 1L, false);
        check("yönetici rol atayamaz", authz::canAssignRoles, MGR_IT, 1L, false);

        check("Admin başkasının hesabını askıya alır", authz::canChangeAccountStatus, ADMIN, 1L, true);
        check("Admin kendini askıya alamaz (kilitlenme)", authz::canChangeAccountStatus, ADMIN, 8L, false);
        check("HR hesap durumunu değiştiremez", authz::canChangeAccountStatus, HR, 1L, false);
    }

    // ===================================================================== departman kapsamı
    @Test
    void departmentScope() {
        for (BiPredicate<Authentication, Long> p : List.<BiPredicate<Authentication, Long>>of(
                authz::canAccessDepartmentEmployees, authz::canAccessDepartmentLeaves)) {
            check("yönetici kendi departmanını görür", p, MGR_IT, IT, true);
            check("yönetici BAŞKA departmanı GÖREMEZ", p, MGR_IT, HRD, false);
            check("rolü var ama kayıtlı yönetici değil", p, FAKE_MGR, IT, false);
            check("HR her departmanı görür", p, HR, IT, true);
            check("çalışan departman listesini GÖREMEZ", p, EMP, IT, false);
            check("Sistem Admin GÖREMEZ", p, ADMIN, IT, false);
        }
        check("rapor: yönetici kendi departmanı", authz::canAccessDepartmentReport, MGR_IT, IT, true);
        check("rapor: yönetici başka departman", authz::canAccessDepartmentReport, MGR_IT, HRD, false);
        check("rapor: HR", authz::canAccessDepartmentReport, HR, HRD, true);
        check("rapor: çalışan", authz::canAccessDepartmentReport, EMP, IT, false);
        check("rapor: Sistem Admin", authz::canAccessDepartmentReport, ADMIN, IT, false);
    }

    // ===================================================================== izin talebi
    @Test
    void viewAndCancelLeave() {
        check("sahibi kendi talebini görür", authz::canViewLeave, EMP, 100L, true);
        check("başka çalışan GÖREMEZ", authz::canViewLeave, COLLEAGUE, 100L, false);
        check("departman yöneticisi görür", authz::canViewLeave, MGR_IT, 100L, true);
        check("başka departman yöneticisi GÖREMEZ", authz::canViewLeave, MGR_HRD, 100L, false);
        check("HR görür", authz::canViewLeave, HR, 100L, true);
        check("Sistem Admin GÖREMEZ", authz::canViewLeave, ADMIN, 100L, false);

        check("sahibi iptal eder", authz::canCancelLeave, EMP, 100L, true);
        check("yönetici başkasının talebini İPTAL EDEMEZ", authz::canCancelLeave, MGR_IT, 100L, false);
        check("HR başkasının talebini İPTAL EDEMEZ", authz::canCancelLeave, HR, 100L, false);
        check("HR kendi talebini iptal eder", authz::canCancelLeave, HR, 103L, true);
    }

    @Test
    void managerDecision() {
        check("yönetici kendi departmanındaki talebe karar verir", authz::canDecideLeaveAsManager, MGR_IT, 100L, true);
        check("yönetici KENDİ talebine karar veremez", authz::canDecideLeaveAsManager, MGR_IT, 101L, false);
        check("yönetici başka departmanın talebine karar veremez", authz::canDecideLeaveAsManager, MGR_IT, 102L, false);
        check("rolü var ama kayıtlı yönetici değil", authz::canDecideLeaveAsManager, FAKE_MGR, 100L, false);
        check("HR 1. kademede karar veremez", authz::canDecideLeaveAsManager, HR, 100L, false);
        check("Sistem Admin karar veremez", authz::canDecideLeaveAsManager, ADMIN, 100L, false);
        check("çalışan karar veremez", authz::canDecideLeaveAsManager, COLLEAGUE, 100L, false);
        check("olmayan talepte yönetici 403", authz::canDecideLeaveAsManager, MGR_IT, 999L, false);
    }

    @Test
    void hrDecision() {
        check("HR başkasının talebine karar verir", authz::canDecideLeaveAsHr, HR, 100L, true);
        check("HR yöneticinin talebine karar verir", authz::canDecideLeaveAsHr, HR, 101L, true);
        check("HR KENDİ talebine karar veremez", authz::canDecideLeaveAsHr, HR, 103L, false);
        check("başka bir HR, HR'ın talebine karar verir", authz::canDecideLeaveAsHr, HR2, 103L, true);
        check("yönetici HR kararı veremez", authz::canDecideLeaveAsHr, MGR_IT, 100L, false);
        check("Sistem Admin HR kararı veremez", authz::canDecideLeaveAsHr, ADMIN, 100L, false);
        check("çalışan karar veremez", authz::canDecideLeaveAsHr, EMP, 100L, false);
        check("olmayan talepte HR geçer (servis 404)", authz::canDecideLeaveAsHr, HR, 999L, true);
    }

    // ===================================================================== performans
    @Test
    void performance() {
        check("çalışan kendi performansını görür", authz::canViewPerformance, EMP, 1L, true);
        check("çalışan başkasınınkini GÖREMEZ", authz::canViewPerformance, EMP, 2L, false);
        check("yönetici kendi departmanınınkini görür", authz::canViewPerformance, MGR_IT, 1L, true);
        check("yönetici başka departmanınkini GÖREMEZ", authz::canViewPerformance, MGR_IT, 3L, false);
        check("HR herkesinkini görür", authz::canViewPerformance, HR, 3L, true);
        check("Sistem Admin GÖREMEZ", authz::canViewPerformance, ADMIN, 1L, false);
        check("Sistem Admin kendini görür", authz::canViewPerformance, ADMIN, 8L, true);

        check("yönetici departman çalışanı için yazar", authz::canWritePerformance, MGR_IT, 1L, true);
        check("yönetici KENDİNİ değerlendiremez", authz::canWritePerformance, MGR_IT, 4L, false);
        check("yönetici başka departman için YAZAMAZ", authz::canWritePerformance, MGR_IT, 3L, false);
        check("HR başkası için yazar", authz::canWritePerformance, HR, 1L, true);
        check("HR KENDİNİ değerlendiremez", authz::canWritePerformance, HR, 6L, false);
        check("çalışan yazamaz", authz::canWritePerformance, EMP, 2L, false);
        check("Sistem Admin yazamaz", authz::canWritePerformance, ADMIN, 1L, false);

        check("kayıt düzenleme: yönetici kendi departmanı", authz::canEditPerformanceRecord, MGR_IT, 200L, true);
        check("kayıt düzenleme: yönetici başka departman", authz::canEditPerformanceRecord, MGR_IT, 201L, false);
        check("kayıt düzenleme: HR", authz::canEditPerformanceRecord, HR, 201L, true);
        check("kayıt düzenleme: çalışan kendi kaydını DÜZENLEYEMEZ", authz::canEditPerformanceRecord, EMP, 200L, false);
        check("kayıt düzenleme: olmayan kayıtta yönetici 403", authz::canEditPerformanceRecord, MGR_IT, 999L, false);
        check("kayıt düzenleme: olmayan kayıtta HR geçer (servis 404)", authz::canEditPerformanceRecord, HR, 999L, true);
    }

    // ===================================================================== kapalı başarısızlık
    @Test
    void failsClosedForNullAnonymousAndUnauthenticated() {
        assertEquals(false, authz.canViewEmployee(null, 1L), "authentication == null");
        assertEquals(false, authz.canViewEmployee(auth(HR), null), "kaynak id == null (HR bile)");

        Authentication anonymous = UsernamePasswordAuthenticationToken.authenticated("anonymousUser", null, List.of());
        assertEquals(false, authz.canViewEmployee(anonymous, 1L), "principal AuthenticatedEmployee değil");

        Authentication unauthenticated = UsernamePasswordAuthenticationToken.unauthenticated(HR, "gizli");
        assertEquals(false, authz.canViewEmployee(unauthenticated, 1L), "doğrulanmamış kimlik (HR bile)");
    }

    @Test
    void roleAssignmentIsImmediatelyReflectedInPermissions() {
        // Yetki kullanıcı nesnesinden türetilir; yeni bir nesne = yeni izinler (oturum yenilenince).
        AuthenticatedEmployee promoted = user(1, IT, null, RoleName.HR);
        check("EMP, HR rolü alınca tüm çalışanları görür", authz::canViewEmployee, promoted, 3L, true);
        check("terfi öncesi nesne hâlâ göremez", authz::canViewEmployee, EMP, 3L, false);
    }
}
