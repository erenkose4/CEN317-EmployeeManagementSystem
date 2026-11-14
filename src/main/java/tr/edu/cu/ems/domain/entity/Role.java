package tr.edu.cu.ems.domain.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.ManyToMany;
import jakarta.persistence.Table;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.HashSet;
import java.util.Set;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import tr.edu.cu.ems.domain.enums.RoleName;

/**
 * Rol (referans verisi). Yalnızca {@link RoleName} değerleri kadar kayıt vardır ve
 * Flyway V2 ile yüklenir; uygulama rol oluşturmaz/silmez.
 */
@Entity
@Table(name = "roles")
@Getter
@Setter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Role extends BaseEntity {

    @NotNull
    @Enumerated(EnumType.STRING)
    @Column(name = "name", nullable = false, unique = true, length = 30, updatable = false)
    private RoleName name;

    @Size(max = 200)
    @Column(name = "description", length = 200)
    private String description;

    /**
     * Ters (inverse) taraf: bu role sahip çalışanlar. SALT OKUNUR kullanın.
     * Rol atama/çıkarma yalnızca {@link Employee#getRoles()} (sahip taraf) üzerinden yapılır.
     * Büyük koleksiyonu gezmek yerine EmployeeRepository'de sorgu yazmak tercih edilmelidir.
     */
    @Setter(AccessLevel.NONE)
    @ManyToMany(mappedBy = "roles", fetch = FetchType.LAZY)
    private Set<Employee> employees = new HashSet<>();

    public Role(RoleName name, String description) {
        this.name = name;
        this.description = description;
    }
}
