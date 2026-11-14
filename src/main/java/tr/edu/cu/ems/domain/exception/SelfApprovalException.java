package tr.edu.cu.ems.domain.exception;

/** KURAL 1: Hiç kimse kendi izin talebini onaylayamaz/reddedemez. */
public class SelfApprovalException extends LeaveWorkflowException {

    private static final long serialVersionUID = 1L;

    private final Long employeeId;

    public SelfApprovalException(Long employeeId, Long leaveRequestId) {
        super("Kişi kendi izin talebini onaylayamaz veya reddedemez (talep: " + leaveRequestId + ")");
        this.employeeId = employeeId;
    }

    public Long getEmployeeId() {
        return employeeId;
    }
}
