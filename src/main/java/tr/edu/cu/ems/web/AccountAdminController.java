package tr.edu.cu.ems.web;
import jakarta.validation.Valid;
import java.util.*;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;
import tr.edu.cu.ems.security.*;
import tr.edu.cu.ems.service.ManagementService;
import tr.edu.cu.ems.service.ManagementInputs.*;
@RestController @RequestMapping("/api/admin/accounts")
public class AccountAdminController {
    private final ManagementService service;
    public AccountAdminController(ManagementService service){this.service=service;}
    @PreAuthorize(Policies.ACCOUNT_READ_ALL) @GetMapping
    public List<Map<String,Object>> listAccounts(){return service.accounts();}
    @PreAuthorize(Policies.CAN_ASSIGN_ROLES) @PutMapping("/{id}/roles")
    public Map<String,Boolean> assignRoles(@PathVariable Long id,@AuthenticationPrincipal AuthenticatedEmployee me,@Valid @RequestBody RoleInput body){service.roles(me.getEmployeeId(),id,body);return Map.of("ok",true);}
    @PreAuthorize(Policies.CAN_CHANGE_ACCOUNT_STATUS) @PutMapping("/{id}/status")
    public Map<String,Boolean> changeStatus(@PathVariable Long id,@AuthenticationPrincipal AuthenticatedEmployee me,@Valid @RequestBody StatusInput body){service.status(me.getEmployeeId(),id,body);return Map.of("ok",true);}
    @PreAuthorize(Policies.ACCOUNT_PASSWORD_RESET) @PostMapping("/{id}/password-reset")
    public Map<String,Boolean> resetPassword(@PathVariable Long id,@AuthenticationPrincipal AuthenticatedEmployee me,@Valid @RequestBody PasswordInput body){service.resetPassword(me.getEmployeeId(),id,body.password());return Map.of("ok",true);}
}
