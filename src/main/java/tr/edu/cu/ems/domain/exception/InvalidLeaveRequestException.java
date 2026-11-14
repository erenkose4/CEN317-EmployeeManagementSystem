package tr.edu.cu.ems.domain.exception;


public class InvalidLeaveRequestException extends LeaveWorkflowException {

    private static final long serialVersionUID = 1L;

    public InvalidLeaveRequestException(String message) {
        super(message);
    }
}
