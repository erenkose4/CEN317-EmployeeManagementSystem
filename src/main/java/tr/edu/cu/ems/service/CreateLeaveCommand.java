package tr.edu.cu.ems.service;

import java.time.LocalDate;
import tr.edu.cu.ems.domain.enums.LeaveType;

/** Taslak izin talebi oluşturmak için girdi. Talep sahibi buradan değil, oturumdaki kullanıcıdan gelir. */
public record CreateLeaveCommand(LeaveType leaveType, LocalDate startDate, LocalDate endDate, String reason) {
}
