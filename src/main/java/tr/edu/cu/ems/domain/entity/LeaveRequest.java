package tr.edu.cu.ems.domain.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.time.LocalDate;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import tr.edu.cu.ems.domain.enums.LeaveStatus;
import tr.edu.cu.ems.domain.enums.LeaveType;
import tr.edu.cu.ems.domain.workflow.LeaveEvent;
import tr.edu.cu.ems.domain.workflow.LeaveStateMachine;
import tr.edu.cu.ems.domain.workflow.TransitionContext;

/**
 * İzin talebi. İş akışı durumu {@link #status} alanında tutulur.
 *
 * <p>İlişkiler (hepsi Employee'ye, hepsi LAZY):
 * <ul>
 *   <li>{@code employee}        : talebi açan çalışan (zorunlu, değiştirilemez)</li>
 *   <li>{@code managerReviewer} : 1. kademe onaylayan departman yöneticisi (isteğe bağlı)</li>
 *   <li>{@code hrReviewer}      : 2. kademe onaylayan İK çalışanı (isteğe bağlı)</li>
 * </ul>
 *
 * <p><b>Durum değişikliği yalnızca aşağıdaki metotlarla yapılır</b> ({@link #submit}, {@link #recordManagerDecision},
 * {@link #recordHrDecision}, {@link #cancel}); hepsi önce {@link LeaveStateMachine}'den geçer, bu yüzden
 * geçersiz bir geçiş entity üzerinden de yapılamaz. {@code status} ve inceleme alanları için setter yoktur.
 * Kimin yaptığı, bakiye ve eşzamanlılık kontrolleri LeaveRequestService'tedir. DB tarafında
 * ck_leave_requests_* ve ex_leave_requests_no_overlap kısıtları son savunmadır.
 */
@Entity
@Table(name = "leave_requests")
@Getter
@Setter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class LeaveRequest extends BaseEntity {

    @NotNull
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "employee_id", nullable = false, updatable = false)
    private Employee employee;

    @NotNull
    @Enumerated(EnumType.STRING)
    @Column(name = "leave_type", nullable = false, length = 20)
    private LeaveType leaveType;

    @NotNull
    @Column(name = "start_date", nullable = false)
    private LocalDate startDate;

    /** Dahil (kapalı aralık). */
    @NotNull
    @Column(name = "end_date", nullable = false)
    private LocalDate endDate;

    /** İş günü sayısı; hafta sonu/resmî tatil hariç olarak Service katmanı hesaplar. */
    @Positive
    @Column(name = "total_days", nullable = false)
    private int totalDays;

    @Size(max = 500)
    @Column(name = "reason", length = 500)
    private String reason;

    @NotNull
    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 30)
    @Setter(AccessLevel.NONE)
    private LeaveStatus status = LeaveStatus.DRAFT;

    /** DRAFT dışındaki her durumda dolu olmalıdır. */
    @Column(name = "submitted_at")
    @Setter(AccessLevel.NONE)
    private Instant submittedAt;

    // ---- 1. kademe: departman yöneticisi
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "manager_reviewer_id")
    @Setter(AccessLevel.NONE)
    private Employee managerReviewer;

    @Column(name = "manager_reviewed_at")
    @Setter(AccessLevel.NONE)
    private Instant managerReviewedAt;

    @Size(max = 500)
    @Column(name = "manager_comment", length = 500)
    @Setter(AccessLevel.NONE)
    private String managerComment;

    // ---- 2. kademe: İK
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "hr_reviewer_id")
    @Setter(AccessLevel.NONE)
    private Employee hrReviewer;

    @Column(name = "hr_reviewed_at")
    @Setter(AccessLevel.NONE)
    private Instant hrReviewedAt;

    @Size(max = 500)
    @Column(name = "hr_comment", length = 500)
    @Setter(AccessLevel.NONE)
    private String hrComment;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "department_id", nullable = false)
    private Department departmentSnapshot;

    public LeaveRequest(Employee employee, LeaveType leaveType,
                        LocalDate startDate, LocalDate endDate, int totalDays, String reason) {
        this.employee = employee;
        this.departmentSnapshot = employee.getDepartment();
        this.leaveType = leaveType;
        this.startDate = startDate;
        this.endDate = endDate;
        this.totalDays = totalDays;
        this.reason = reason;
    }

    // ------------------------------------------------------------------ durum geçişleri

    /** TASLAK -> yönetici veya İK onayı bekliyor (hedefi bağlam belirler). Geçersizse istisna fırlatır. */
    public void submit(TransitionContext context, Instant now) {
        this.status = LeaveStateMachine.next(status, LeaveEvent.SUBMIT, context);
        this.submittedAt = now;
    }

    /** 1. kademe kararı. Karar veren kişi ve zamanı kaydedilir. */
    public void recordManagerDecision(boolean approve, Employee reviewer, String comment, Instant now) {
        this.status = LeaveStateMachine.next(status,
                approve ? LeaveEvent.MANAGER_APPROVE : LeaveEvent.MANAGER_REJECT, TransitionContext.NONE);
        this.managerReviewer = reviewer;
        this.managerReviewedAt = now;
        this.managerComment = comment;
    }

    /** 2. kademe (İK) kararı. Karar veren kişi ve zamanı kaydedilir. */
    public void recordHrDecision(boolean approve, Employee reviewer, String comment, Instant now) {
        this.status = LeaveStateMachine.next(status,
                approve ? LeaveEvent.HR_APPROVE : LeaveEvent.HR_REJECT, TransitionContext.NONE);
        this.hrReviewer = reviewer;
        this.hrReviewedAt = now;
        this.hrComment = comment;
    }

    /** Talep sahibinin iptali. Onaylanmış bir izin başladıysa iptal edilemez (bağlam ile bildirilir). */
    public void cancel(TransitionContext context) {
        this.status = LeaveStateMachine.next(status, LeaveEvent.CANCEL, context);
    }

    /** Bean Validation: bitiş tarihi başlangıçtan önce olamaz (DB: ck_leave_requests_dates). */
    @AssertTrue(message = "Bitiş tarihi başlangıç tarihinden önce olamaz")
    public boolean isDateRangeValid() {
        return startDate == null || endDate == null || !endDate.isBefore(startDate);
    }
}
