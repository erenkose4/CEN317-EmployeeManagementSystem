package tr.edu.cu.ems.web;
import jakarta.validation.Valid;
import java.net.URI;
import java.util.*;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;
import tr.edu.cu.ems.security.*;
import tr.edu.cu.ems.service.ManagementService;
import tr.edu.cu.ems.service.ManagementInputs.*;
@RestController @RequestMapping("/api/employees")
public class EmployeeController {
    private final ManagementService service;
    public EmployeeController(ManagementService service){this.service=service;}
    @PreAuthorize(Policies.EMPLOYEE_READ_ALL) @GetMapping
    public Map<String,Object> listAll(@RequestParam(defaultValue="") String q,@RequestParam(defaultValue="") String status,
        @RequestParam(required=false) Long departmentId,@RequestParam(defaultValue="0") int page,@RequestParam(defaultValue="20") int size){return service.employees(q,status,departmentId,page,size);}
    @PreAuthorize(Policies.EMPLOYEE_CREATE) @PostMapping
    public ResponseEntity<Map<String,Object>> create(@AuthenticationPrincipal AuthenticatedEmployee me,@Valid @RequestBody EmployeeInput body){var created=service.createEmployee(me.getEmployeeId(),body);return ResponseEntity.created(URI.create("/api/employees/"+created.get("id"))).body(created);}
    @PreAuthorize(Policies.CAN_VIEW_EMPLOYEE) @GetMapping("/{id}")
    public Map<String,Object> get(@PathVariable Long id){return service.employee(id);}
    @PreAuthorize(Policies.EMPLOYEE_UPDATE) @PutMapping("/{id}")
    public Map<String,Object> update(@PathVariable Long id,@AuthenticationPrincipal AuthenticatedEmployee me,@Valid @RequestBody EmployeeInput body){return service.updateEmployee(me.getEmployeeId(),id,body);}
    @PreAuthorize(Policies.CAN_TERMINATE_EMPLOYEE) @PostMapping("/{id}/terminate")
    public Map<String,Object> terminate(@PathVariable Long id,@AuthenticationPrincipal AuthenticatedEmployee me,@Valid @RequestBody TerminationInput body){return service.terminate(me.getEmployeeId(),id,body);}
    @PreAuthorize(Policies.CAN_VIEW_SALARY) @GetMapping("/{id}/salary")
    public Map<String,Object> getSalary(@PathVariable Long id){return service.salary(id);}
    @PreAuthorize(Policies.CAN_UPDATE_SALARY) @PutMapping("/{id}/salary")
    public Map<String,Object> updateSalary(@PathVariable Long id,@AuthenticationPrincipal AuthenticatedEmployee me,@Valid @RequestBody SalaryInput body){return service.saveSalary(me.getEmployeeId(),id,body);}
    @PreAuthorize(Policies.CAN_VIEW_EMPLOYEE) @GetMapping("/{id}/career")
    public List<Map<String,Object>> career(@PathVariable Long id){return service.career(id);}
    @PreAuthorize(Policies.CAN_GRANT_LEAVE) @PostMapping("/{id}/leave-grants")
    public Map<String,Boolean> grant(@PathVariable Long id,@AuthenticationPrincipal AuthenticatedEmployee me,@Valid @RequestBody GrantInput body){service.grant(me.getEmployeeId(),id,body);return Map.of("ok",true);}
}
