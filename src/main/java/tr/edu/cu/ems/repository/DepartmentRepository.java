package tr.edu.cu.ems.repository;

import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import tr.edu.cu.ems.domain.entity.Department;

public interface DepartmentRepository extends JpaRepository<Department, Long> {

    /** Çalışanın yönettiği departmanın id'si (yönetmiyorsa boş). departments.manager_id tekildir. */
    @Query("select d.id from Department d where d.manager.id = :managerId")
    Optional<Long> findIdByManagerId(@Param("managerId") Long managerId);
}
