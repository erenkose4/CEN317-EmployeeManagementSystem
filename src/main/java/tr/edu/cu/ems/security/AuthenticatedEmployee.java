package tr.edu.cu.ems.security;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.EnumSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import org.springframework.security.core.CredentialsContainer;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.userdetails.UserDetails;
import tr.edu.cu.ems.domain.entity.Employee;
import tr.edu.cu.ems.domain.enums.EmploymentStatus;
import tr.edu.cu.ems.domain.enums.RoleName;

/**
 * Oturum açmış kullanıcı (ASP.NET'teki ClaimsPrincipal karşılığı). Kimliğin yanında
 * yetki kararları için gereken bilgileri DB'ye gitmeden taşır:
 * departmanı, gerçekten YÖNETTİĞİ departman ve matristen türetilmiş izinleri.
 *
 * <p>Authorities = roller ({@code ROLE_HR}) + izinler ({@code SALARY_READ_ALL}).
 * Endpoint'ler izinlere bakar; roller yalnızca bilgi/arayüz içindir.
 */
public final class AuthenticatedEmployee implements UserDetails, CredentialsContainer {

    private static final long serialVersionUID = 1L;

    private final Long employeeId;
    private final String email;
    private final String fullName;
    private final Long departmentId;
    private final Long managedDepartmentId;
    private final Set<RoleName> roles;
    private final Set<Permission> permissions;
    private final List<GrantedAuthority> authorities;
    private final boolean enabled;
    private String passwordHash;
    private long authVersion;

    public long getAuthVersion() { return authVersion; }

    private AuthenticatedEmployee(Long employeeId, String email, String passwordHash, String fullName,
                                  Long departmentId, Long managedDepartmentId,
                                  Collection<RoleName> assignedRoles, boolean enabled) {
        this.employeeId = Objects.requireNonNull(employeeId, "employeeId");
        this.email = Objects.requireNonNull(email, "email");
        this.passwordHash = passwordHash;
        this.fullName = fullName;
        this.departmentId = departmentId;
        this.managedDepartmentId = managedDepartmentId;
        this.enabled = enabled;

        // EMPLOYEE tabanı her zaman vardır (bkz. RolePermissionMatrix.permissionsOf).
        Set<RoleName> effectiveRoles = EnumSet.of(RoleName.EMPLOYEE);
        effectiveRoles.addAll(assignedRoles);
        this.roles = Collections.unmodifiableSet(effectiveRoles);
        this.permissions = RolePermissionMatrix.permissionsOf(effectiveRoles);

        List<GrantedAuthority> granted = new ArrayList<>();
        effectiveRoles.forEach(r -> granted.add(new SimpleGrantedAuthority(r.authority())));
        permissions.forEach(p -> granted.add(new SimpleGrantedAuthority(p.name())));
        this.authorities = Collections.unmodifiableList(granted);
    }

    /**
     * Entity'den oluşturur. Yalnızca ACTIVE çalışanlar oturum açabilir; askıya alınmış veya
     * işten çıkarılmış hesaplar için {@code isEnabled() == false} olur ve kimlik doğrulama reddedilir.
     * Çağıran, Employee.roles ve department'ın yüklü (açık oturum/transaction) olmasını sağlar.
     */
    public static AuthenticatedEmployee from(Employee employee, Long managedDepartmentId) {
        List<RoleName> assigned = employee.getRoles().stream().map(r -> r.getName()).toList();
        AuthenticatedEmployee principal = of(employee.getId(), employee.getEmail(), employee.getPasswordHash(), employee.getFullName(),
                employee.getDepartment().getId(), managedDepartmentId, assigned,
                employee.getStatus() == EmploymentStatus.ACTIVE);
        principal.authVersion = employee.getAuthVersion();
        return principal;
    }

    /** Doğrudan değerlerle oluşturur (testler için de kullanılır). */
    public static AuthenticatedEmployee of(Long employeeId, String email, String passwordHash, String fullName,
                                           Long departmentId, Long managedDepartmentId,
                                           Collection<RoleName> assignedRoles, boolean enabled) {
        return new AuthenticatedEmployee(employeeId, email, passwordHash, fullName,
                departmentId, managedDepartmentId, assignedRoles, enabled);
    }

    // ------------------------------------------------------------------ yetki sorguları

    public boolean has(Permission permission) {
        return permissions.contains(permission);
    }

    public boolean isSelf(Long otherEmployeeId) {
        return Objects.equals(employeeId, otherEmployeeId);
    }

    /** Kullanıcı bu departmanın KAYITLI yöneticisi mi? (Rol tek başına yetmez.) */
    public boolean managesDepartment(Long otherDepartmentId) {
        return managedDepartmentId != null && managedDepartmentId.equals(otherDepartmentId);
    }

    // ------------------------------------------------------------------ erişimciler

    public Long getEmployeeId() {
        return employeeId;
    }

    public String getFullName() {
        return fullName;
    }

    public Long getDepartmentId() {
        return departmentId;
    }

    public Long getManagedDepartmentId() {
        return managedDepartmentId;
    }

    public Set<RoleName> getRoles() {
        return roles;
    }

    public Set<Permission> getPermissions() {
        return permissions;
    }

    // ------------------------------------------------------------------ UserDetails

    @Override
    public Collection<? extends GrantedAuthority> getAuthorities() {
        return authorities;
    }

    @Override
    public String getPassword() {
        return passwordHash;
    }

    @Override
    public String getUsername() {
        return email;
    }

    @Override
    public boolean isEnabled() {
        return enabled;
    }

    /** Doğrulamadan sonra parola özetini bellekten siler. */
    @Override
    public void eraseCredentials() {
        this.passwordHash = null;
    }

    @Override
    public boolean equals(Object o) {
        return o instanceof AuthenticatedEmployee other && employeeId.equals(other.employeeId);
    }

    @Override
    public int hashCode() {
        return employeeId.hashCode();
    }

    @Override
    public String toString() {
        return "AuthenticatedEmployee#" + employeeId; // parola/e-posta loglara sızmasın
    }
}
