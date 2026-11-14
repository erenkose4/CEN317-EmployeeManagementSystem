package tr.edu.cu.ems.service;
import java.time.*;
import org.springframework.context.annotation.Primary;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

@Component @Primary
public class CompanyWorkingDayCalculator implements WorkingDayCalculator {
    private final JdbcTemplate db;
    public CompanyWorkingDayCalculator(JdbcTemplate db){this.db=db;}
    @Override public int countWorkingDays(LocalDate from,LocalDate to) {
        if(to.isBefore(from))return 0;
        db.execute("select pg_advisory_xact_lock(31714002)");
        return db.queryForObject("select count(*) from generate_series(?::timestamp,?::timestamp,interval '1 day') g(day) where extract(isodow from day)<6 and not exists(select 1 from company_holidays h where h.day=g.day::date)",Integer.class,from,to);
    }
}
