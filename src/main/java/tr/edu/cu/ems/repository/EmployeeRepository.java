package tr.edu.cu.ems.repository;

import java.util.Optional;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import tr.edu.cu.ems.domain.entity.Employee;

public interface EmployeeRepository extends JpaRepository<Employee, Long> {

    /**
     * Giriş için: e-posta büyük/küçük harfe duyarsız aranır (DB'deki lower(email) tekil indeksiyle
     * uyumlu) ve roller/departman tek sorguda yüklenir (open-in-view kapalı olduğundan lazy
     * erişim transaction dışında patlardı).
     */
    @EntityGraph(attributePaths = {"roles", "department"})
    @Query("select e from Employee e where lower(e.email) = lower(:email)")
    Optional<Employee> findWithRolesByEmail(@Param("email") String email);

    /** Yetki kontrolü için hafif sorgu: yalnızca departman id'si (entity yüklenmez). */
    @Query("select e.department.id from Employee e where e.id = :id")
    Optional<Long> findDepartmentIdById(@Param("id") Long id);
}
