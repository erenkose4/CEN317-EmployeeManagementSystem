package tr.edu.cu.ems.security;

import java.util.Optional;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import tr.edu.cu.ems.repository.EmployeeRepository;
import tr.edu.cu.ems.repository.LeaveRequestRepository;
import tr.edu.cu.ems.repository.PerformanceRecordRepository;

/** {@link OwnershipLookup}'ın JPA gerçeklemesi: her soru tek bir hafif skaler sorgudur. */
@Component
@Transactional(readOnly = true)
public class JpaOwnershipLookup implements OwnershipLookup {

    private final EmployeeRepository employees;
    private final LeaveRequestRepository leaveRequests;
    private final PerformanceRecordRepository performanceRecords;

    public JpaOwnershipLookup(EmployeeRepository employees,
                              LeaveRequestRepository leaveRequests,
                              PerformanceRecordRepository performanceRecords) {
        this.employees = employees;
        this.leaveRequests = leaveRequests;
        this.performanceRecords = performanceRecords;
    }

    @Override
    public Optional<Long> departmentOfEmployee(Long employeeId) {
        return employees.findDepartmentIdById(employeeId);
    }

    @Override
    public Optional<Long> ownerOfLeaveRequest(Long leaveRequestId) {
        return leaveRequests.findEmployeeIdById(leaveRequestId);
    }

    @Override
    public Optional<Long> employeeOfPerformanceRecord(Long performanceRecordId) {
        return performanceRecords.findEmployeeIdById(performanceRecordId);
    }
}
