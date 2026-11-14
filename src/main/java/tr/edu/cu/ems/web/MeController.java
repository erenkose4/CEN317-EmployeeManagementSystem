package tr.edu.cu.ems.web;

import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.RequestBody;
import java.net.URI;
import java.util.List;
import tr.edu.cu.ems.service.LeaveRequestService;
import tr.edu.cu.ems.service.CreateLeaveCommand;
import tr.edu.cu.ems.service.dto.LeaveRequestView;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import tr.edu.cu.ems.security.AuthenticatedEmployee;
import tr.edu.cu.ems.security.Policies;
import tr.edu.cu.ems.web.dto.MeResponse;

/**
 * "Kendi kaydım" uç noktaları. URL'de çalışan id'si YOKTUR: kimlik her zaman oturumdan
 * gelir, bu yüzden başkasının kaydına erişmek (IDOR) yapısal olarak mümkün değildir.
 * Yetki: tüm roller (EMPLOYEE tabanı). Ayrıntılı matris: RolePermissionMatrix.
 */
@RestController
@RequestMapping("/api/me")
public class MeController {
    private final LeaveRequestService leaves;
    private tr.edu.cu.ems.service.ManagementService management;
    @org.springframework.beans.factory.annotation.Autowired
    public void setManagement(tr.edu.cu.ems.service.ManagementService service) { this.management=service; }

    public MeController(LeaveRequestService leaves) {
        this.leaves = leaves;
    }


    /** GERÇEK uç nokta: kullanıcı, rolleri ve izinleri (arayüz menüsü için). */
    @PreAuthorize(Policies.PROFILE_READ_OWN)
    @GetMapping
    public MeResponse me(@AuthenticationPrincipal AuthenticatedEmployee me) {
        return MeResponse.from(me);
    }

    @PreAuthorize(Policies.LEAVE_READ_OWN)
    @GetMapping("/leave-balance")
    public java.util.Map<String, Integer> leaveBalance(@AuthenticationPrincipal AuthenticatedEmployee me) {
        return java.util.Map.of("availableDays", leaves.availableBalance(me.getEmployeeId()));
    }

    @PreAuthorize(Policies.PROFILE_UPDATE_OWN)
    @PatchMapping("/profile")
    public java.util.Map<String,Object> updateOwnProfile(@AuthenticationPrincipal AuthenticatedEmployee me,
            @jakarta.validation.Valid @RequestBody tr.edu.cu.ems.service.ManagementInputs.ProfileInput body) {
        return management.profile(me.getEmployeeId(), body);
    }

    @PreAuthorize(Policies.SALARY_READ_OWN)
    @GetMapping("/salary")
    public java.util.Map<String,Object> ownSalary(@AuthenticationPrincipal AuthenticatedEmployee me) {
        return management.salary(me.getEmployeeId());
    }

    @PreAuthorize(Policies.LEAVE_CREATE_OWN)
    @PostMapping("/leave-requests")
    public ResponseEntity<LeaveRequestView> createOwnLeaveRequest(
            @AuthenticationPrincipal AuthenticatedEmployee me, @RequestBody CreateLeaveCommand command) {
        LeaveRequestView created = leaves.createDraft(me.getEmployeeId(), command);
        return ResponseEntity.created(URI.create("/api/leave-requests/" + created.id())).body(created);
    }

    @PreAuthorize(Policies.LEAVE_READ_OWN)
    @GetMapping("/leave-requests")
    public List<LeaveRequestView> listOwnLeaveRequests(@AuthenticationPrincipal AuthenticatedEmployee me) {
        return leaves.listOwn(me.getEmployeeId());
    }

    @PreAuthorize(Policies.PERFORMANCE_READ_OWN)
    @GetMapping("/performance-records")
    public java.util.List<java.util.Map<String,Object>> listOwnPerformanceRecords(@AuthenticationPrincipal AuthenticatedEmployee me) {
        return management.performance(me.getEmployeeId(),me);
    }
}
