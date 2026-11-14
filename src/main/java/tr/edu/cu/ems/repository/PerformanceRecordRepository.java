package tr.edu.cu.ems.repository;

import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import tr.edu.cu.ems.domain.entity.PerformanceRecord;

public interface PerformanceRecordRepository extends JpaRepository<PerformanceRecord, Long> {

    /** Yetki kontrolü için: kaydın ait olduğu (değerlendirilen) çalışanın id'si. */
    @Query("select p.employee.id from PerformanceRecord p where p.id = :id")
    Optional<Long> findEmployeeIdById(@Param("id") Long id);
}
