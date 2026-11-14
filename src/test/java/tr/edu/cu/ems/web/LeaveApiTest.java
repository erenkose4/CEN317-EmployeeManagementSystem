package tr.edu.cu.ems.web;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.*;
import org.springframework.context.annotation.*;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.method.annotation.AuthenticationPrincipalArgumentResolver;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import tr.edu.cu.ems.domain.enums.RoleName;
import tr.edu.cu.ems.domain.exception.*;
import tr.edu.cu.ems.security.*;
import tr.edu.cu.ems.service.*;

class LeaveApiTest {
    @Configuration
    @EnableMethodSecurity
    static class Config {
        @Bean DatabaseOperationContext databaseContext() { return mock(DatabaseOperationContext.class); }
        @Bean LeaveActivityService activity() { return mock(LeaveActivityService.class); }
        @Bean ManagementService management() { return mock(ManagementService.class); }
        @Bean LeaveRequestService leaves() { return mock(LeaveRequestService.class); }
        @Bean OwnershipLookup lookup() { return mock(OwnershipLookup.class); }
        @Bean(name = "authz") AuthorizationPolicies authz(OwnershipLookup lookup) {
            return new AuthorizationPolicies(lookup);
        }
        @Bean MeController me(LeaveRequestService leaves) { return new MeController(leaves); }
        @Bean LeaveRequestController requests(LeaveRequestService leaves) {
            return new LeaveRequestController(leaves);
        }
        @Bean DepartmentController departments(LeaveRequestService leaves) {
            return new DepartmentController(leaves);
        }
    }

    AnnotationConfigApplicationContext context;
    LeaveRequestService leaves;
    OwnershipLookup lookup;
    MockMvc mvc;

    @BeforeEach void setup() {
        context = new AnnotationConfigApplicationContext(Config.class);
        leaves = context.getBean(LeaveRequestService.class);
        lookup = context.getBean(OwnershipLookup.class);
        mvc = MockMvcBuilders.standaloneSetup(context.getBean(MeController.class),
                context.getBean(LeaveRequestController.class), context.getBean(DepartmentController.class))
                .setCustomArgumentResolvers(new AuthenticationPrincipalArgumentResolver())
                .setControllerAdvice(new LeaveExceptionHandler()).build();
        clearInvocations(leaves);
        login(10L, null, RoleName.EMPLOYEE);
    }
    @AfterEach void cleanup() { SecurityContextHolder.clearContext(); context.close(); }

    AuthenticatedEmployee login(Long id, Long managed, RoleName role) {
        var user = AuthenticatedEmployee.of(id, "test@ems.local", "unused", "Test", 1L,
                managed, List.of(role), true);
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(user, null, user.getAuthorities()));
        return user;
    }

    @Test void createsDraftForAuthenticatedEmployeeIgnoringInjectedOwner() throws Exception {
        var draft = new tr.edu.cu.ems.service.dto.LeaveRequestView(42L, 10L,
                tr.edu.cu.ems.domain.enums.LeaveType.ANNUAL, java.time.LocalDate.of(2027, 1, 4),
                java.time.LocalDate.of(2027, 1, 5), 2, "Test", tr.edu.cu.ems.domain.enums.LeaveStatus.DRAFT,
                null, null, null, null, null, null, null, 0L, "Test");
        when(leaves.createDraft(eq(10L), any())).thenReturn(draft);
        mvc.perform(post("/api/me/leave-requests").contentType("application/json")
                .content("""
                        {"employeeId":999,"leaveType":"ANNUAL","startDate":"2027-01-04",
                         "endDate":"2027-01-05","reason":"Test"}
                        """))
                .andExpect(status().isCreated()).andExpect(header().string("Location", "/api/leave-requests/42"))
                .andExpect(jsonPath("$.employeeId").value(10));
        verify(leaves).createDraft(eq(10L), any());
    }

    @Test void ownListAlwaysUsesAuthenticatedId() throws Exception {
        when(leaves.listOwn(10L)).thenReturn(List.of());
        mvc.perform(get("/api/me/leave-requests")).andExpect(status().isOk()).andExpect(content().json("[]"));
        verify(leaves).listOwn(10L);
    }

    @Test void submitUsesAuthenticatedActor() throws Exception {
        mvc.perform(post("/api/leave-requests/42/submit")).andExpect(status().isOk());
        verify(leaves).submit(10L, 42L);
    }

    @Test void employeeCannotListCompanyRequests() {
        assertThrows(AccessDeniedException.class, () -> context.getBean(LeaveRequestController.class).listAll());
        verifyNoInteractions(leaves);
    }

    @Test void managerCannotListOtherDepartment() {
        login(20L, 1L, RoleName.DEPARTMENT_MANAGER);
        assertThrows(AccessDeniedException.class,
                () -> context.getBean(DepartmentController.class).listLeaveRequests(2L));
        context.getBean(DepartmentController.class).listLeaveRequests(1L);
        verify(leaves).listDepartment(1L);
    }

    @Test void hrCannotDecideOwnLeave() {
        var hr = login(30L, null, RoleName.HR);
        when(lookup.ownerOfLeaveRequest(42L)).thenReturn(Optional.of(30L));
        assertThrows(AccessDeniedException.class, () -> context.getBean(LeaveRequestController.class)
                .decideAsHr(42L, hr, new LeaveRequestController.DecisionRequest(LeaveDecision.APPROVE, null)));
        verifyNoInteractions(leaves);
    }

    @Test void missingDecisionIsBadRequestAndDoesNotCallService() throws Exception {
        login(30L, null, RoleName.HR);
        mvc.perform(post("/api/leave-requests/42/hr-decision").contentType("application/json").content("{}"))
                .andExpect(status().isBadRequest());
        verifyNoInteractions(leaves);
    }

    @Test void malformedEnumIsBadRequest() throws Exception {
        mvc.perform(post("/api/me/leave-requests").contentType("application/json")
                .content("{\"leaveType\":\"UNKNOWN\"}"))
                .andExpect(status().isBadRequest());
        verifyNoInteractions(leaves);
    }

    @Test void serviceConflictIsReportedAs409() throws Exception {
        when(leaves.submit(10L, 42L)).thenThrow(new LeaveOverlapException("Tarih çakışması"));
        mvc.perform(post("/api/leave-requests/42/submit"))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.error").value("Tarih çakışması"));
    }

    @Test void invalidDatesAreReportedAs422() throws Exception {
        when(leaves.submit(10L, 42L)).thenThrow(new InvalidLeaveRequestException("Geçersiz tarih"));
        mvc.perform(post("/api/leave-requests/42/submit"))
                .andExpect(status().is(422)).andExpect(jsonPath("$.error").value("Geçersiz tarih"));
    }
}
