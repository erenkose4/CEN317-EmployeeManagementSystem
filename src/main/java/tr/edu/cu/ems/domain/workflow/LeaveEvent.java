package tr.edu.cu.ems.domain.workflow;

/** İzin talebinin durumunu değiştiren olaylar (durum makinesinin girdileri). */
public enum LeaveEvent {
    /** Çalışan taslağı onaya gönderir. */
    SUBMIT,
    /** Departman yöneticisi 1. kademede onaylar. */
    MANAGER_APPROVE,
    /** Departman yöneticisi 1. kademede reddeder. */
    MANAGER_REJECT,
    /** İK 2. (son) kademede onaylar. */
    HR_APPROVE,
    /** İK 2. kademede reddeder. */
    HR_REJECT,
    /** Talep sahibi iptal eder. */
    CANCEL
}
