package tr.edu.cu.ems.domain.exception;

/** Durum makinesinde mevcut durum için tanımlı olmayan (veya koruma koşulu sağlanmayan) geçiş. */
public class IllegalLeaveTransitionException extends LeaveWorkflowException {

    private static final long serialVersionUID = 1L;

    private final String from;
    private final String event;

    public IllegalLeaveTransitionException(Enum<?> from, Enum<?> event) {
        super("Geçersiz geçiş: " + from + " durumunda " + event + " olayı uygulanamaz");
        this.from = from.name();
        this.event = event.name();
    }

    public IllegalLeaveTransitionException(Enum<?> from, Enum<?> event, String reason) {
        super("Geçersiz geçiş: " + from + " durumunda " + event + " olayı uygulanamaz (" + reason + ")");
        this.from = from.name();
        this.event = event.name();
    }

    public String getFrom() {
        return from;
    }

    public String getEvent() {
        return event;
    }
}
