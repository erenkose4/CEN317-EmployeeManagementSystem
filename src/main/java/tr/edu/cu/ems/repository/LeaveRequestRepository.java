package tr.edu.cu.ems.repository;

import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import tr.edu.cu.ems.domain.entity.LeaveRequest;
import tr.edu.cu.ems.domain.enums.LeaveStatus;

public interface LeaveRequestRepository extends JpaRepository<LeaveRequest, Long> {

    @EntityGraph(attributePaths = "employee")
    List<LeaveRequest> findByEmployeeIdOrderByIdDesc(Long employeeId);

    @EntityGraph(attributePaths = "employee")
    List<LeaveRequest> findByEmployeeDepartmentIdOrderByIdDesc(Long departmentId);

    @EntityGraph(attributePaths = "employee")
    List<LeaveRequest> findAllByOrderByIdDesc();

    /** Yetki kontrolü için: talebi açan çalışanın id'si. */
    @Query("select l.employee.id from LeaveRequest l where l.id = :id")
    Optional<Long> findEmployeeIdById(@Param("id") Long id);

    /**
     * Çalışanın, verilen durumlardaki (takvimi işgal eden) ve tarihleri [startDate, endDate]
     * ile kesişen diğer taleplerinin sayısı. Kullanıcıya anlaşılır hata vermek içindir; yarış
     * durumunda asıl koruma DB'deki ex_leave_requests_no_overlap kısıtıdır.
     */
    @Query("select count(l) from LeaveRequest l"
            + " where l.employee.id = :employeeId and l.id <> :excludeId and l.status in :statuses"
            + " and l.startDate <= :endDate and l.endDate >= :startDate")
    long countOverlapping(@Param("employeeId") Long employeeId,
                          @Param("startDate") LocalDate startDate,
                          @Param("endDate") LocalDate endDate,
                          @Param("statuses") Collection<LeaveStatus> statuses,
                          @Param("excludeId") Long excludeId);
}
