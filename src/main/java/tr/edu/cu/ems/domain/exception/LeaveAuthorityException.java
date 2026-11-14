package tr.edu.cu.ems.domain.exception;

/** İşlemi yapan kişi, bu talep üzerinde bu işlemi yapmaya yetkili değil (ör. başka departmanın yöneticisi). */
public class LeaveAuthorityException extends LeaveWorkflowException {

    private static final long serialVersionUID = 1L;

    public LeaveAuthorityException(String message) {
        super(message);
    }
}
