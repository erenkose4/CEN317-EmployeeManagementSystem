package tr.edu.cu.ems.web;
import jakarta.validation.Valid;
import java.util.*;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;
import tr.edu.cu.ems.security.*;
import tr.edu.cu.ems.service.*;
import tr.edu.cu.ems.service.ManagementInputs.*;
@RestController @RequestMapping("/api/workspace")
public class WorkspaceController {
    private final ManagementService service;
    public WorkspaceController(ManagementService service){this.service=service;}
    @PreAuthorize(Policies.PROFILE_READ_OWN) @GetMapping("/home")
    public Map<String,Object> home(@AuthenticationPrincipal AuthenticatedEmployee me){return service.home(me);}
    @PreAuthorize(Policies.PROFILE_READ_OWN) @GetMapping("/profile")
    public Map<String,Object> profile(@AuthenticationPrincipal AuthenticatedEmployee me){return service.employee(me.getEmployeeId());}
    @PreAuthorize(Policies.PROFILE_READ_OWN) @GetMapping("/career")
    public List<Map<String,Object>> career(@AuthenticationPrincipal AuthenticatedEmployee me){return service.career(me.getEmployeeId());}
    @PreAuthorize(Policies.LEAVE_READ_OWN) @GetMapping("/leave-grants")
    public List<Map<String,Object>> grants(@AuthenticationPrincipal AuthenticatedEmployee me){return service.grants(me.getEmployeeId());}
    @PreAuthorize(Policies.PROFILE_READ_OWN) @GetMapping("/notifications")
    public List<Map<String,Object>> notifications(@AuthenticationPrincipal AuthenticatedEmployee me){return service.notifications(me.getEmployeeId());}
    @PreAuthorize(Policies.PROFILE_READ_OWN) @PostMapping("/notifications/{id}/read")
    public Map<String,Boolean> read(@PathVariable Long id,@AuthenticationPrincipal AuthenticatedEmployee me){service.readNotification(me.getEmployeeId(),id);return Map.of("ok",true);}
    @PreAuthorize(Policies.PROFILE_READ_OWN) @GetMapping("/activity")
    public List<Map<String,Object>> activity(@AuthenticationPrincipal AuthenticatedEmployee me){return service.audit(me);}
    @PreAuthorize(Policies.LEAVE_READ_OWN) @GetMapping("/calendar")
    public Map<String,Object> calendar(@AuthenticationPrincipal AuthenticatedEmployee me,@RequestParam int year,@RequestParam int month){return service.calendar(me,year,month);}
    @PreAuthorize(Policies.DEPARTMENT_LIST) @GetMapping("/holidays")
    public List<Map<String,Object>> holidays(){return service.holidays();}
    @PreAuthorize(Policies.DEPARTMENT_MANAGE) @PostMapping("/holidays")
    public Map<String,Boolean> holiday(@AuthenticationPrincipal AuthenticatedEmployee me,@Valid @RequestBody HolidayInput body){service.holiday(me.getEmployeeId(),body);return Map.of("ok",true);}
    @PreAuthorize(Policies.PERFORMANCE_READ_OWN) @GetMapping("/review-cycles")
    public List<Map<String,Object>> cycles(){return service.cycles();}
    @PreAuthorize(Policies.DEPARTMENT_MANAGE) @PostMapping("/review-cycles")
    public Map<String,Boolean> cycle(@AuthenticationPrincipal AuthenticatedEmployee me,@Valid @RequestBody CycleInput body){service.cycle(me.getEmployeeId(),body);return Map.of("ok",true);}
    @PreAuthorize(Policies.DEPARTMENT_MANAGE) @PostMapping("/review-cycles/{id}/close")
    public Map<String,Boolean> closeCycle(@PathVariable Long id,@AuthenticationPrincipal AuthenticatedEmployee me){service.closeCycle(me.getEmployeeId(),id);return Map.of("ok",true);}
    @PreAuthorize(Policies.CAN_VIEW_LEAVE) @GetMapping("/leave-context/{id}")
    public Map<String,Object> leaveContext(@PathVariable Long id,@AuthenticationPrincipal AuthenticatedEmployee me){return service.leaveContext(me,id);}
    @PreAuthorize(Policies.PROFILE_UPDATE_OWN) @PostMapping("/password")
    public Map<String,Boolean> password(@AuthenticationPrincipal AuthenticatedEmployee me,@Valid @RequestBody OwnPasswordInput body){service.changePassword(me.getEmployeeId(),body);return Map.of("ok",true);}
}
