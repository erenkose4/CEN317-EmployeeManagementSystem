package tr.edu.cu.ems.domain.exception;

/** KURAL 2: Bakiyesi yetersiz olan yıllık izin talebi TASLAK aşamasından ileri gidemez. */
public class InsufficientLeaveBalanceException extends LeaveWorkflowException {

    private static final long serialVersionUID = 1L;

    private final int available;
    private final int requested;

    public InsufficientLeaveBalanceException(int available, int requested) {
        super("Yıllık izin bakiyesi yetersiz: kalan " + available + " gün, istenen " + requested + " gün");
        this.available = available;
        this.requested = requested;
    }

    public int getAvailable() {
        return available;
    }

    public int getRequested() {
        return requested;
    }
}
