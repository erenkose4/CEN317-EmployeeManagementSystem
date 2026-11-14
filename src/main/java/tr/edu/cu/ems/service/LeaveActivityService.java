package tr.edu.cu.ems.service;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import tr.edu.cu.ems.domain.entity.LeaveRequest;
import tr.edu.cu.ems.domain.enums.LeaveStatus;
@Service
public class LeaveActivityService {
    private final ActivityService activity;private final JdbcTemplate db;
    public LeaveActivityService(ActivityService activity,JdbcTemplate db){this.activity=activity;this.db=db;}
    public void changed(Long actor,LeaveRequest r,String action) {
        Long owner=r.getEmployee().getId();
        activity.audit(actor,"LEAVE",action,owner,"İzin #"+r.getId()+" — "+r.getStatus());
        if(!actor.equals(owner))activity.notify(owner,"İzin talebiniz güncellendi","#"+r.getId()+" numaralı talebinizin durumu: "+r.getStatus());
        if(r.getStatus()==LeaveStatus.PENDING_MANAGER_APPROVAL&&r.getEmployee().getDepartment().getManager()!=null)
            activity.notify(r.getEmployee().getDepartment().getManager().getId(),"Onayınızı bekleyen izin talebi","#"+r.getId()+" numaralı talebi İzinler sayfasından inceleyebilirsiniz.");
        if(r.getStatus()==LeaveStatus.PENDING_HR_APPROVAL)
            db.queryForList("select e.id from employees e join employee_roles er on er.employee_id=e.id join roles ro on ro.id=er.role_id where ro.name='HR' and e.status='ACTIVE' and e.id<>?",Long.class,owner)
              .forEach(hr -> activity.notify(hr,"İK onayı bekleyen talep","#"+r.getId()+" numaralı talep İK kararını bekliyor."));
    }
}
