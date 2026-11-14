package tr.edu.cu.ems.security;

import java.util.Locale;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tr.edu.cu.ems.domain.entity.Employee;
import tr.edu.cu.ems.repository.DepartmentRepository;
import tr.edu.cu.ems.repository.EmployeeRepository;

/**
 * Kimlik doğrulama için kullanıcıyı yükler (ASP.NET Identity'deki UserManager/UserStore karşılığı).
 * Oturum açan kişinin rolleri ve GERÇEKTEN yönettiği departman tek seferde okunur.
 */
@Service
public class EmployeeUserDetailsService implements UserDetailsService {

    private final EmployeeRepository employees;
    private final DepartmentRepository departments;

    public EmployeeUserDetailsService(EmployeeRepository employees, DepartmentRepository departments) {
        this.employees = employees;
        this.departments = departments;
    }

    @Override
    @Transactional(readOnly = true)
    public UserDetails loadUserByUsername(String username) throws UsernameNotFoundException {
        // Locale.ROOT şart: Türkçe yerelde "INFO".toLowerCase() "ınfo" (noktasız ı) üretir
        // ve e-posta eşleşmesi sessizce bozulur.
        String email = username == null ? "" : username.trim().toLowerCase(Locale.ROOT);

        Employee employee = employees.findWithRolesByEmail(email)
                .orElseThrow(() -> new UsernameNotFoundException("Kullanıcı bulunamadı"));
        Long managedDepartmentId = departments.findIdByManagerId(employee.getId()).orElse(null);

        return AuthenticatedEmployee.from(employee, managedDepartmentId);
    }
}
