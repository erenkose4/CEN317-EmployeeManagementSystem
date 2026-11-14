package tr.edu.cu.ems.service;
import java.time.*;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.*;
import org.springframework.jdbc.core.JdbcTemplate;
@Configuration @EnableScheduling
public class SalarySchedule {
    private final JdbcTemplate db;private final Clock clock;
    public SalarySchedule(JdbcTemplate db,Clock clock){this.db=db;this.clock=clock;}
    @org.springframework.context.event.EventListener(org.springframework.boot.context.event.ApplicationReadyEvent.class)
    @Scheduled(cron="0 0 0 * * *",zone="Europe/Istanbul")
    public void applyEffectiveSalaries(){
        db.update("update employees e set salary=s.amount,version=e.version+1,updated_at=now() from (select distinct on(employee_id) employee_id,amount from salary_history where effective_date<=? order by employee_id,effective_date desc,id desc) s where e.id=s.employee_id and e.salary<>s.amount",LocalDate.now(clock));
    }
}
