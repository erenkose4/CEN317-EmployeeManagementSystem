package tr.edu.cu.ems.domain.workflow;

import static tr.edu.cu.ems.domain.enums.LeaveStatus.*;
import static tr.edu.cu.ems.domain.workflow.LeaveEvent.*;

import java.util.EnumMap;
import java.util.EnumSet;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.function.Predicate;
import tr.edu.cu.ems.domain.enums.LeaveStatus;
import tr.edu.cu.ems.domain.exception.IllegalLeaveTransitionException;

/**
 * İzin talebi durum makinesi: hangi durumdan hangi olayla hangi duruma geçilebileceğini
 * tanımlayan TEK yer. Saf Java'dır (Spring/JPA/saat bilmez), bu yüzden tüm tablo birim testle
 * eksiksiz doğrulanır. Tabloda olmayan her geçiş reddedilir (varsayılan: reddet).
 *
 * <pre>
 * DURUM (TR ad)                          | OLAY            | SONRAKİ DURUM                  | KORUMA
 * ---------------------------------------+-----------------+--------------------------------+---------------------------
 * DRAFT    (TASLAK)                      | SUBMIT          | PENDING_MANAGER_APPROVAL       | yönetici adımı gerekli
 *                                        | SUBMIT          | PENDING_HR_APPROVAL            | yönetici adımı gerekmiyor
 *                                        | CANCEL          | CANCELLED                      | -
 * PENDING_MANAGER_APPROVAL               | MANAGER_APPROVE | PENDING_HR_APPROVAL            | -
 *   (YÖNETİCİ_ONAYI_BEKLİYOR)           | MANAGER_REJECT  | REJECTED                       | -
 *                                        | CANCEL          | CANCELLED                      | -
 * PENDING_HR_APPROVAL                    | HR_APPROVE      | APPROVED                       | -
 *   (HR_ONAYI_BEKLİYOR)                  | HR_REJECT       | REJECTED                       | -
 *                                        | CANCEL          | CANCELLED                      | -
 * APPROVED (ONAYLANDI)                   | CANCEL          | CANCELLED                      | izin henüz başlamamış olmalı
 * REJECTED (REDDEDİLDİ)                  | -               | (son durum)                    |
 * CANCELLED (İPTAL)                      | -               | (son durum)                    |
 * </pre>
 *
 * <p>Yönetici adımının atlanması: talep sahibi kendi departmanının yöneticisiyse (kendi talebini
 * kendisi onaylayamayacağı için) veya departmanın aktif yöneticisi yoksa SUBMIT doğrudan
 * PENDING_HR_APPROVAL'a gider. İK çalışanının talebi de (başka bir İK onaylayana kadar) aynı
 * 2. kademede bekler.
 *
 * <p>Bu sınıf yalnızca GEÇİŞİN GEÇERLİ OLUP OLMADIĞINI söyler. Kimin yaptığı (yetki, kendi talebini
 * onaylama yasağı), bakiye ve eşzamanlılık kontrolleri LeaveRequestService'tedir.
 */
public final class LeaveStateMachine {

    private record Transition(Function<TransitionContext, LeaveStatus> target,
                              Predicate<TransitionContext> guard,
                              String guardFailureMessage) {
    }

    private static final Map<LeaveStatus, Map<LeaveEvent, Transition>> TABLE = new EnumMap<>(LeaveStatus.class);

    static {
        for (LeaveStatus status : LeaveStatus.values()) {
            TABLE.put(status, new EnumMap<>(LeaveEvent.class));
        }

        on(DRAFT, SUBMIT, ctx -> ctx.managerStageRequired() ? PENDING_MANAGER_APPROVAL : PENDING_HR_APPROVAL);
        on(DRAFT, CANCEL, to(CANCELLED));

        on(PENDING_MANAGER_APPROVAL, MANAGER_APPROVE, to(PENDING_HR_APPROVAL));
        on(PENDING_MANAGER_APPROVAL, MANAGER_REJECT, to(REJECTED));
        on(PENDING_MANAGER_APPROVAL, CANCEL, to(CANCELLED));

        on(PENDING_HR_APPROVAL, HR_APPROVE, to(APPROVED));
        on(PENDING_HR_APPROVAL, HR_REJECT, to(REJECTED));
        on(PENDING_HR_APPROVAL, CANCEL, to(CANCELLED));

        // Başlamış bir izin iptal edilemez: iade edilecek gün kalmamıştır, geçmişi bozmak istemeyiz.
        on(APPROVED, CANCEL, to(CANCELLED), ctx -> !ctx.leaveAlreadyStarted(),
                "izin başlamış veya bitmiş, artık iptal edilemez");
        // REJECTED ve CANCELLED: hiçbir geçiş tanımlı değil (son durumlar).
    }

    private LeaveStateMachine() {
    }

    /**
     * Geçişi uygular: yeni durumu döndürür veya geçiş geçersizse
     * {@link IllegalLeaveTransitionException} fırlatır. Hiçbir şeyi değiştirmez (saf fonksiyon).
     */
    public static LeaveStatus next(LeaveStatus current, LeaveEvent event, TransitionContext context) {
        Transition transition = TABLE.get(current).get(event);
        if (transition == null) {
            throw new IllegalLeaveTransitionException(current, event);
        }
        if (!transition.guard().test(context)) {
            throw new IllegalLeaveTransitionException(current, event, transition.guardFailureMessage());
        }
        return transition.target().apply(context);
    }

    /** Bir durumda tanımlı olaylar (koruma koşulları dikkate alınmadan). Son durumlar için boştur. */
    public static Set<LeaveEvent> allowedEvents(LeaveStatus status) {
        Set<LeaveEvent> events = EnumSet.noneOf(LeaveEvent.class);
        events.addAll(TABLE.get(status).keySet());
        return events;
    }

    // ------------------------------------------------------------------ tablo kurucuları

    private static Function<TransitionContext, LeaveStatus> to(LeaveStatus target) {
        return ctx -> target;
    }

    private static void on(LeaveStatus from, LeaveEvent event, Function<TransitionContext, LeaveStatus> target) {
        on(from, event, target, ctx -> true, "");
    }

    private static void on(LeaveStatus from, LeaveEvent event, Function<TransitionContext, LeaveStatus> target,
                           Predicate<TransitionContext> guard, String guardFailureMessage) {
        Transition previous = TABLE.get(from).put(event, new Transition(target, guard, guardFailureMessage));
        if (previous != null) {
            throw new IllegalStateException("Aynı geçiş iki kez tanımlandı: " + from + " / " + event);
        }
    }
}
