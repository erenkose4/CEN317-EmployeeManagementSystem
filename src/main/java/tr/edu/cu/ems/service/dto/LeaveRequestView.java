package tr.edu.cu.ems.service.dto;

import java.time.Instant;
import java.time.LocalDate;
import tr.edu.cu.ems.domain.entity.Employee;
import tr.edu.cu.ems.domain.entity.LeaveRequest;
import tr.edu.cu.ems.domain.enums.LeaveStatus;
import tr.edu.cu.ems.domain.enums.LeaveType;

/**
 * İzin talebinin dışarıya verilen salt-okunur görünümü. Service transaction'ı İÇİNDE oluşturulur;
 * böylece controller katmanına lazy yüklenen entity sızmaz (open-in-view kapalıdır).
 * {@code version}, istemcinin güncel kaydı gördüğünü doğrulaması (ETag/If-Match) için kullanılabilir.
 */
public record LeaveRequestView(
        Long id,
        Long employeeId,
        LeaveType leaveType,
        LocalDate startDate,
        LocalDate endDate,
        int totalDays,
        String reason,
        LeaveStatus status,
        Instant submittedAt,
        Long managerReviewerId,
        Instant managerReviewedAt,
        String managerComment,
        Long hrReviewerId,
        Instant hrReviewedAt,
        String hrComment,
        Long version,
        String employeeName) {

    public static LeaveRequestView from(LeaveRequest r) {
        return new LeaveRequestView(r.getId(), r.getEmployee().getId(), r.getLeaveType(),
                r.getStartDate(), r.getEndDate(), r.getTotalDays(), r.getReason(), r.getStatus(),
                r.getSubmittedAt(), idOf(r.getManagerReviewer()), r.getManagerReviewedAt(), r.getManagerComment(),
                idOf(r.getHrReviewer()), r.getHrReviewedAt(), r.getHrComment(), r.getVersion(), r.getEmployee().getFullName());
    }

    private static Long idOf(Employee employee) {
        return employee == null ? null : employee.getId();
    }
}
