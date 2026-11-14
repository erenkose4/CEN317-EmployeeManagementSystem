package tr.edu.cu.ems.domain.workflow;

/**
 * Bir geçişin hedefini veya geçerliliğini etkileyen, talebin kendisinden türetilemeyen
 * bağlam bilgisi. Durum makinesi saf kalsın diye (DB/saat bilmez) çağıran taraf hesaplar.
 *
 * @param managerStageRequired SUBMIT için: talep sahibinin onaylayabileceği, kendisinden başka
 *                             ve aktif bir departman yöneticisi var mı? Yoksa yönetici adımı atlanır.
 * @param leaveAlreadyStarted  CANCEL için: izin başlangıç tarihi geldi/geçti mi?
 */
public record TransitionContext(boolean managerStageRequired, boolean leaveAlreadyStarted) {

    /** Bağlam gerektirmeyen olaylar için. */
    public static final TransitionContext NONE = new TransitionContext(false, false);

    public static TransitionContext forSubmit(boolean managerStageRequired) {
        return new TransitionContext(managerStageRequired, false);
    }

    public static TransitionContext forCancel(boolean leaveAlreadyStarted) {
        return new TransitionContext(false, leaveAlreadyStarted);
    }
}
