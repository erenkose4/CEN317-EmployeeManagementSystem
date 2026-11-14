package tr.edu.cu.ems.domain.workflow;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static tr.edu.cu.ems.domain.enums.LeaveStatus.*;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.EnumSet;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.Test;
import tr.edu.cu.ems.domain.enums.LeaveStatus;
import tr.edu.cu.ems.domain.exception.IllegalLeaveTransitionException;

/**
 * Durum makinesinin eksiksiz doğrulaması. Beklenen tablo burada, makineden BAĞIMSIZ olarak
 * (farklı yapıda) yeniden yazılmıştır; böylece test, uygulamanın kendi kendini onaylamasına dönüşmez.
 */
class LeaveStateMachineTest {

    /** Şartname: (durum, olay, bağlam) -> beklenen yeni durum; boşsa geçiş YASAK. */
    private static Optional<LeaveStatus> spec(LeaveStatus state, LeaveEvent event, TransitionContext ctx) {
        return switch (state) {
            case DRAFT -> switch (event) {
                case SUBMIT -> Optional.of(ctx.managerStageRequired() ? PENDING_MANAGER_APPROVAL : PENDING_HR_APPROVAL);
                case CANCEL -> Optional.of(CANCELLED);
                default -> Optional.empty();
            };
            case PENDING_MANAGER_APPROVAL -> switch (event) {
                case MANAGER_APPROVE -> Optional.of(PENDING_HR_APPROVAL);
                case MANAGER_REJECT -> Optional.of(REJECTED);
                case CANCEL -> Optional.of(CANCELLED);
                default -> Optional.empty();
            };
            case PENDING_HR_APPROVAL -> switch (event) {
                case HR_APPROVE -> Optional.of(APPROVED);
                case HR_REJECT -> Optional.of(REJECTED);
                case CANCEL -> Optional.of(CANCELLED);
                default -> Optional.empty();
            };
            case APPROVED -> event == LeaveEvent.CANCEL && !ctx.leaveAlreadyStarted()
                    ? Optional.of(CANCELLED) : Optional.empty();
            case REJECTED, CANCELLED -> Optional.empty();
        };
    }

    @Test
    void everyStateEventAndContextCombinationMatchesTheSpecification() {
        int checked = 0;
        for (LeaveStatus state : LeaveStatus.values()) {
            for (LeaveEvent event : LeaveEvent.values()) {
                for (boolean managerStage : new boolean[] {false, true}) {
                    for (boolean started : new boolean[] {false, true}) {
                        TransitionContext ctx = new TransitionContext(managerStage, started);
                        String where = state + " + " + event + " + " + ctx;
                        Optional<LeaveStatus> expected = spec(state, event, ctx);
                        if (expected.isPresent()) {
                            assertEquals(expected.get(), LeaveStateMachine.next(state, event, ctx), where);
                        } else {
                            assertThrows(IllegalLeaveTransitionException.class,
                                    () -> LeaveStateMachine.next(state, event, ctx), where);
                        }
                        checked++;
                    }
                }
            }
        }
        assertEquals(6 * 6 * 4, checked);
    }

    @Test
    void terminalStatesHaveNoOutgoingTransitions() {
        for (LeaveStatus s : LeaveStatus.values()) {
            assertEquals(s.isTerminal(), LeaveStateMachine.allowedEvents(s).isEmpty(), "Son durum tutarsız: " + s);
        }
    }

    @Test
    void draftCanOnlyBeSubmittedOrCancelled() {
        assertEquals(EnumSet.of(LeaveEvent.SUBMIT, LeaveEvent.CANCEL), LeaveStateMachine.allowedEvents(DRAFT));
    }

    @Test
    void noDecisionEventIsPossibleOutsideItsOwnStage() {
        // Taslakta yönetici/İK kararı yoktur: bakiyesi yetersiz taslak başka bir yoldan ilerleyemez.
        for (LeaveEvent decision : Set.of(LeaveEvent.MANAGER_APPROVE, LeaveEvent.MANAGER_REJECT,
                LeaveEvent.HR_APPROVE, LeaveEvent.HR_REJECT)) {
            assertThrows(IllegalLeaveTransitionException.class,
                    () -> LeaveStateMachine.next(DRAFT, decision, TransitionContext.NONE), "DRAFT + " + decision);
        }
        // İK, yönetici adımını atlayamaz; yönetici İK adımını veremez.
        assertThrows(IllegalLeaveTransitionException.class,
                () -> LeaveStateMachine.next(PENDING_MANAGER_APPROVAL, LeaveEvent.HR_APPROVE, TransitionContext.NONE));
        assertThrows(IllegalLeaveTransitionException.class,
                () -> LeaveStateMachine.next(PENDING_HR_APPROVAL, LeaveEvent.MANAGER_APPROVE, TransitionContext.NONE));
    }

    @Test
    void everyStateIsReachableFromDraftAndEveryNonTerminalStateCanFinish() {
        Set<LeaveStatus> reachable = EnumSet.of(DRAFT);
        Deque<LeaveStatus> queue = new ArrayDeque<>(reachable);
        while (!queue.isEmpty()) {
            LeaveStatus s = queue.poll();
            for (LeaveEvent e : LeaveStateMachine.allowedEvents(s)) {
                for (boolean managerStage : new boolean[] {false, true}) {
                    try {
                        LeaveStatus next = LeaveStateMachine.next(s, e, new TransitionContext(managerStage, false));
                        if (reachable.add(next)) {
                            queue.add(next);
                        }
                    } catch (IllegalLeaveTransitionException ignored) {
                        // koruma koşulu bu bağlamda geçişi engelledi
                    }
                }
            }
        }
        assertEquals(EnumSet.allOf(LeaveStatus.class), reachable, "DRAFT'tan ulaşılamayan durum var");

        for (LeaveStatus s : LeaveStatus.values()) {
            if (!s.isTerminal()) {
                assertTrue(canReachTerminal(s), "Çıkışsız (ölü uç) durum: " + s);
            }
        }
    }

    private static boolean canReachTerminal(LeaveStatus start) {
        Set<LeaveStatus> seen = EnumSet.of(start);
        Deque<LeaveStatus> queue = new ArrayDeque<>(seen);
        while (!queue.isEmpty()) {
            LeaveStatus s = queue.poll();
            if (s.isTerminal()) {
                return true;
            }
            for (LeaveEvent e : LeaveStateMachine.allowedEvents(s)) {
                try {
                    LeaveStatus n = LeaveStateMachine.next(s, e, new TransitionContext(true, false));
                    if (seen.add(n)) {
                        queue.add(n);
                    }
                } catch (IllegalLeaveTransitionException ignored) {
                    // yoksay
                }
            }
        }
        return false;
    }

    @Test
    void balanceIsReservedExactlyWhileTheRequestIsPendingOrApproved() {
        assertEquals(EnumSet.of(PENDING_MANAGER_APPROVAL, PENDING_HR_APPROVAL, APPROVED),
                EnumSet.copyOf(java.util.Arrays.stream(LeaveStatus.values())
                        .filter(LeaveStatus::reservesLeaveBalance).toList()));
        // Rezervasyon tutarlılığı: her rezervesiz -> rezerveli geçiş yalnızca SUBMIT'tir (tek giriş kapısı).
        for (LeaveStatus s : LeaveStatus.values()) {
            for (LeaveEvent e : LeaveStateMachine.allowedEvents(s)) {
                try {
                    LeaveStatus n = LeaveStateMachine.next(s, e, new TransitionContext(true, false));
                    if (!s.reservesLeaveBalance() && n.reservesLeaveBalance()) {
                        assertEquals(LeaveEvent.SUBMIT, e, "Bakiye SUBMIT dışında bir olayla rezerve ediliyor: " + s + "/" + e);
                    }
                } catch (IllegalLeaveTransitionException ignored) {
                    // yoksay
                }
            }
        }
    }
}
