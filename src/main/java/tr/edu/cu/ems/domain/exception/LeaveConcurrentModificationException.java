package tr.edu.cu.ems.domain.exception;

/**
 * KURAL 3: İyimser kilit (@Version) çakışması. Aynı talebe eşzamanlı iki işlem geldiğinde
 * ilki kaydedilir, İKİNCİSİ bu istisnayı alır ve hiçbir değişiklik uygulanmaz.
 */
public class LeaveConcurrentModificationException extends LeaveWorkflowException {

    private static final long serialVersionUID = 1L;

    public LeaveConcurrentModificationException(Long leaveRequestId, Throwable cause) {
        super("İzin talebi (" + leaveRequestId + ") aynı anda başka bir işlem tarafından değiştirildi; "
                + "lütfen kaydı yenileyip tekrar deneyin", cause);
    }
}
