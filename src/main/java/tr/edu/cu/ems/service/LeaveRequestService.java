package tr.edu.cu.ems.service;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Arrays;
import java.util.List;
import java.util.Objects;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tr.edu.cu.ems.domain.entity.Employee;
import tr.edu.cu.ems.domain.entity.LeaveRequest;
import tr.edu.cu.ems.domain.enums.EmploymentStatus;
import tr.edu.cu.ems.domain.enums.LeaveStatus;
import tr.edu.cu.ems.domain.enums.LeaveType;
import tr.edu.cu.ems.domain.enums.RoleName;
import tr.edu.cu.ems.domain.exception.InvalidLeaveRequestException;
import tr.edu.cu.ems.domain.exception.LeaveAuthorityException;
import tr.edu.cu.ems.domain.exception.LeaveConcurrentModificationException;
import tr.edu.cu.ems.domain.exception.LeaveOverlapException;
import tr.edu.cu.ems.domain.exception.LeaveRequestNotFoundException;
import tr.edu.cu.ems.domain.exception.SelfApprovalException;
import tr.edu.cu.ems.domain.workflow.LeaveEvent;
import tr.edu.cu.ems.domain.workflow.LeaveStateMachine;
import tr.edu.cu.ems.domain.workflow.TransitionContext;
import tr.edu.cu.ems.repository.EmployeeRepository;
import tr.edu.cu.ems.repository.LeaveRequestRepository;
import tr.edu.cu.ems.service.dto.LeaveRequestView;

/**
 * İzin taleplerinin yaşam döngüsünü yöneten servis. Her işlem tek bir transaction'dır:
 * herhangi bir kural ihlalinde istisna fırlar ve hiçbir değişiklik (durum, bakiye) kalıcı olmaz.
 *
 * <h3>Kesin kurallar</h3>
 * <ol>
 *   <li><b>Kendi talebini onaylayamaz (KURAL 1):</b> karar veren kişi talep sahibiyse
 *       {@link SelfApprovalException}. Bu kontrol, yetki ve durum kontrollerinden ÖNCE yapılır.
 *       Üç katmanda uygulanır: web katmanı ({@code Policies}), bu servis ve DB
 *       ({@code ck_leave_requests_no_self_review}).</li>
 *   <li><b>Yetersiz bakiye TASLAK'tan ileri gidemez (KURAL 2):</b> yıllık izin gönderilirken gün sayısı
 *       bakiyeden fazlaysa {@code InsufficientLeaveBalanceException} fırlar ve talep TASLAK kalır.
 *       Tek geçerli çıkış yolu olan SUBMIT bu kontrolden geçmeden uygulanmaz; başka olaylar TASLAK
 *       durumunda durum makinesinde tanımlı değildir (yalnızca CANCEL).</li>
 *   <li><b>Eşzamanlı çifte onay engellenir (KURAL 3):</b> iyimser kilit ({@code @Version}); ayrıntısı aşağıda.</li>
 * </ol>
 *
 * <h3>Bakiye modeli: gönderimde rezerve et</h3>
 * {@code Employee.annualLeaveBalance} "kullanılabilir" bakiyedir. Yıllık izin gönderilince gün sayısı
 * düşülür (rezerve), ret/iptalde iade edilir; onayda değişmez. Böylece bakiyesi 5 gün olan biri 5'er
 * günlük üç talebi birden bekletemez (onayda düşülseydi üçü de gönderilebilirdi). Kural tek yerdedir:
 * {@link #adjustBalance} durum geçişini ({@code reservesLeaveBalance}) izler. Yalnızca ANNUAL türü
 * bakiyeyi kullanır; hastalık, ücretsiz ve mazeret izinleri bakiyeye bağlı değildir.
 *
 * <h3>İyimser kilit (optimistic locking)</h3>
 * <ul>
 *   <li>{@code BaseEntity.version} (@Version, DB: {@code version BIGINT NOT NULL}). Hibernate her
 *       güncellemeyi {@code UPDATE ... WHERE id=? AND version=?} olarak yazar ve sürümü bir artırır.</li>
 *   <li>İki yönetici aynı talebi aynı anda yüklerse ikisi de sürüm N'yi görür; ilk commit sürümü N+1 yapar,
 *       ikincisinin UPDATE'i 0 satır etkiler ve Spring {@code OptimisticLockingFailureException} fırlatır.</li>
 *   <li>Çakışmanın işlem İÇİNDE yakalanıp {@link LeaveConcurrentModificationException}'a çevrilebilmesi için
 *       her değişiklik {@code saveAndFlush} ile hemen yazılır ({@link #flush}). Aksi halde çakışma commit anında,
 *       servisin dışında patlar ve anlaşılır bir hataya çevrilemez.</li>
 *   <li>Kaybeden işlem tamamen geri alınır (durum, bakiye iadesi, inceleyen kişi: hiçbiri kalmaz).</li>
 *   <li>Eşzamanlı olmayan çifte onay (ikincisi ilkinden sonra gelirse) durum makinesi tarafından
 *       reddedilir: PENDING_HR_APPROVAL durumunda MANAGER_APPROVE tanımlı değildir.</li>
 *   <li>Bakiyeyi değiştiren işlemler {@code Employee} satırını da günceller; aynı çalışanın iki eşzamanlı
 *       gönderimi de Employee'nin sürümü üzerinden çakışır (bakiyenin ezilmesi engellenir).</li>
 * </ul>
 *
 * <p>Bu servis bir web bağlamı bilmez: kim olduğu {@code actorId} ile gelir. "Bu kişi bu endpoint'i
 * çağırabilir mi?" sorusunu controller'daki {@code @PreAuthorize} yanıtlar; servis ise iş kuralı
 * olarak kimin hangi aşamada karar verebileceğini yine de doğrular (savunma derinliği).
 */
@Service
public class LeaveRequestService {

    /** DB'deki çakışma kısıtının adı (V1__init_schema.sql). */
    static final String OVERLAP_CONSTRAINT = "ex_leave_requests_no_overlap";

    private static final int MAX_SPAN_DAYS = 366;
    private static final int MAX_TEXT_LENGTH = 500;
    private static final List<LeaveStatus> CALENDAR_OCCUPYING_STATUSES =
            Arrays.stream(LeaveStatus.values()).filter(LeaveStatus::occupiesCalendar).toList();

    private enum Stage {
        MANAGER, HR;

        LeaveEvent event(boolean approve) {
            return switch (this) {
                case MANAGER -> approve ? LeaveEvent.MANAGER_APPROVE : LeaveEvent.MANAGER_REJECT;
                case HR -> approve ? LeaveEvent.HR_APPROVE : LeaveEvent.HR_REJECT;
            };
        }
    }

    private final LeaveRequestRepository leaveRequests;
    private final EmployeeRepository employees;
    private final WorkingDayCalculator workingDays;
    private final Clock clock;
    private LeaveActivityService activity;
    private DatabaseOperationContext databaseContext;
    @org.springframework.beans.factory.annotation.Autowired
    public void setDatabaseContext(DatabaseOperationContext context){this.databaseContext=context;}

    @org.springframework.beans.factory.annotation.Autowired
    public void setActivity(LeaveActivityService activity) { this.activity = activity; }

    private LeaveRequestView changed(Long actor, LeaveRequest request, String action) {
        LeaveRequest saved = flush(request);
        if (activity != null) activity.changed(actor, saved, action);
        return LeaveRequestView.from(saved);
    }

    public LeaveRequestService(LeaveRequestRepository leaveRequests, EmployeeRepository employees,
                               WorkingDayCalculator workingDays, Clock clock) {
        this.leaveRequests = leaveRequests;
        this.employees = employees;
        this.workingDays = workingDays;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public int availableBalance(Long employeeId) {
        return loadActiveEmployee(employeeId).getAnnualLeaveBalance();
    }

    @Transactional(readOnly = true)
    public List<LeaveRequestView> listOwn(Long employeeId) {
        return leaveRequests.findByEmployeeIdOrderByIdDesc(employeeId).stream()
                .map(LeaveRequestView::from).toList();
    }

    @Transactional(readOnly = true)
    public List<LeaveRequestView> listAll() {
        return leaveRequests.findAllByOrderByIdDesc().stream().map(LeaveRequestView::from).toList();
    }

    @Transactional(readOnly = true)
    public List<LeaveRequestView> listDepartment(Long departmentId) {
        return leaveRequests.findByEmployeeDepartmentIdOrderByIdDesc(departmentId).stream()
                .map(LeaveRequestView::from).toList();
    }

    @Transactional(readOnly = true)
    public LeaveRequestView get(Long id) {
        return LeaveRequestView.from(loadRequest(id));
    }

    // ===================================================================== TASLAK oluşturma

    /**
     * Çalışan kendi adına TASLAK talep açar. Taslak aşamasında bakiye düşülmez ve çakışma aranmaz;
     * bu kontroller gönderimde yapılır (taslak serbestçe hazırlanabilir, ama ileri gidemez).
     */
    @Transactional
    public LeaveRequestView createDraft(Long employeeId, CreateLeaveCommand command) {
        if(databaseContext!=null)databaseContext.set(employeeId,"CREATE_DRAFT");
        Employee employee = loadActiveEmployee(employeeId);
        int totalDays = validateAndCountDays(command);

        LeaveRequest request = new LeaveRequest(employee, command.leaveType(), command.startDate(),
                command.endDate(), totalDays, normalize(command.reason()));
        return changed(employeeId, request, "DRAFT_CREATED");
    }

    // ===================================================================== GÖNDERME (TASLAK -> onay bekliyor)

    /**
     * Taslağı onaya gönderir. Yalnızca talep sahibi gönderebilir. Sıra önemlidir:
     * (1) geçiş geçerli mi, (2) tarih çakışması var mı, (3) bakiye yeterli mi (yetersizse BURADA durur,
     * talep TASLAK kalır), (4) ancak hepsi geçerse durum değişir.
     */
    @Transactional
    public LeaveRequestView submit(Long actorId, Long leaveRequestId) {
        if(databaseContext!=null)databaseContext.set(actorId,"SUBMIT_LEAVE");
        Employee actor = loadActiveEmployee(actorId);
        LeaveRequest request = loadRequest(leaveRequestId);
        Employee owner = request.getEmployee();
        requireOwner(actor, owner, "Yalnızca talep sahibi taslağı onaya gönderebilir");

        TransitionContext context = TransitionContext.forSubmit(requiresManagerStage(owner));
        LeaveStatus from = request.getStatus();
        LeaveStatus to = LeaveStateMachine.next(from, LeaveEvent.SUBMIT, context);   // (1)

        rejectIfOverlapping(request);                                                // (2)
        adjustBalance(owner, request, from, to);                                     // (3) KURAL 2
        request.setDepartmentSnapshot(owner.getDepartment()); // A draft may precede a department transfer.
        request.submit(context, Instant.now(clock));                                 // (4)
        return changed(actorId, request, "SUBMITTED");
    }

    // ===================================================================== KARARLAR

    /** 1. kademe: talep sahibinin departmanının KAYITLI yöneticisi onaylar/reddeder. */
    @Transactional
    public LeaveRequestView decideAsManager(Long actorId, Long leaveRequestId,
                                            LeaveDecision decision, String comment) {
        return decide(Stage.MANAGER, actorId, leaveRequestId, decision, comment);
    }

    /** 2. kademe: İK rolündeki biri onaylar/reddeder (kendi talebi hariç). */
    @Transactional
    public LeaveRequestView decideAsHr(Long actorId, Long leaveRequestId,
                                       LeaveDecision decision, String comment) {
        return decide(Stage.HR, actorId, leaveRequestId, decision, comment);
    }

    private LeaveRequestView decide(Stage stage, Long actorId, Long leaveRequestId,
                                    LeaveDecision decision, String comment) {
        if(databaseContext!=null)databaseContext.set(actorId,stage.name()+"_"+decision);
        Objects.requireNonNull(decision, "decision");
        Employee actor = loadActiveEmployee(actorId);
        LeaveRequest request = loadRequest(leaveRequestId);
        Employee owner = request.getEmployee();

        // KURAL 1: kimse kendi talebini onaylayamaz/reddedemez. Her şeyden ÖNCE kontrol edilir ki
        // kişi, yetkisi olsa bile (ör. kendi talebini onaylayan İK) hiçbir yoldan geçemesin.
        if (owner.getId().equals(actor.getId())) {
            throw new SelfApprovalException(actor.getId(), request.getId());
        }
        requireStageAuthority(stage, actor, owner);

        boolean approve = decision == LeaveDecision.APPROVE;
        String normalizedComment = normalize(comment);
        if (!approve && normalizedComment == null) {
            throw new InvalidLeaveRequestException("Ret kararı için gerekçe yazmak zorunludur");
        }

        LeaveStatus from = request.getStatus();
        LeaveStatus to = LeaveStateMachine.next(from, stage.event(approve), TransitionContext.NONE);
        adjustBalance(owner, request, from, to);   // ret ise rezerve edilen günler iade edilir

        Instant now = Instant.now(clock);
        if (stage == Stage.MANAGER) {
            request.recordManagerDecision(approve, actor, normalizedComment, now);
        } else {
            request.recordHrDecision(approve, actor, normalizedComment, now);
        }
        return changed(actorId, request, stage.name() + "_" + decision.name());
    }

    // ===================================================================== İPTAL

    /**
     * Talep sahibi talebini iptal eder (taslak, bekleyen veya henüz başlamamış onaylı talep).
     * Rezerve edilmiş yıllık izin günleri iade edilir.
     */
    @Transactional
    public LeaveRequestView cancel(Long actorId, Long leaveRequestId) {
        if(databaseContext!=null)databaseContext.set(actorId,"CANCEL_LEAVE");
        Employee actor = loadActiveEmployee(actorId);
        LeaveRequest request = loadRequest(leaveRequestId);
        Employee owner = request.getEmployee();
        requireOwner(actor, owner, "Yalnızca talep sahibi talebini iptal edebilir");

        boolean alreadyStarted = !request.getStartDate().isAfter(LocalDate.now(clock));
        TransitionContext context = TransitionContext.forCancel(alreadyStarted);
        LeaveStatus from = request.getStatus();
        LeaveStatus to = LeaveStateMachine.next(from, LeaveEvent.CANCEL, context);

        adjustBalance(owner, request, from, to);
        request.cancel(context);
        return changed(actorId, request, "CANCELLED");
    }

    // ===================================================================== yardımcılar

    /**
     * Bakiye rezervasyonu, durumun {@code reservesLeaveBalance()} özelliğini izler:
     * rezervesiz -> rezerveli geçişte düşer (yetersizse İSTİSNA, hiçbir şey değişmez), rezerveli ->
     * rezervesiz geçişte iade edilir. Yalnızca yıllık izin etkilenir.
     */
    private void adjustBalance(Employee owner, LeaveRequest request, LeaveStatus from, LeaveStatus to) {
        if (request.getLeaveType() != LeaveType.ANNUAL) {
            return;
        }
        boolean wasReserved = from.reservesLeaveBalance();
        boolean willReserve = to.reservesLeaveBalance();
        if (!wasReserved && willReserve) {
            owner.reserveLeaveDays(request.getTotalDays());
        } else if (wasReserved && !willReserve) {
            owner.releaseLeaveDays(request.getTotalDays());
        }
    }

    /**
     * Yönetici adımı gerekli mi? Talep sahibinin departmanında, kendisinden başka ve AKTİF bir
     * yönetici varsa evet. Aksi halde (kendisi yönetici / yönetici yok / yönetici pasif) talep
     * doğrudan İK onayına gider; yoksa kimsenin onaylayamayacağı bir talep sonsuza dek bekler.
     */
    private boolean requiresManagerStage(Employee owner) {
        Employee manager = owner.getDepartment().getManager();
        return manager != null
                && manager.getStatus() == EmploymentStatus.ACTIVE
                && !manager.getId().equals(owner.getId());
    }

    private void requireStageAuthority(Stage stage, Employee actor, Employee owner) {
        switch (stage) {
            case MANAGER -> {
                Employee registered = owner.getDepartment().getManager();
                boolean isRegisteredManager = registered != null && registered.getId().equals(actor.getId());
                if (!isRegisteredManager || !actor.hasRole(RoleName.DEPARTMENT_MANAGER)) {
                    throw new LeaveAuthorityException(
                            "Bu talep için yönetici kararı verme yetkiniz yok: yalnızca talep sahibinin "
                                    + "departman yöneticisi karar verebilir");
                }
            }
            case HR -> {
                if (!actor.hasRole(RoleName.HR)) {
                    throw new LeaveAuthorityException("İK kararı verme yetkiniz yok");
                }
            }
        }
    }

    private void requireOwner(Employee actor, Employee owner, String message) {
        if (!owner.getId().equals(actor.getId())) {
            throw new LeaveAuthorityException(message);
        }
    }

    private void rejectIfOverlapping(LeaveRequest request) {
        long overlapping = leaveRequests.countOverlapping(request.getEmployee().getId(),
                request.getStartDate(), request.getEndDate(), CALENDAR_OCCUPYING_STATUSES, request.getId());
        if (overlapping > 0) {
            throw new LeaveOverlapException("Bu tarih aralığı, bekleyen veya onaylı başka bir izin talebinizle çakışıyor");
        }
    }

    private int validateAndCountDays(CreateLeaveCommand command) {
        if (command == null || command.leaveType() == null
                || command.startDate() == null || command.endDate() == null) {
            throw new InvalidLeaveRequestException("İzin türü, başlangıç ve bitiş tarihi zorunludur");
        }
        if (command.endDate().isBefore(command.startDate())) {
            throw new InvalidLeaveRequestException("Bitiş tarihi başlangıç tarihinden önce olamaz");
        }
        if (java.time.temporal.ChronoUnit.DAYS.between(command.startDate(), command.endDate()) + 1 > MAX_SPAN_DAYS) {
            throw new InvalidLeaveRequestException("Tek talep en fazla " + MAX_SPAN_DAYS + " günü kapsayabilir");
        }
        if (command.reason() != null && command.reason().length() > MAX_TEXT_LENGTH) {
            throw new InvalidLeaveRequestException("Gerekçe en fazla " + MAX_TEXT_LENGTH + " karakter olabilir");
        }
        int days = workingDays.countWorkingDays(command.startDate(), command.endDate());
        if (days <= 0) {
            throw new InvalidLeaveRequestException("Seçilen tarih aralığında iş günü yok");
        }
        return days;
    }

    /** Boş metni null'a çevirir, kenar boşluklarını atar; DB'ye boş string yazılmaz. */
    private String normalize(String text) {
        if (text == null || text.isBlank()) {
            return null;
        }
        String stripped = text.strip();
        if (stripped.length() > MAX_TEXT_LENGTH) {
            throw new InvalidLeaveRequestException("Metin en fazla " + MAX_TEXT_LENGTH + " karakter olabilir");
        }
        return stripped;
    }

    private Employee loadActiveEmployee(Long employeeId) {
        Employee employee = employeeId == null ? null : employees.findById(employeeId).orElse(null);
        if (employee == null) {
            throw new LeaveAuthorityException("Kullanıcı bulunamadı");
        }
        if (employee.getStatus() != EmploymentStatus.ACTIVE) {
            throw new LeaveAuthorityException("Hesap aktif değil");
        }
        return employee;
    }

    private LeaveRequest loadRequest(Long leaveRequestId) {
        return leaveRequests.findById(leaveRequestId)
                .orElseThrow(() -> new LeaveRequestNotFoundException(leaveRequestId));
    }

    /**
     * Değişikliği HEMEN veritabanına yazar. İyimser kilit çakışması ve çakışma kısıtı ihlali
     * bu satırda, işlemin İÇİNDE ortaya çıkar ve anlaşılır iş istisnalarına çevrilir
     * (commit anına bırakılsaydı servisin dışında ham bir hata olarak patlardı).
     */
    private LeaveRequest flush(LeaveRequest request) {
        try {
            return leaveRequests.saveAndFlush(request);
        } catch (OptimisticLockingFailureException e) {
            throw new LeaveConcurrentModificationException(request.getId(), e);
        } catch (DataIntegrityViolationException e) {
            if (causedByConstraint(e, OVERLAP_CONSTRAINT)) {
                // Ön kontrol (rejectIfOverlapping) ile INSERT/UPDATE arasındaki yarış durumu.
                throw new LeaveOverlapException(
                        "Bu tarih aralığı, bekleyen veya onaylı başka bir izin talebinizle çakışıyor", e);
            }
            throw e;
        }
    }

    private static boolean causedByConstraint(Throwable error, String constraintName) {
        for (Throwable t = error; t != null; t = (t.getCause() == t ? null : t.getCause())) {
            if (t.getMessage() != null && t.getMessage().contains(constraintName)) {
                return true;
            }
        }
        return false;
    }
}
