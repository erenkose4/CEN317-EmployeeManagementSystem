package tr.edu.cu.ems.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static tr.edu.cu.ems.domain.enums.LeaveStatus.APPROVED;
import static tr.edu.cu.ems.domain.enums.LeaveStatus.CANCELLED;
import static tr.edu.cu.ems.domain.enums.LeaveStatus.DRAFT;
import static tr.edu.cu.ems.domain.enums.LeaveStatus.PENDING_HR_APPROVAL;
import static tr.edu.cu.ems.domain.enums.LeaveStatus.PENDING_MANAGER_APPROVAL;
import static tr.edu.cu.ems.domain.enums.LeaveStatus.REJECTED;
import static tr.edu.cu.ems.service.LeaveDecision.APPROVE;
import static tr.edu.cu.ems.service.LeaveDecision.REJECT;
import static tr.edu.cu.ems.service.LeaveTestWorld.FRI;
import static tr.edu.cu.ems.service.LeaveTestWorld.MON;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import tr.edu.cu.ems.domain.entity.LeaveRequest;
import tr.edu.cu.ems.domain.enums.LeaveType;
import tr.edu.cu.ems.domain.exception.IllegalLeaveTransitionException;
import tr.edu.cu.ems.domain.exception.InsufficientLeaveBalanceException;
import tr.edu.cu.ems.domain.exception.InvalidLeaveRequestException;
import tr.edu.cu.ems.domain.exception.LeaveAuthorityException;
import tr.edu.cu.ems.domain.exception.LeaveConcurrentModificationException;
import tr.edu.cu.ems.domain.exception.LeaveOverlapException;
import tr.edu.cu.ems.domain.exception.LeaveRequestNotFoundException;
import tr.edu.cu.ems.domain.exception.SelfApprovalException;
import tr.edu.cu.ems.service.dto.LeaveRequestView;

/**
 * İzin servisinin iş kuralları. Üç kesin kural testlerde açıkça işaretlidir:
 * KURAL 1 (kendi talebini onaylayamaz), KURAL 2 (yetersiz bakiye TASLAK'tan ilerleyemez),
 * KURAL 3 (eşzamanlı çifte onay engellenir).
 */
class LeaveRequestServiceTest {

    final LeaveTestWorld w = new LeaveTestWorld();

    @Test
    void maximumDateRangeReturnsValidationErrorInsteadOfOverflow() {
        assertThrows(InvalidLeaveRequestException.class, () -> w.service.createDraft(w.elif.getId(),
                new CreateLeaveCommand(LeaveType.ANNUAL, LocalDate.of(2027, 1, 1), LocalDate.MAX, "Test")));
    }

    // ===================================================================== TASLAK oluşturma

    @Test
    void draftIsCreatedWithWorkingDaysAndDoesNotTouchBalance() {
        LeaveRequestView view = w.service.createDraft(w.elif.getId(), LeaveTestWorld.week(LeaveType.ANNUAL));

        assertEquals(DRAFT, view.status());
        assertEquals(5, view.totalDays());
        assertEquals(w.elif.getId(), view.employeeId());
        assertEquals(0L, view.version());
        assertNull(view.submittedAt());
        assertEquals(5, w.elif.getAnnualLeaveBalance(), "taslak bakiyeyi etkilemez");
    }

    @Test
    void weekendsAreNotCountedAsLeaveDays() {
        long id = w.draft(w.elif, LeaveType.ANNUAL, LocalDate.of(2026, 10, 9), LocalDate.of(2026, 10, 12)); // Cum-Pzt
        assertEquals(2, w.stored(id).getTotalDays());
    }

    @Test
    void invalidDraftsAreRejected() {
        Long id = w.elif.getId();
        assertThrows(InvalidLeaveRequestException.class, () -> w.service.createDraft(id,
                new CreateLeaveCommand(LeaveType.ANNUAL, LocalDate.of(2026, 10, 10), LocalDate.of(2026, 10, 11), null)),
                "yalnızca hafta sonu");
        assertThrows(InvalidLeaveRequestException.class, () -> w.service.createDraft(id,
                new CreateLeaveCommand(LeaveType.ANNUAL, FRI, MON, null)), "bitiş < başlangıç");
        assertThrows(InvalidLeaveRequestException.class, () -> w.service.createDraft(id,
                new CreateLeaveCommand(null, MON, FRI, null)), "tür yok");
        assertThrows(InvalidLeaveRequestException.class, () -> w.service.createDraft(id,
                new CreateLeaveCommand(LeaveType.ANNUAL, MON, MON.plusDays(400), null)), "çok uzun aralık");
    }

    @Test
    void inactiveOrUnknownUsersCannotCreateRequests() {
        LeaveTestWorld.suspend(w.elif);
        assertThrows(LeaveAuthorityException.class, () -> w.service.createDraft(w.elif.getId(), LeaveTestWorld.week(LeaveType.ANNUAL)));
        assertThrows(LeaveAuthorityException.class, () -> w.service.createDraft(9999L, LeaveTestWorld.week(LeaveType.ANNUAL)));
        assertThrows(LeaveAuthorityException.class, () -> w.service.createDraft(null, LeaveTestWorld.week(LeaveType.ANNUAL)));
    }

    // ===================================================================== KURAL 2: bakiye

    @Test
    void submitReservesBalanceAndWaitsForManager() {
        long id = w.annualWeekDraft(w.elif);

        LeaveRequestView view = w.service.submit(w.elif.getId(), id);

        assertEquals(PENDING_MANAGER_APPROVAL, view.status());
        assertNotNull(view.submittedAt());
        assertEquals(0, w.elif.getAnnualLeaveBalance(), "5 gün rezerve edildi");
    }

    @Test
    void rule2_insufficientBalanceKeepsTheRequestInDraft() {
        w.elif.setAnnualLeaveBalance(3);               // 5 gün istiyor, 3 günü var
        long id = w.annualWeekDraft(w.elif);

        InsufficientLeaveBalanceException error =
                assertThrows(InsufficientLeaveBalanceException.class, () -> w.service.submit(w.elif.getId(), id));

        assertEquals(3, error.getAvailable());
        assertEquals(5, error.getRequested());
        LeaveRequest stored = w.stored(id);
        assertEquals(DRAFT, stored.getStatus(), "talep TASLAK'tan ilerleyemedi");
        assertNull(stored.getSubmittedAt());
        assertEquals(0L, stored.getVersion(), "hiçbir şey yazılmadı");
        assertEquals(3, w.elif.getAnnualLeaveBalance(), "bakiye düşülmedi");
    }

    @Test
    void rule2_aDraftWithInsufficientBalanceCannotBeMovedForwardByAnyoneElse() {
        w.elif.setAnnualLeaveBalance(3);
        long id = w.annualWeekDraft(w.elif);
        assertThrows(InsufficientLeaveBalanceException.class, () -> w.service.submit(w.elif.getId(), id));

        // Başka yoldan ilerletme denemeleri: yönetici ve İK kararı TASLAK'ta tanımlı değil.
        assertThrows(IllegalLeaveTransitionException.class,
                () -> w.service.decideAsManager(w.mert.getId(), id, APPROVE, null));
        assertThrows(IllegalLeaveTransitionException.class,
                () -> w.service.decideAsHr(w.hakan.getId(), id, APPROVE, null));
        assertEquals(DRAFT, w.statusOf(id));

        // Tek çıkış: iptal.
        assertEquals(CANCELLED, w.service.cancel(w.elif.getId(), id).status());
        assertEquals(3, w.elif.getAnnualLeaveBalance(), "iptalde de bakiye değişmez");
    }

    @Test
    void exactBalanceIsEnough() {
        w.elif.setAnnualLeaveBalance(5);               // tam 5 gün istiyor
        long id = w.annualWeekDraft(w.elif);
        assertEquals(PENDING_MANAGER_APPROVAL, w.service.submit(w.elif.getId(), id).status());
        assertEquals(0, w.elif.getAnnualLeaveBalance());
    }

    @Test
    void pendingRequestsCannotSpendTheSameBalanceTwice() {
        // 5 günlük bakiye, iki ayrı haftaya 5'er günlük iki talep: ikincisi gönderilemez.
        long first = w.annualWeekDraft(w.elif);
        long second = w.draft(w.elif, LeaveType.ANNUAL, MON.plusDays(14), FRI.plusDays(14));
        w.service.submit(w.elif.getId(), first);

        assertThrows(InsufficientLeaveBalanceException.class, () -> w.service.submit(w.elif.getId(), second));
        assertEquals(DRAFT, w.statusOf(second));
        assertEquals(0, w.elif.getAnnualLeaveBalance());
    }

    @Test
    void onlyAnnualLeaveUsesTheBalance() {
        w.elif.setAnnualLeaveBalance(0);
        long id = w.draft(w.elif, LeaveType.SICK, MON, FRI);

        assertEquals(PENDING_MANAGER_APPROVAL, w.service.submit(w.elif.getId(), id).status());
        assertEquals(0, w.elif.getAnnualLeaveBalance());
    }

    @Test
    void submittingTwiceFailsAndDoesNotChargeTwice() {
        long id = w.annualWeekDraft(w.elif);
        w.service.submit(w.elif.getId(), id);

        assertThrows(IllegalLeaveTransitionException.class, () -> w.service.submit(w.elif.getId(), id));
        assertEquals(0, w.elif.getAnnualLeaveBalance());
        assertEquals(PENDING_MANAGER_APPROVAL, w.statusOf(id));
    }

    @Test
    void onlyTheOwnerCanSubmit() {
        long id = w.annualWeekDraft(w.elif);
        assertThrows(LeaveAuthorityException.class, () -> w.service.submit(w.colleague.getId(), id));
        assertThrows(LeaveAuthorityException.class, () -> w.service.submit(w.hakan.getId(), id), "İK bile başkası adına gönderemez");
        assertEquals(DRAFT, w.statusOf(id));
    }

    // ===================================================================== yönetici adımı

    @Test
    void managersOwnRequestSkipsTheManagerStage() {
        long id = w.annualWeekDraft(w.mert);
        assertEquals(PENDING_HR_APPROVAL, w.service.submit(w.mert.getId(), id).status());
    }

    @Test
    void departmentWithoutManagerGoesStraightToHr() {
        long id = w.annualWeekDraft(w.ayse);                       // HRD departmanının yöneticisi yok
        assertEquals(PENDING_HR_APPROVAL, w.service.submit(w.ayse.getId(), id).status());
    }

    @Test
    void inactiveManagerIsSkippedSoRequestsDoNotWaitForeverForSomeoneWhoCannotAct() {
        LeaveTestWorld.suspend(w.mert);
        long id = w.annualWeekDraft(w.elif);
        assertEquals(PENDING_HR_APPROVAL, w.service.submit(w.elif.getId(), id).status());
    }

    // ===================================================================== KURAL 1: kendi talebini onaylayamaz

    @Test
    void rule1_managerCannotApproveOrRejectOwnRequest() {
        long id = w.submitted(w.mert);                              // PENDING_HR_APPROVAL

        assertThrows(SelfApprovalException.class, () -> w.service.decideAsManager(w.mert.getId(), id, APPROVE, null));
        assertThrows(SelfApprovalException.class, () -> w.service.decideAsManager(w.mert.getId(), id, REJECT, "gerekçe"));
        assertThrows(SelfApprovalException.class, () -> w.service.decideAsHr(w.mert.getId(), id, APPROVE, null),
                "İK rolü olmasa da önce kendi-onay yasağı gelir");
        assertEquals(PENDING_HR_APPROVAL, w.statusOf(id));
        assertNull(w.stored(id).getManagerReviewer());
    }

    @Test
    void rule1_hrCannotApproveOrRejectOwnRequest() {
        long id = w.submitted(w.hakan);                              // HRD'nin yöneticisi yok -> İK onayında

        assertEquals(PENDING_HR_APPROVAL, w.statusOf(id));
        assertThrows(SelfApprovalException.class, () -> w.service.decideAsHr(w.hakan.getId(), id, APPROVE, null));
        assertThrows(SelfApprovalException.class, () -> w.service.decideAsHr(w.hakan.getId(), id, REJECT, "gerekçe"));
        assertEquals(PENDING_HR_APPROVAL, w.statusOf(id));
        assertNull(w.stored(id).getHrReviewer());
        assertEquals(9, w.hakan.getAnnualLeaveBalance(), "14 - 5 gün rezerve; başarısız kararlar bakiyeye dokunmadı");

        // Başka bir İK onaylayabilir.
        LeaveRequestView approved = w.service.decideAsHr(w.hale.getId(), id, APPROVE, null);
        assertEquals(APPROVED, approved.status());
        assertEquals(w.hale.getId(), approved.hrReviewerId());
    }

    @Test
    void rule1_anOrdinaryEmployeeCannotApproveOwnRequestEither() {
        long id = w.submitted(w.elif);
        assertThrows(SelfApprovalException.class, () -> w.service.decideAsManager(w.elif.getId(), id, APPROVE, null));
        assertThrows(SelfApprovalException.class, () -> w.service.decideAsHr(w.elif.getId(), id, APPROVE, null));
        assertEquals(PENDING_MANAGER_APPROVAL, w.statusOf(id));
    }

    @Test
    void rule1_selfApprovalCheckComesBeforeEveryOtherCheck() {
        long id = w.submitted(w.mert);
        // Gerekçesiz ret + kendi talebi: "gerekçe eksik" DEĞİL, kendi-onay yasağı hatası beklenir.
        assertThrows(SelfApprovalException.class, () -> w.service.decideAsManager(w.mert.getId(), id, REJECT, null));
    }

    // ===================================================================== onay akışı

    @Test
    void fullApprovalPath() {
        long id = w.submitted(w.elif);

        LeaveRequestView afterManager = w.service.decideAsManager(w.mert.getId(), id, APPROVE, "uygun");
        assertEquals(PENDING_HR_APPROVAL, afterManager.status());
        assertEquals(w.mert.getId(), afterManager.managerReviewerId());
        assertEquals("uygun", afterManager.managerComment());
        assertNotNull(afterManager.managerReviewedAt());

        LeaveRequestView afterHr = w.service.decideAsHr(w.hakan.getId(), id, APPROVE, null);
        assertEquals(APPROVED, afterHr.status());
        assertEquals(w.hakan.getId(), afterHr.hrReviewerId());
        assertNotNull(afterHr.hrReviewedAt());
        assertEquals(0, w.elif.getAnnualLeaveBalance(), "onayda bakiye değişmez, rezerve kalır");
    }

    @Test
    void rejectionByManagerRefundsTheReservedDays() {
        long id = w.submitted(w.elif);
        assertEquals(0, w.elif.getAnnualLeaveBalance());

        LeaveRequestView view = w.service.decideAsManager(w.mert.getId(), id, REJECT, "  proje teslimi var  ");

        assertEquals(REJECTED, view.status());
        assertEquals("proje teslimi var", view.managerComment(), "gerekçe kırpılır");
        assertEquals(5, w.elif.getAnnualLeaveBalance(), "rezerve edilen 5 gün iade edildi");
    }

    @Test
    void rejectionByHrRefundsTheReservedDays() {
        long id = w.submitted(w.elif);
        w.service.decideAsManager(w.mert.getId(), id, APPROVE, null);

        assertEquals(REJECTED, w.service.decideAsHr(w.hakan.getId(), id, REJECT, "bütçe").status());
        assertEquals(5, w.elif.getAnnualLeaveBalance());
    }

    @Test
    void rejectionRequiresAReason() {
        long id = w.submitted(w.elif);

        assertThrows(InvalidLeaveRequestException.class, () -> w.service.decideAsManager(w.mert.getId(), id, REJECT, null));
        assertThrows(InvalidLeaveRequestException.class, () -> w.service.decideAsManager(w.mert.getId(), id, REJECT, "   "));
        assertEquals(PENDING_MANAGER_APPROVAL, w.statusOf(id));
        assertEquals(0, w.elif.getAnnualLeaveBalance(), "başarısız ret bakiyeyi iade etmez");
    }

    @Test
    void onlyTheRegisteredManagerOfTheOwnersDepartmentMayDecideAtManagerStage() {
        long id = w.submitted(w.elif);                                  // IT çalışanı

        assertThrows(LeaveAuthorityException.class, () -> w.service.decideAsManager(w.fiona.getId(), id, APPROVE, null),
                "başka departmanın yöneticisi");
        assertThrows(LeaveAuthorityException.class, () -> w.service.decideAsManager(w.fakeManager.getId(), id, APPROVE, null),
                "rolü var ama kayıtlı yönetici değil");
        assertThrows(LeaveAuthorityException.class, () -> w.service.decideAsManager(w.hakan.getId(), id, APPROVE, null),
                "İK, yönetici adımında karar veremez");
        assertThrows(LeaveAuthorityException.class, () -> w.service.decideAsManager(w.admin.getId(), id, APPROVE, null),
                "Sistem Admin");
        assertThrows(LeaveAuthorityException.class, () -> w.service.decideAsManager(w.colleague.getId(), id, APPROVE, null),
                "sıradan çalışan");
        assertEquals(PENDING_MANAGER_APPROVAL, w.statusOf(id));
    }

    @Test
    void onlyHrMayDecideAtHrStage() {
        long id = w.submitted(w.elif);
        w.service.decideAsManager(w.mert.getId(), id, APPROVE, null);

        assertThrows(LeaveAuthorityException.class, () -> w.service.decideAsHr(w.mert.getId(), id, APPROVE, null),
                "yönetici İK adımında karar veremez");
        assertThrows(LeaveAuthorityException.class, () -> w.service.decideAsHr(w.admin.getId(), id, APPROVE, null));
        assertEquals(PENDING_HR_APPROVAL, w.statusOf(id));
    }

    @Test
    void hrCannotSkipTheManagerStage() {
        long id = w.submitted(w.elif);                                  // yönetici onayı bekliyor
        assertThrows(IllegalLeaveTransitionException.class, () -> w.service.decideAsHr(w.hakan.getId(), id, APPROVE, null));
        assertEquals(PENDING_MANAGER_APPROVAL, w.statusOf(id));
    }

    @Test
    void inactiveActorsCannotDecide() {
        long id = w.submitted(w.elif);
        LeaveTestWorld.suspend(w.mert);
        assertThrows(LeaveAuthorityException.class, () -> w.service.decideAsManager(w.mert.getId(), id, APPROVE, null));
    }

    @Test
    void unknownRequestIsReportedAsNotFound() {
        assertThrows(LeaveRequestNotFoundException.class, () -> w.service.decideAsHr(w.hakan.getId(), 424242L, APPROVE, null));
        assertThrows(LeaveRequestNotFoundException.class, () -> w.service.cancel(w.elif.getId(), 424242L));
    }

    // ===================================================================== iptal

    @Test
    void cancellingAPendingRequestRefundsTheDays() {
        long id = w.submitted(w.elif);
        assertEquals(CANCELLED, w.service.cancel(w.elif.getId(), id).status());
        assertEquals(5, w.elif.getAnnualLeaveBalance());
    }

    @Test
    void cancellingADraftDoesNotRefundAnything() {
        long id = w.annualWeekDraft(w.elif);
        assertEquals(CANCELLED, w.service.cancel(w.elif.getId(), id).status());
        assertEquals(5, w.elif.getAnnualLeaveBalance(), "taslakta hiç rezervasyon yoktu, iade de yok");
        assertNull(w.stored(id).getSubmittedAt());
    }

    @Test
    void approvedLeaveCanBeCancelledBeforeItStartsAndDaysAreRefunded() {
        long id = w.submitted(w.elif);
        w.service.decideAsManager(w.mert.getId(), id, APPROVE, null);
        w.service.decideAsHr(w.hakan.getId(), id, APPROVE, null);

        assertEquals(CANCELLED, w.service.cancel(w.elif.getId(), id).status());
        assertEquals(5, w.elif.getAnnualLeaveBalance());
    }

    @Test
    void approvedLeaveCannotBeCancelledOnceItHasStarted() {
        // Bugün 7 Ekim; izin 5-9 Ekim (başlamış). Geçmiş tarihli talep oluşturulabilir, ancak iptal edilemez.
        long id = w.draft(w.elif, LeaveType.ANNUAL, LocalDate.of(2026, 10, 5), LocalDate.of(2026, 10, 9));
        w.service.submit(w.elif.getId(), id);
        w.service.decideAsManager(w.mert.getId(), id, APPROVE, null);
        w.service.decideAsHr(w.hakan.getId(), id, APPROVE, null);
        int balanceBefore = w.elif.getAnnualLeaveBalance();

        assertThrows(IllegalLeaveTransitionException.class, () -> w.service.cancel(w.elif.getId(), id));
        assertEquals(APPROVED, w.statusOf(id));
        assertEquals(balanceBefore, w.elif.getAnnualLeaveBalance(), "iade yapılmadı");
    }

    @Test
    void onlyTheOwnerCanCancel() {
        long id = w.submitted(w.elif);
        assertThrows(LeaveAuthorityException.class, () -> w.service.cancel(w.mert.getId(), id), "yönetici");
        assertThrows(LeaveAuthorityException.class, () -> w.service.cancel(w.hakan.getId(), id), "İK");
        assertEquals(PENDING_MANAGER_APPROVAL, w.statusOf(id));
    }

    @Test
    void finishedRequestsCannotBeCancelledAgainAndNeverRefundTwice() {
        long id = w.submitted(w.elif);
        w.service.cancel(w.elif.getId(), id);
        assertEquals(5, w.elif.getAnnualLeaveBalance());

        assertThrows(IllegalLeaveTransitionException.class, () -> w.service.cancel(w.elif.getId(), id));
        assertEquals(5, w.elif.getAnnualLeaveBalance(), "ikinci iptal bakiyeyi şişirmedi");
    }

    @Test
    void rejectedRequestsAreFinal() {
        long id = w.submitted(w.elif);
        w.service.decideAsManager(w.mert.getId(), id, REJECT, "uygun değil");

        assertThrows(IllegalLeaveTransitionException.class, () -> w.service.cancel(w.elif.getId(), id));
        assertThrows(IllegalLeaveTransitionException.class, () -> w.service.decideAsManager(w.mert.getId(), id, APPROVE, null));
        assertThrows(IllegalLeaveTransitionException.class, () -> w.service.decideAsHr(w.hakan.getId(), id, APPROVE, null));
        assertEquals(REJECTED, w.statusOf(id));
        assertEquals(5, w.elif.getAnnualLeaveBalance());
    }

    // ===================================================================== tarih çakışması

    @Test
    void overlappingPendingRequestCannotBeSubmitted() {
        long first = w.draft(w.elif, LeaveType.SICK, MON, FRI);
        long second = w.draft(w.elif, LeaveType.ANNUAL, MON.plusDays(2), MON.plusDays(3));   // Çar-Per, aynı hafta
        w.service.submit(w.elif.getId(), first);

        assertThrows(LeaveOverlapException.class, () -> w.service.submit(w.elif.getId(), second));
        assertEquals(DRAFT, w.statusOf(second));
        assertEquals(5, w.elif.getAnnualLeaveBalance(), "çakışan talep için bakiye düşülmedi");
    }

    @Test
    void overlappingDraftsMayCoexistBecauseDraftsDoNotOccupyTheCalendar() {
        w.draft(w.elif, LeaveType.ANNUAL, MON, FRI);
        w.draft(w.elif, LeaveType.ANNUAL, MON, FRI);          // hata vermemeli
    }

    @Test
    void cancelledRequestFreesTheCalendar() {
        long first = w.draft(w.elif, LeaveType.SICK, MON, FRI);
        w.service.submit(w.elif.getId(), first);
        w.service.cancel(w.elif.getId(), first);

        long second = w.draft(w.elif, LeaveType.SICK, MON, FRI);
        assertEquals(PENDING_MANAGER_APPROVAL, w.service.submit(w.elif.getId(), second).status());
    }

    @Test
    void databaseOverlapRaceIsTranslatedToABusinessError() {
        long id = w.annualWeekDraft(w.elif);
        // Ön kontrolden sonra, yazma anında başka bir işlem çakışan kaydı eklemiş gibi.
        w.store.failNextFlush = new DataIntegrityViolationException("hata", new RuntimeException(
                "ERROR: conflicting key value violates exclusion constraint \"ex_leave_requests_no_overlap\""));

        assertThrows(LeaveOverlapException.class, () -> w.service.submit(w.elif.getId(), id));
    }

    @Test
    void unrelatedIntegrityViolationsAreNotDisguised() {
        long id = w.annualWeekDraft(w.elif);
        w.store.failNextFlush = new DataIntegrityViolationException("başka bir kısıt: ck_leave_requests_dates");

        assertThrows(DataIntegrityViolationException.class, () -> w.service.submit(w.elif.getId(), id));
    }

    // ===================================================================== KURAL 3: iyimser kilit

    @Test
    void rule3_versionConflictIsTranslatedToAConcurrentModificationError() {
        long id = w.submitted(w.elif);
        w.store.failNextFlush = new ObjectOptimisticLockingFailureException(LeaveRequest.class, id);

        assertThrows(LeaveConcurrentModificationException.class,
                () -> w.service.decideAsManager(w.mert.getId(), id, APPROVE, null));
        assertEquals(PENDING_MANAGER_APPROVAL, w.statusOf(id), "yazma gerçekleşmedi");
    }

    @Test
    void rule3_twoManagersApprovingTheSameRequestAtTheSameTimeOnlyOneSucceeds() throws Exception {
        long id = w.submitted(w.elif);
        long versionBefore = w.stored(id).getVersion();

        // İki istek de kaydı AYNI sürümde (N) okuduktan sonra yazmaya başlar.
        List<Object> outcomes = runConcurrently(
                () -> w.service.decideAsManager(w.mert.getId(), id, APPROVE, "birinci"),
                () -> w.service.decideAsManager(w.mert.getId(), id, APPROVE, "ikinci"));

        assertEquals(1, outcomes.stream().filter(o -> o instanceof LeaveRequestView).count(), "tam bir başarılı işlem");
        assertEquals(1, outcomes.stream().filter(o -> o instanceof LeaveConcurrentModificationException).count(),
                "diğeri iyimser kilit hatası almalı: " + outcomes);

        LeaveRequest stored = w.stored(id);
        assertEquals(PENDING_HR_APPROVAL, stored.getStatus());
        assertEquals(versionBefore + 1, stored.getVersion(), "sürüm yalnızca BİR kez arttı");
        String winnerComment = outcomes.stream().filter(o -> o instanceof LeaveRequestView)
                .map(o -> ((LeaveRequestView) o).managerComment()).findFirst().orElseThrow();
        assertEquals(winnerComment, stored.getManagerComment(), "kayıtlı yorum kazananınki; kaybedenin izi yok");
    }

    @Test
    void rule3_twoHrStaffApprovingTheSameRequestAtTheSameTimeOnlyOneSucceeds() throws Exception {
        long id = w.submitted(w.elif);
        w.service.decideAsManager(w.mert.getId(), id, APPROVE, null);

        List<Object> outcomes = runConcurrently(
                () -> w.service.decideAsHr(w.hakan.getId(), id, APPROVE, null),
                () -> w.service.decideAsHr(w.hale.getId(), id, APPROVE, null));

        assertEquals(1, outcomes.stream().filter(o -> o instanceof LeaveRequestView).count());
        assertEquals(1, outcomes.stream().filter(o -> o instanceof LeaveConcurrentModificationException).count(), "" + outcomes);

        LeaveRequestView winner = (LeaveRequestView) outcomes.stream()
                .filter(o -> o instanceof LeaveRequestView).findFirst().orElseThrow();
        LeaveRequest stored = w.stored(id);
        assertEquals(APPROVED, stored.getStatus());
        assertEquals(winner.hrReviewerId(), stored.getHrReviewer().getId(), "tek bir İK onayı kayıtlı");
    }

    @Test
    void rule3_aSecondApprovalAfterTheFirstHasFinishedIsRejectedByTheStateMachine() {
        long id = w.submitted(w.elif);
        w.service.decideAsManager(w.mert.getId(), id, APPROVE, null);

        // Eşzamanlı değil, ardışık çifte tıklama: durum artık PENDING_HR, MANAGER_APPROVE tanımlı değil.
        assertThrows(IllegalLeaveTransitionException.class,
                () -> w.service.decideAsManager(w.mert.getId(), id, APPROVE, null));
        assertEquals(PENDING_HR_APPROVAL, w.statusOf(id));
    }

    // ------------------------------------------------------------------ eşzamanlılık yardımcısı

    /** İki işi iki iş parçacığında, depodaki okuma bariyeriyle iç içe geçirerek çalıştırır. */
    @SafeVarargs
    private List<Object> runConcurrently(Callable<LeaveRequestView>... tasks) throws Exception {
        w.store.loadBarrier = new CyclicBarrier(tasks.length);
        ExecutorService pool = Executors.newFixedThreadPool(tasks.length);
        try {
            List<Future<LeaveRequestView>> futures = new ArrayList<>();
            for (Callable<LeaveRequestView> task : tasks) {
                futures.add(pool.submit(task));
            }
            List<Object> outcomes = new ArrayList<>();
            for (Future<LeaveRequestView> future : futures) {
                try {
                    outcomes.add(future.get(15, TimeUnit.SECONDS));
                } catch (ExecutionException e) {
                    outcomes.add(e.getCause());
                }
            }
            return outcomes;
        } finally {
            w.store.loadBarrier = null;
            pool.shutdownNow();
        }
    }

    @Test
    void sanityCheckOfTheTestHarness() {
        assertTrue(w.it.getManager() == w.mert);
        assertNull(w.hrd.getManager());
    }
}
