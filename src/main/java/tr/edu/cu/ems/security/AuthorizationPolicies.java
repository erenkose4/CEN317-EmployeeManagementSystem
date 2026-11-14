package tr.edu.cu.ems.security;

import java.util.Optional;
import java.util.function.Predicate;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Component;

import static tr.edu.cu.ems.security.Permission.*;

/**
 * Kapsamlı (kaynak tabanlı) yetki kuralları. SpEL'de {@code @authz} adıyla çağrılır
 * (bkz. {@link Policies}); ASP.NET'teki resource-based {@code IAuthorizationHandler} karşılığıdır.
 *
 * <p>Tüm kurallar şu ilkelere uyar:
 * <ul>
 *   <li><b>Kapalı başarısızlık (fail-closed):</b> kimlik doğrulanmamış, anonim, beklenmedik
 *       principal türü veya {@code null} kaynak id'si → her zaman {@code false}.</li>
 *   <li><b>İzin + kapsam:</b> önce matristen gelen izin, sonra kaynağın sahibi/departmanı.</li>
 *   <li><b>Kaynak bulunamazsa:</b> yalnızca "T (tümü)" kapsamlı izne sahip kullanıcı geçirilir
 *       (servis 404 döner); diğerleri 403 alır. Böylece yetkisiz kullanıcı, kaynağın
 *       var olup olmadığını bu uç noktalardan öğrenemez.</li>
 *   <li><b>Kendisi hariç:</b> onay, değerlendirme, maaş ve hesap değişikliklerinde kişi kendi kaydı
 *       üzerinde işlem yapamaz.</li>
 * </ul>
 * Metotlar durumsuzdur; DB erişimi yalnızca {@link OwnershipLookup} üzerindendir.
 */
@Component("authz")
public class AuthorizationPolicies {

    private final OwnershipLookup lookup;

    public AuthorizationPolicies(OwnershipLookup lookup) {
        this.lookup = lookup;
    }

    // ===================================================================== çalışan / maaş / hesap

    /** Kendisi, yönettiği departmanın çalışanı (maaşsız görünüm) veya HR. */
    public boolean canViewEmployee(Authentication authentication, Long employeeId) {
        return decide(authentication, employeeId, me ->
                (me.isSelf(employeeId) && me.has(PROFILE_READ_OWN))
                        || me.has(EMPLOYEE_READ_ALL)
                        || (me.has(EMPLOYEE_READ_DEPARTMENT) && managesDepartmentOfEmployee(me, employeeId)));
    }

    /** Maaş: yalnızca kendisi veya HR. Departman yöneticisi ve Sistem Admin göremez. */
    public boolean canViewSalary(Authentication authentication, Long employeeId) {
        return decide(authentication, employeeId, me ->
                (me.isSelf(employeeId) && me.has(SALARY_READ_OWN)) || me.has(SALARY_READ_ALL));
    }

    /** Maaş güncelleme: HR, kendisi hariç. */
    public boolean canUpdateSalary(Authentication authentication, Long employeeId) {
        return decide(authentication, employeeId, me -> me.has(SALARY_UPDATE) && !me.isSelf(employeeId));
    }

    /** İşten çıkarma: HR, kendisi hariç. */
    public boolean canTerminateEmployee(Authentication authentication, Long employeeId) {
        return decide(authentication, employeeId, me -> me.has(EMPLOYEE_TERMINATE) && !me.isSelf(employeeId));
    }

    /** Rol atama: Sistem Admin, kendisi hariç (kendi yetkisini yükseltemez). */
    public boolean canAssignRoles(Authentication authentication, Long employeeId) {
        return decide(authentication, employeeId, me -> me.has(ROLE_ASSIGN) && !me.isSelf(employeeId));
    }

    /** Hesabı aktif/askıya alma: Sistem Admin, kendisi hariç (kendini kilitleyemez). */
    public boolean canChangeAccountStatus(Authentication authentication, Long employeeId) {
        return decide(authentication, employeeId, me -> me.has(ACCOUNT_STATUS_MANAGE) && !me.isSelf(employeeId));
    }

    public boolean canGrantLeave(Authentication authentication, Long employeeId) {
        return decide(authentication, employeeId, me -> me.has(EMPLOYEE_UPDATE) && !me.isSelf(employeeId));
    }

    // ===================================================================== departman kapsamı

    public boolean canAccessDepartmentEmployees(Authentication authentication, Long departmentId) {
        return decide(authentication, departmentId, me ->
                me.has(EMPLOYEE_READ_ALL)
                        || (me.has(EMPLOYEE_READ_DEPARTMENT) && me.managesDepartment(departmentId)));
    }

    public boolean canAccessDepartmentLeaves(Authentication authentication, Long departmentId) {
        return decide(authentication, departmentId, me ->
                me.has(LEAVE_READ_ALL)
                        || (me.has(LEAVE_READ_DEPARTMENT) && me.managesDepartment(departmentId)));
    }

    public boolean canAccessDepartmentReport(Authentication authentication, Long departmentId) {
        return decide(authentication, departmentId, me ->
                me.has(REPORT_COMPANY)
                        || (me.has(REPORT_DEPARTMENT) && me.managesDepartment(departmentId)));
    }

    // ===================================================================== izin talebi

    /** Talep sahibi, sahibinin departman yöneticisi veya HR. */
    public boolean canViewLeave(Authentication authentication, Long leaveRequestId) {
        return decide(authentication, leaveRequestId, me -> {
            if (me.has(LEAVE_READ_ALL)) {
                return true;
            }
            Optional<Long> owner = lookup.ownerOfLeaveRequest(leaveRequestId);
            if (owner.isEmpty()) {
                return false;
            }
            return (me.isSelf(owner.get()) && me.has(LEAVE_READ_OWN))
                    || (me.has(LEAVE_READ_DEPARTMENT) && managesDepartmentOfEmployee(me, owner.get()));
        });
    }

    /** İptal: yalnızca talebi açan kişi. (Hangi durumdayken iptal edilebileceği workflow kuralıdır.) */
    public boolean canCancelLeave(Authentication authentication, Long leaveRequestId) {
        return decide(authentication, leaveRequestId, me ->
                me.has(LEAVE_CANCEL_OWN)
                        && lookup.ownerOfLeaveRequest(leaveRequestId).filter(me::isSelf).isPresent());
    }

    /**
     * 1. kademe karar: talep sahibinin departmanının KAYITLI yöneticisi ve talep sahibi kendisi değil.
     * (Durumun PENDING_MANAGER_APPROVAL olması workflow servisinin kuralıdır.)
     */
    public boolean canDecideLeaveAsManager(Authentication authentication, Long leaveRequestId) {
        return decide(authentication, leaveRequestId, me -> {
            if (!me.has(LEAVE_DECIDE_MANAGER)) {
                return false;
            }
            Optional<Long> owner = lookup.ownerOfLeaveRequest(leaveRequestId);
            return owner.isPresent()
                    && !me.isSelf(owner.get())
                    && managesDepartmentOfEmployee(me, owner.get());
        });
    }

    /** 2. kademe karar: HR, kendi talebi hariç. Kaynak yoksa HR geçer (servis 404 döner). */
    public boolean canDecideLeaveAsHr(Authentication authentication, Long leaveRequestId) {
        return decide(authentication, leaveRequestId, me -> {
            if (!me.has(LEAVE_DECIDE_HR)) {
                return false;
            }
            Optional<Long> owner = lookup.ownerOfLeaveRequest(leaveRequestId);
            return owner.isEmpty() || !me.isSelf(owner.get());
        });
    }

    // ===================================================================== performans

    public boolean canViewPerformance(Authentication authentication, Long employeeId) {
        return decide(authentication, employeeId, me ->
                (me.isSelf(employeeId) && me.has(PERFORMANCE_READ_OWN))
                        || me.has(PERFORMANCE_READ_ALL)
                        || (me.has(PERFORMANCE_READ_DEPARTMENT) && managesDepartmentOfEmployee(me, employeeId)));
    }

    /** Kayıt oluşturma: HR veya çalışanın departman yöneticisi; kimse kendisini değerlendiremez. */
    public boolean canWritePerformance(Authentication authentication, Long employeeId) {
        return decide(authentication, employeeId, me -> canWritePerformanceFor(me, employeeId));
    }

    /** Mevcut kaydı düzenleme: kaydın ait olduğu çalışan üzerinden aynı kural. */
    public boolean canEditPerformanceRecord(Authentication authentication, Long performanceRecordId) {
        return decide(authentication, performanceRecordId, me -> {
            Optional<Long> employee = lookup.employeeOfPerformanceRecord(performanceRecordId);
            return employee.isEmpty() ? me.has(PERFORMANCE_WRITE_ALL) : canWritePerformanceFor(me, employee.get());
        });
    }

    // ===================================================================== yardımcılar

    private boolean canWritePerformanceFor(AuthenticatedEmployee me, Long employeeId) {
        if (me.isSelf(employeeId)) {
            return false;
        }
        return me.has(PERFORMANCE_WRITE_ALL)
                || (me.has(PERFORMANCE_WRITE_DEPARTMENT) && managesDepartmentOfEmployee(me, employeeId));
    }

    private boolean managesDepartmentOfEmployee(AuthenticatedEmployee me, Long employeeId) {
        return lookup.departmentOfEmployee(employeeId).map(me::managesDepartment).orElse(false);
    }

    /** Ortak kapı: kimlik doğrulanmış AuthenticatedEmployee + null olmayan kaynak id'si; aksi halde reddet. */
    private static boolean decide(Authentication authentication, Long resourceId,
                                  Predicate<AuthenticatedEmployee> rule) {
        if (resourceId == null
                || authentication == null
                || !authentication.isAuthenticated()
                || !(authentication.getPrincipal() instanceof AuthenticatedEmployee me)) {
            return false;
        }
        return rule.test(me);
    }
}
