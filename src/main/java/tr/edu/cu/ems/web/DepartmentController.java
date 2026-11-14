package tr.edu.cu.ems.web;
import jakarta.validation.Valid;
import java.util.*;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;
import tr.edu.cu.ems.security.*;
import tr.edu.cu.ems.service.*;
import tr.edu.cu.ems.service.ManagementInputs.*;
import tr.edu.cu.ems.service.dto.LeaveRequestView;
@RestController @RequestMapping("/api/departments")
public class DepartmentController {
    private final LeaveRequestService leaves;
    private ManagementService service;
    public DepartmentController(LeaveRequestService leaves){this.leaves=leaves;}
    @org.springframework.beans.factory.annotation.Autowired
    public void setManagement(ManagementService service){this.service=service;}
    @PreAuthorize(Policies.DEPARTMENT_LIST) @GetMapping
    public List<Map<String,Object>> list(@AuthenticationPrincipal AuthenticatedEmployee me){
        var rows=service.departments();
        if(me.has(Permission.DEPARTMENT_MANAGE))return rows;
        return rows.stream().map(row -> {
            if(me.has(Permission.EMPLOYEE_READ_DEPARTMENT)&&me.managesDepartment(((Number)row.get("id")).longValue()))return row;
            return Map.<String,Object>of("id",row.get("id"),"code",row.get("code"),"name",row.get("name"));
        }).toList();
    }
    @PreAuthorize(Policies.DEPARTMENT_MANAGE) @PostMapping
    public Map<String,Object> create(@AuthenticationPrincipal AuthenticatedEmployee me,@Valid @RequestBody DepartmentInput body){return service.saveDepartment(me.getEmployeeId(),null,body);}
    @PreAuthorize(Policies.DEPARTMENT_MANAGE) @PutMapping("/{id}")
    public Map<String,Object> update(@PathVariable Long id,@AuthenticationPrincipal AuthenticatedEmployee me,@Valid @RequestBody DepartmentInput body){return service.saveDepartment(me.getEmployeeId(),id,body);}
    @PreAuthorize(Policies.DEPARTMENT_MANAGE) @PutMapping("/{id}/manager")
    public Map<String,Object> assignManager(@PathVariable Long id,@AuthenticationPrincipal AuthenticatedEmployee me,@Valid @RequestBody ManagerInput body){return service.assignManager(me.getEmployeeId(),id,body);}
    @PreAuthorize(Policies.CAN_ACCESS_DEPARTMENT_EMPLOYEES) @GetMapping("/{departmentId}/employees")
    public Map<String,Object> listEmployees(@PathVariable Long departmentId,@RequestParam(defaultValue="") String q,
        @RequestParam(defaultValue="") String status,@RequestParam(defaultValue="0") int page,@RequestParam(defaultValue="20") int size){return service.employees(q,status,departmentId,page,size);}
    @PreAuthorize(Policies.CAN_ACCESS_DEPARTMENT_LEAVES) @GetMapping("/{departmentId}/leave-requests")
    public List<LeaveRequestView> listLeaveRequests(@PathVariable Long departmentId){return leaves.listDepartment(departmentId);}
}
