package tr.edu.cu.ems.domain.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.OneToMany;
import jakarta.persistence.OneToOne;
import jakarta.persistence.Table;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.util.ArrayList;
import java.util.List;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/**
 * Departman.
 *
 * <p>İlişkiler:
 * <ul>
 *   <li>{@code employees}  : 1 — N  (Employee.department sahip taraf)</li>
 *   <li>{@code manager}    : N — 0..1 tek yönlü; DB'de bileşik FK ile "yönetici kendi
 *       departmanının çalışanı olmalı" kuralı garanti edilir.</li>
 * </ul>
 *
 * <p>Neden {@code Employee.managedDepartment} yok? Ters yöndeki lazy @OneToOne Hibernate'te
 * gerçekten lazy olamaz (null olup olmadığını öğrenmek için sorgu atar) ve her Employee
 * yüklemesinde fazladan sorguya (N+1) yol açar. Gerekirse
 * {@code DepartmentRepository.findByManagerId(...)} kullanılır.
 */
@Entity
@Table(name = "departments")
@Getter
@Setter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Department extends BaseEntity {

    @NotBlank
    @Size(max = 20)
    @Pattern(regexp = "^[A-Z0-9_]+$", message = "Departman kodu yalnızca BÜYÜK harf, rakam ve _ içerebilir")
    @Column(name = "code", nullable = false, unique = true, length = 20)
    private String code;

    @NotBlank
    @Size(max = 100)
    @Column(name = "name", nullable = false, unique = true, length = 100)
    private String name;

    @Size(max = 500)
    @Column(name = "description", length = 500)
    private String description;

    /** Departman yöneticisi (isteğe bağlı). Bir çalışan en fazla bir departmanı yönetebilir. */
    @Setter(AccessLevel.NONE)
    @OneToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "manager_id", unique = true)
    private Employee manager;

    @Setter(AccessLevel.NONE)
    @OneToMany(mappedBy = "department")
    private List<Employee> employees = new ArrayList<>();

    public Department(String code, String name) {
        this.code = code;
        this.name = name;
    }

    /**
     * Çalışanı bu departmana bağlar (iki yönü birlikte günceller).
     * Çalışanı başka departmana taşımak için yeni departmanın bu metodu çağrılır.
     */
    public void addEmployee(Employee employee) {
        employee.setDepartment(this);
        employees.add(employee);
    }

    /**
     * Yöneticiyi atar; {@code null} verilirse yönetici kaldırılır.
     * Aday, bu departmanın çalışanı olmak zorundadır (DB aynı kuralı bileşik FK ile de uygular).
     */
    public void assignManager(Employee candidate) {
        if (candidate != null && !this.equals(candidate.getDepartment())) {
            throw new IllegalArgumentException(
                    "Yönetici, atandığı departmanın çalışanı olmalıdır: departman=" + code);
        }
        this.manager = candidate;
    }
}
