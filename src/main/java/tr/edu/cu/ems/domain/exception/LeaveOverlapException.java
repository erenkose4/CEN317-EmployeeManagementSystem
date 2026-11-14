package tr.edu.cu.ems.domain.exception;

/** Aynı çalışanın beklemede/onaylı başka bir izniyle tarihler çakışıyor. */
public class LeaveOverlapException extends LeaveWorkflowException {

    private static final long serialVersionUID = 1L;

    public LeaveOverlapException(String message, Throwable cause) {
        super(message, cause);
    }

    public LeaveOverlapException(String message) {
        super(message);
    }
}
