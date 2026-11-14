package tr.edu.cu.ems.web.dto;

import java.util.Set;
import tr.edu.cu.ems.domain.enums.RoleName;
import tr.edu.cu.ems.security.AuthenticatedEmployee;
import tr.edu.cu.ems.security.Permission;

/**
 * Oturum açan kullanıcının bilgisi. Arayüz menü/butonları bu izin listesine göre gösterip
 * gizleyebilir; ANCAK bu yalnızca kullanıcı deneyimidir, güvenliği sunucudaki
 * {@code @PreAuthorize} kuralları sağlar.
 */
public record MeResponse(
        Long id,
        String email,
        String fullName,
        Long departmentId,
        Long managedDepartmentId,
        Set<RoleName> roles,
        Set<Permission> permissions) {

    public static MeResponse from(AuthenticatedEmployee me) {
        return new MeResponse(me.getEmployeeId(), me.getUsername(), me.getFullName(),
                me.getDepartmentId(), me.getManagedDepartmentId(), me.getRoles(), me.getPermissions());
    }
}
