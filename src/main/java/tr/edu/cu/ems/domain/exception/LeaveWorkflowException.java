package tr.edu.cu.ems.domain.exception;

/**
 * İzin iş akışı kurallarının ihlali için temel istisna (çalışma zamanı istisnasıdır;
 * fırlatıldığında @Transactional işlem GERİ ALINIR, yani yarım güncelleme kalmaz).
 *
 * <pre>
 * Alt sınıf                              | Anlamı                                          | Önerilen HTTP
 * ---------------------------------------+-------------------------------------------------+--------------
 * LeaveRequestNotFoundException          | talep yok                                       | 404
 * LeaveAuthorityException                | kişi bu işlemi bu talepte yapamaz               | 403
 * SelfApprovalException                  | kişi kendi talebini onaylamaya/reddetmeye çalıştı | 403
 * IllegalLeaveTransitionException        | mevcut durumda bu olay geçersiz                 | 409
 * LeaveConcurrentModificationException   | eşzamanlı değişiklik (optimistic lock)          | 409
 * LeaveOverlapException                  | aynı çalışanın izin tarihleri çakışıyor         | 409
 * InsufficientLeaveBalanceException      | yıllık izin bakiyesi yetersiz                   | 422
 * InvalidLeaveRequestException           | geçersiz tarih/alan                             | 422
 * </pre>
 * HTTP eşlemesi web katmanındaki bir @RestControllerAdvice'ta yapılır (sonraki adım).
 */
public abstract class LeaveWorkflowException extends RuntimeException {

    private static final long serialVersionUID = 1L;

    protected LeaveWorkflowException(String message) {
        super(message);
    }

    protected LeaveWorkflowException(String message, Throwable cause) {
        super(message, cause);
    }
}
