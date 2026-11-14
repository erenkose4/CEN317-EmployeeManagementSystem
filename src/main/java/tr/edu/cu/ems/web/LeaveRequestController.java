package tr.edu.cu.ems.web;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.RequestBody;
import tr.edu.cu.ems.security.AuthenticatedEmployee;
import tr.edu.cu.ems.service.LeaveRequestService;
import tr.edu.cu.ems.service.LeaveDecision;
import tr.edu.cu.ems.service.dto.LeaveRequestView;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import tr.edu.cu.ems.security.Policies;

/**
 * İzin talepleri ve onay iş akışı. Talep OLUŞTURMA ve kendi taleplerini listeleme
 * {@code /api/me/leave-requests} altındadır (MeController).
 *
 * <pre>
 * UÇ NOKTA                                      | ÇALIŞAN | DEPT.YÖN.        | HR        | SİS.ADMİN
 * ----------------------------------------------+---------+------------------+-----------+----------
 * GET  /api/leave-requests                      | -       | -                | T         | -
 * GET  /api/leave-requests/{id}                 | K       | K, D             | T         | K
 * POST /api/leave-requests/{id}/cancel          | K       | K                | K         | K
 * POST /api/leave-requests/{id}/manager-decision| -       | D (k.h.)         | -         | -
 * POST /api/leave-requests/{id}/hr-decision     | -       | -                | T (k.h.)  | -
 * </pre>
 * Bu sınıf yalnızca "KİM karar verebilir" sorusunu yanıtlar. Talebin o anki DURUMUNA göre
 * kararın geçerli olup olmadığı (ör. yalnızca PENDING_MANAGER_APPROVAL için yönetici kararı)
 * workflow servisinin (durum makinesi) sorumluluğudur.
 */
@RestController
@RequestMapping("/api/leave-requests")
public class LeaveRequestController {
    private final LeaveRequestService leaves;

    public LeaveRequestController(LeaveRequestService leaves) {
        this.leaves = leaves;
    }

    @PreAuthorize(Policies.LEAVE_READ_ALL)
    @GetMapping
    public java.util.List<LeaveRequestView> listAll() {
        return leaves.listAll();
    }

    @PreAuthorize(Policies.CAN_VIEW_LEAVE)
    @GetMapping("/{id}")
    public LeaveRequestView get(@PathVariable Long id) {
        return leaves.get(id);
    }

    @PreAuthorize(Policies.LEAVE_CREATE_OWN)
    @PostMapping("/{id}/submit")
    public LeaveRequestView submit(@PathVariable Long id,
            @AuthenticationPrincipal AuthenticatedEmployee me) {
        // Service ayrıca talep sahipliğini doğrular; HR bile başkasının taslağını gönderemez.
        return leaves.submit(me.getEmployeeId(), id);
    }

    @PreAuthorize(Policies.CAN_CANCEL_LEAVE)
    @PostMapping("/{id}/cancel")
    public LeaveRequestView cancel(@PathVariable Long id,
            @AuthenticationPrincipal AuthenticatedEmployee me) {
        return leaves.cancel(me.getEmployeeId(), id);
    }

    @PreAuthorize(Policies.CAN_DECIDE_LEAVE_AS_MANAGER)
    @PostMapping("/{id}/manager-decision")
    public LeaveRequestView decideAsManager(@PathVariable Long id,
            @AuthenticationPrincipal AuthenticatedEmployee me, @Valid @RequestBody DecisionRequest body) {
        return leaves.decideAsManager(me.getEmployeeId(), id, body.decision(), body.comment());
    }

    @PreAuthorize(Policies.CAN_DECIDE_LEAVE_AS_HR)
    @PostMapping("/{id}/hr-decision")
    public LeaveRequestView decideAsHr(@PathVariable Long id,
            @AuthenticationPrincipal AuthenticatedEmployee me, @Valid @RequestBody DecisionRequest body) {
        return leaves.decideAsHr(me.getEmployeeId(), id, body.decision(), body.comment());
    }

    public record DecisionRequest(@NotNull LeaveDecision decision, @Size(max = 500) String comment) {}
}
