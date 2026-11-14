package tr.edu.cu.ems.seed;

import java.time.Clock;
import java.util.EnumMap;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.CommandLineRunner;
import org.springframework.context.annotation.Profile;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import tr.edu.cu.ems.domain.entity.Employee;
import tr.edu.cu.ems.domain.entity.Role;
import tr.edu.cu.ems.domain.enums.RoleName;
import tr.edu.cu.ems.repository.DepartmentRepository;
import tr.edu.cu.ems.repository.EmployeeRepository;
import tr.edu.cu.ems.repository.LeaveRequestRepository;
import tr.edu.cu.ems.repository.PerformanceRecordRepository;
import tr.edu.cu.ems.repository.RoleRepository;
import tr.edu.cu.ems.seed.SampleDataGenerator.GeneratedData;

/**
 * YALNIZCA GELİŞTİRME: veritabanı BOŞSA örnek veriyi üretip kaydeder (veri varsa hiçbir şey yapmaz).
 * Yalnızca {@code dev} profilinde yüklenir; üretim profilinde bu bean hiç oluşturulmaz.
 *
 * <pre>
 * Çalıştırma:  SPRING_PROFILES_ACTIVE=dev mvn spring-boot:run
 * Ayarlar   :  ems.seed.employees=90   ems.seed.random-seed=42     (aynı seed = aynı veri)
 * Sıfırlama :  docker compose down -v  (veritabanı hacmini siler; bir sonraki açılışta yeniden tohumlanır)
 *
 * Parola (hepsi için): Dev12345!        Sabit hesaplar:
 *   admin@ems.local          SYSTEM_ADMIN         IT
 *   hr@ems.local, hr2@ems.local   HR              HRD (yöneticisi yok)
 *   manager.it@ems.local     DEPARTMENT_MANAGER   IT'yi yönetir
 *   employee.it@ems.local    EMPLOYEE             IT
 *   employee.hrd@ems.local   EMPLOYEE             HRD
 * </pre>
 *
 * <p>Kaydetme sırası veritabanı kısıtları yüzünden önemlidir: departmanlar (yöneticisiz) -> çalışanlar ->
 * departman yöneticileri (bileşik FK, yöneticinin kayıtlı bir çalışan ve o departmanın üyesi olmasını ister)
 * -> izin talepleri -> performans kayıtları.
 */
@Component
@Profile("dev")
public class DevDataSeeder implements CommandLineRunner {

    private static final Logger log = LoggerFactory.getLogger(DevDataSeeder.class);
    static final String DEV_PASSWORD = "Dev12345!";

    private final EmployeeRepository employees;
    private final DepartmentRepository departments;
    private final RoleRepository roles;
    private final LeaveRequestRepository leaveRequests;
    private final PerformanceRecordRepository performanceRecords;
    private final PasswordEncoder passwordEncoder;
    private final Clock clock;
    private final org.springframework.jdbc.core.JdbcTemplate db;
    private final int employeeCount;
    private final long randomSeed;

    public DevDataSeeder(EmployeeRepository employees, DepartmentRepository departments, RoleRepository roles,
                         LeaveRequestRepository leaveRequests, PerformanceRecordRepository performanceRecords,
                         PasswordEncoder passwordEncoder, Clock clock, org.springframework.jdbc.core.JdbcTemplate db,
                         @Value("${ems.seed.employees:90}") int employeeCount,
                         @Value("${ems.seed.random-seed:42}") long randomSeed) {
        this.employees = employees;
        this.departments = departments;
        this.roles = roles;
        this.leaveRequests = leaveRequests;
        this.performanceRecords = performanceRecords;
        this.passwordEncoder = passwordEncoder;
        this.clock = clock;
        this.db = db;
        this.employeeCount = employeeCount;
        this.randomSeed = randomSeed;
    }

    @Override
    @Transactional
    public void run(String... args) {
        if (employees.count() > 0) {
            log.info("Veritabanında veri var; örnek veri yüklenmedi.");
            return;
        }
        Map<RoleName, Role> roleMap = new EnumMap<>(RoleName.class);
        for (RoleName name : RoleName.values()) {
            roleMap.put(name, roles.findByName(name).orElseThrow(() -> new IllegalStateException(
                    "Rol bulunamadı (V2__seed_roles.sql uygulandı mı?): " + name)));
        }

        GeneratedData data = new SampleDataGenerator(
                new SampleDataGenerator.Config(randomSeed, employeeCount), clock, roleMap,
                passwordEncoder.encode(DEV_PASSWORD)).generate();

        departments.saveAll(data.departments());
        employees.saveAll(data.employees());
        for (Employee manager : data.managersByDepartmentCode().values()) {
            manager.getDepartment().assignManager(manager);     // çalışanlar kaydedildikten SONRA
        }
        // Historical sample reviews also use explicit cycles; all sample cycles close after insertion.
        var sampleCycles=data.performanceRecords().stream()
                .map(p -> p.getPeriodYear()+":"+p.getPeriodType().name()).distinct().toList();
        Long hrId=data.employees().stream().filter(e -> e.hasRole(RoleName.HR)).findFirst().orElseThrow().getId();
        for(String cycle:sampleCycles){String[] parts=cycle.split(":");
            db.update("insert into review_cycles(period_year,period_type,due_date,status,actor_id) values(?,?,?,'OPEN',?)",
                    Integer.parseInt(parts[0]),parts[1],java.time.LocalDate.now(clock),hrId);
        }
        leaveRequests.saveAll(data.leaveRequests());
        performanceRecords.saveAllAndFlush(data.performanceRecords());
        db.update("update review_cycles set status='CLOSED' where status='OPEN'");

        db.update("insert into career_history(employee_id,department_id,job_title,effective_date,reason) select id,department_id,job_title,?,? from employees e where not exists(select 1 from career_history h where h.employee_id=e.id)", java.time.LocalDate.now(clock), "Örnek veri açılış kaydı");
        db.update("insert into salary_history(employee_id,amount,effective_date,reason) select id,salary,?,? from employees e where not exists(select 1 from salary_history h where h.employee_id=e.id)", java.time.LocalDate.now(clock), "Örnek veri açılış ücreti");

        log.warn("DEV verisi yüklendi: {} departman, {} çalışan, {} izin talebi, {} performans kaydı. Örnek hesaplar README dosyasındadır.",
                data.departments().size(), data.employees().size(), data.leaveRequests().size(),
                data.performanceRecords().size());
    }
}
