package tr.edu.cu.ems.security;

import jakarta.servlet.*;
import jakarta.servlet.http.*;
import java.io.IOException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.web.filter.OncePerRequestFilter;

/** Every request reloads authority and department scope; password resets invalidate old sessions. */
public final class SessionRefreshFilter extends OncePerRequestFilter {
    private final UserDetailsService users;
    public SessionRefreshFilter(UserDetailsService users) { this.users=users; }
    @Override protected void doFilterInternal(HttpServletRequest req,HttpServletResponse res,FilterChain chain)
            throws IOException,ServletException {
        var auth=SecurityContextHolder.getContext().getAuthentication();
        if(auth!=null&&auth.getPrincipal() instanceof AuthenticatedEmployee previous) {
            try {
                var refreshed=users.loadUserByUsername(previous.getUsername());
                if(!(refreshed instanceof AuthenticatedEmployee current)||!current.isEnabled()
                        ||current.getAuthVersion()!=previous.getAuthVersion())throw new UsernameNotFoundException("Oturum geçersiz");
                current.eraseCredentials();var replacement=new UsernamePasswordAuthenticationToken(current,null,current.getAuthorities());
                replacement.setDetails(auth.getDetails());SecurityContextHolder.getContext().setAuthentication(replacement);
            }catch(UsernameNotFoundException e) {
                SecurityContextHolder.clearContext();if(req.getSession(false)!=null)req.getSession(false).invalidate();
                if(req.getRequestURI().startsWith("/api/")) {res.setStatus(401);res.setContentType("application/json;charset=UTF-8");res.getWriter().write("{\"error\":\"Hesabınız veya parolanız değişti. Yeniden giriş yapın.\"}");}
                else res.sendRedirect("/login.html?expired");return;
            }
        }
        chain.doFilter(req,res);
    }
}
