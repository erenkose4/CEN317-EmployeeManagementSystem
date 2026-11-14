package tr.edu.cu.ems.domain.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.JoinTable;
import jakarta.persistence.ManyToMany;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.OneToMany;
import jakarta.persistence.Table;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import tr.edu.cu.ems.domain.enums.EmploymentStatus;
import tr.edu.cu.ems.domain.enums.RoleName;
import tr.edu.cu.ems.domain.exception.InsufficientLeaveBalanceException;

/**
 * Çalışan; aynı zamanda sisteme giriş yapan kullanıcıdır (kimlik bilgileri bu tabloda).
 *
 * <p>İlişkiler:
 * <ul>
 *   <li>{@code department}         : N — 1  (zorunlu, sahip taraf)</li>
 *   <li>{@code roles}              : N — M  (employee_roles bağlantı tablosu, sahip taraf)</li>
 *   <li>{@code leaveRequests}      : 1 — N  (LeaveRequest.employee = talebi açan; ters taraf)</li>
 *   <li>{@code performanceRecords} : 1 — N  (PerformanceRecord.employee = değerlendirilen; ters taraf)</li>
 * </ul>
 * Tüm ilişkiler LAZY'dir; hiçbirinde cascade REMOVE/orphanRemoval yoktur çünkü izin ve
 * performans geçmişi silinmemelidir (DB tarafında da ON DELETE RESTRICT).
 */
@Entity
@Table(name = "employees")
@Getter
@Setter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Employee extends BaseEntity {

    @NotBlank
    @Size(max = 20)
    @Column(name = "employee_number", nullable = false, unique = true, length = 20, updatable = false)
    private String employeeNumber;

    @NotBlank
    @Size(max = 80)
    @Column(name = "first_name", nullable = false, length = 80)
    private String firstName;

    @NotBlank
    @Size(max = 80)
    @Column(name = "last_name", nullable = false, length = 80)
    private String lastName;

    /** Servis katmanı e-postayı küçük harfe çevirerek kaydetmelidir (DB'de lower(email) tekil indeks var). */
    @NotBlank
    @Email
    @Size(max = 255)
    @Column(name = "email", nullable = false, length = 255)
    private String email;

    /** BCrypt/Argon2 özeti. DTO'lara ve loglara ASLA taşınmamalıdır. */
    @NotBlank
    @Size(max = 255)
    @Column(name = "password_hash", nullable = false, length = 255)
    private String passwordHash;

    @NotBlank
    @Size(max = 100)
    @Column(name = "job_title", nullable = false, length = 100)
    private String jobTitle;

    @NotNull
    @Column(name = "hire_date", nullable = false)
    private LocalDate hireDate;

    /** Yalnızca status == TERMINATED iken dolu olmalıdır (DB kısıtı: ck_employees_termination_status). */
    @Column(name = "termination_date")
    private LocalDate terminationDate;

    @NotNull
    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 20)
    private EmploymentStatus status = EmploymentStatus.ACTIVE;

    /** Aylık brüt maaş (TL). Hassas veri: yalnızca HR ve kendisi görebilmelidir. */
    @NotNull
    @Positive
    @Digits(integer = 10, fraction = 2)
    @Column(name = "salary", nullable = false, precision = 12, scale = 2)
    private BigDecimal salary;

    /**
     * Kalan yıllık izin günü. Türetilmiş değeri saklamanın bedeli: onay sırasında bu alan ile
     * LeaveRequest durumu AYNI transaction'da güncellenmelidir. Varsayılan 14 gün örnek şirket başlangıç bakiyesidir;
     * mevzuata göre otomatik hak hesabı yapılmaz.
     */
    @Min(0)
    @Column(name = "annual_leave_balance", nullable = false)
    private int annualLeaveBalance = 14;

    @Column(name = "auth_version", nullable = false)
    private long authVersion;

    // ------------------------------------------------------------------ ilişkiler

    @NotNull
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "department_id", nullable = false)
    private Department department;

    @Setter(AccessLevel.NONE)
    @ManyToMany(fetch = FetchType.LAZY)
    @JoinTable(
            name = "employee_roles",
            joinColumns = @JoinColumn(name = "employee_id"),
            inverseJoinColumns = @JoinColumn(name = "role_id"))
    private Set<Role> roles = new HashSet<>();

    @Setter(AccessLevel.NONE)
    @OneToMany(mappedBy = "employee")
    private List<LeaveRequest> leaveRequests = new ArrayList<>();

    @Setter(AccessLevel.NONE)
    @OneToMany(mappedBy = "employee")
    private List<PerformanceRecord> performanceRecords = new ArrayList<>();

    // ------------------------------------------------------------------ yardımcılar

    public Employee(String employeeNumber, String firstName, String lastName, String email,
                    String passwordHash, String jobTitle, Department department,
                    LocalDate hireDate, BigDecimal salary) {
        this.employeeNumber = employeeNumber;
        this.firstName = firstName;
        this.lastName = lastName;
        this.email = email;
        this.passwordHash = passwordHash;
        this.jobTitle = jobTitle;
        this.department = department;
        this.hireDate = hireDate;
        this.salary = salary;
    }

    public String getFullName() {
        return firstName + " " + lastName;
    }

    public void addRole(Role role) {
        roles.add(role);
    }

    public void removeRole(Role role) {
        roles.remove(role);
    }

    /**
     * Yıllık izin günlerini bakiyeden düşer (rezerve eder). Bakiye yetersizse hiçbir şeyi
     * DEĞİŞTİRMEDEN {@link InsufficientLeaveBalanceException} fırlatır. DB'de de
     * ck_employees_leave_balance (>= 0) son savunmadır.
     */
    public void reserveLeaveDays(int days) {
        if (days > annualLeaveBalance) {
            throw new InsufficientLeaveBalanceException(annualLeaveBalance, days);
        }
        this.annualLeaveBalance -= days;
    }

    /** Reddedilen/iptal edilen talebin rezerve ettiği günleri bakiyeye iade eder. */
    public void releaseLeaveDays(int days) {
        this.annualLeaveBalance += days;
    }

    public boolean hasRole(RoleName roleName) {
        return roles.stream().anyMatch(r -> r.getName() == roleName);
    }
}
