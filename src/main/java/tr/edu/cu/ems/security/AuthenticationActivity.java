package tr.edu.cu.ems.security;
import org.springframework.context.event.EventListener;
import org.springframework.security.authentication.event.AuthenticationSuccessEvent;
import org.springframework.security.authentication.event.LogoutSuccessEvent;
import org.springframework.stereotype.Component;
import tr.edu.cu.ems.service.ActivityService;
@Component
public class AuthenticationActivity {
    private final ActivityService activity;
    public AuthenticationActivity(ActivityService activity){this.activity=activity;}
    @EventListener public void login(AuthenticationSuccessEvent event){
        if(event.getAuthentication().getPrincipal() instanceof AuthenticatedEmployee me)
            activity.audit(me.getEmployeeId(),"ACCOUNT","LOGIN",me.getEmployeeId(),"Hesap girişi başarılı.");
    }
    @EventListener public void logout(LogoutSuccessEvent event){
        if(event.getAuthentication()!=null&&event.getAuthentication().getPrincipal() instanceof AuthenticatedEmployee me)
            activity.audit(me.getEmployeeId(),"ACCOUNT","LOGOUT",me.getEmployeeId(),"Hesaptan çıkış yapıldı.");
    }
}
