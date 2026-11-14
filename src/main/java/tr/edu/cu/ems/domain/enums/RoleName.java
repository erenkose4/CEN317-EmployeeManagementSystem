package tr.edu.cu.ems.domain.enums;

/**
 * Sistemdeki sabit roller (katı RBAC). Değerler DB'deki ck_roles_name kısıtıyla birebir aynıdır.
 * Yeni rol eklemek için hem bu enum hem de yeni bir Flyway migrasyonu gerekir.
 */
public enum RoleName {
    EMPLOYEE,
    DEPARTMENT_MANAGER,
    HR,
    SYSTEM_ADMIN;

    /** Spring Security'nin beklediği "ROLE_" önekli yetki adı. */
    public String authority() {
        return "ROLE_" + name();
    }
}
