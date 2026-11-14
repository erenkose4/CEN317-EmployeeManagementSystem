package tr.edu.cu.ems.security;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import java.util.List;
import org.junit.jupiter.api.*;
import org.springframework.mock.web.*;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.test.util.ReflectionTestUtils;
import tr.edu.cu.ems.domain.enums.RoleName;
class SessionRefreshFilterTest {
    UserDetailsService users=mock(UserDetailsService.class);
    AuthenticatedEmployee user(RoleName role){return AuthenticatedEmployee.of(10L,"test@ems.local","unused","Test",1L,null,List.of(role),true);}
    void login(AuthenticatedEmployee principal){SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken(principal,null,principal.getAuthorities()));}
    @AfterEach void clear(){SecurityContextHolder.clearContext();}
    @Test void revokesOldPermissionsOnTheNextRequest() throws Exception {
        login(user(RoleName.HR));when(users.loadUserByUsername("test@ems.local")).thenReturn(user(RoleName.EMPLOYEE));
        var response=new MockHttpServletResponse();var called=new boolean[1];
        new SessionRefreshFilter(users).doFilter(new MockHttpServletRequest("GET","/api/me"),response,(req,res)->called[0]=true);
        assertTrue(called[0]);var current=(AuthenticatedEmployee)SecurityContextHolder.getContext().getAuthentication().getPrincipal();
        assertFalse(current.has(Permission.SALARY_READ_ALL));assertNull(current.getPassword());
    }
    @Test void passwordResetInvalidatesExistingSession() throws Exception {
        login(user(RoleName.EMPLOYEE));var changed=user(RoleName.EMPLOYEE);ReflectionTestUtils.setField(changed,"authVersion",1L);
        when(users.loadUserByUsername("test@ems.local")).thenReturn(changed);
        var request=new MockHttpServletRequest("GET","/api/me");var session=(MockHttpSession)request.getSession();
        var response=new MockHttpServletResponse();var called=new boolean[1];
        new SessionRefreshFilter(users).doFilter(request,response,(req,res)->called[0]=true);
        assertEquals(401,response.getStatus());assertFalse(called[0]);assertTrue(session.isInvalid());assertNull(SecurityContextHolder.getContext().getAuthentication());
    }
}
