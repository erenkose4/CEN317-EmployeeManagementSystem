package tr.edu.cu.ems.repository;

import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import tr.edu.cu.ems.domain.entity.Role;
import tr.edu.cu.ems.domain.enums.RoleName;

public interface RoleRepository extends JpaRepository<Role, Long> {

    Optional<Role> findByName(RoleName name);
}
