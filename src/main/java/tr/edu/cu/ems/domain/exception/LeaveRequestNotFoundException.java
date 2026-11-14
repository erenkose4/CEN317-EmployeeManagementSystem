package tr.edu.cu.ems.domain.exception;


public class LeaveRequestNotFoundException extends LeaveWorkflowException {

    private static final long serialVersionUID = 1L;

    public LeaveRequestNotFoundException(Long leaveRequestId) {
        super("İzin talebi bulunamadı: " + leaveRequestId);
    }
}
