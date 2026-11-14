package tr.edu.cu.ems.security;

import java.util.Optional;

/**
 * Kapsamlı yetki kararları için "bu kaynak kime / hangi departmana ait?" sorularının
 * soyutlaması. Politika sınıfı JPA'yı bilmez; böylece kurallar veritabanı olmadan test edilebilir.
 * Kaynak yoksa {@link Optional#empty()} döner.
 */
public interface OwnershipLookup {

    /** Çalışanın bağlı olduğu departmanın id'si. */
    Optional<Long> departmentOfEmployee(Long employeeId);

    /** İzin talebini açan çalışanın id'si. */
    Optional<Long> ownerOfLeaveRequest(Long leaveRequestId);

    /** Performans kaydının ait olduğu (değerlendirilen) çalışanın id'si. */
    Optional<Long> employeeOfPerformanceRecord(Long performanceRecordId);
}
