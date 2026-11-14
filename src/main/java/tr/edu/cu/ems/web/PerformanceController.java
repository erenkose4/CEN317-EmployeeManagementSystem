package tr.edu.cu.ems.web;
import jakarta.validation.Valid;
import java.util.*;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;
import tr.edu.cu.ems.security.*;
import tr.edu.cu.ems.service.ManagementService;
import tr.edu.cu.ems.service.ManagementInputs.*;
@RestController
public class PerformanceController {
    private final ManagementService service;
    public PerformanceController(ManagementService service){this.service=service;}
    @PreAuthorize(Policies.CAN_VIEW_PERFORMANCE) @GetMapping("/api/employees/{employeeId}/performance-records")
    public List<Map<String,Object>> list(@PathVariable Long employeeId,@AuthenticationPrincipal AuthenticatedEmployee me){return service.performance(employeeId,me);}
    @PreAuthorize(Policies.CAN_WRITE_PERFORMANCE) @PostMapping("/api/employees/{employeeId}/performance-records")
    public Map<String,Object> create(@PathVariable Long employeeId,@AuthenticationPrincipal AuthenticatedEmployee me,@Valid @RequestBody PerformanceInput body){return service.savePerformance(me.getEmployeeId(),employeeId,null,body);}
    @PreAuthorize(Policies.CAN_EDIT_PERFORMANCE_RECORD) @PutMapping("/api/performance-records/{id}")
    public Map<String,Object> update(@PathVariable Long id,@AuthenticationPrincipal AuthenticatedEmployee me,@Valid @RequestBody PerformanceInput body){return service.savePerformance(me.getEmployeeId(),service.performanceOwner(id),id,body);}
}
