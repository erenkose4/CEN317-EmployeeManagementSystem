package tr.edu.cu.ems.service;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

@Service
public class ActivityService {
    private final JdbcTemplate db;
    public ActivityService(JdbcTemplate db) { this.db=db; }
    public void audit(Long actor, String category, String action, Long subject, String description) {
        db.update("insert into audit_events(actor_id,category,action,subject_id,description) values (?,?,?,?,?)",
            actor,category,action,subject,description);
    }
    public void notify(Long employee, String title, String body) {
        db.update("insert into notifications(employee_id,title,body) values(?,?,?)",employee,title,body);
    }
}
