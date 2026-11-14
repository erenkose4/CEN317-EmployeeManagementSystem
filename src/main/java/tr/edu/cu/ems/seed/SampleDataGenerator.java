package tr.edu.cu.ems.seed;

import java.math.BigDecimal;
import java.text.Normalizer;
import java.time.Clock;
import java.time.DayOfWeek;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.Month;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import net.datafaker.Faker;
import net.datafaker.service.RandomService;
import tr.edu.cu.ems.domain.entity.Department;
import tr.edu.cu.ems.domain.entity.Employee;
import tr.edu.cu.ems.domain.entity.LeaveRequest;
import tr.edu.cu.ems.domain.entity.PerformanceRecord;
import tr.edu.cu.ems.domain.entity.Role;
import tr.edu.cu.ems.domain.enums.EmploymentStatus;
import tr.edu.cu.ems.domain.enums.LeaveStatus;
import tr.edu.cu.ems.domain.enums.LeaveType;
import tr.edu.cu.ems.domain.enums.ReviewPeriodType;
import tr.edu.cu.ems.domain.enums.RoleName;
import tr.edu.cu.ems.domain.workflow.TransitionContext;
import tr.edu.cu.ems.service.WeekendOnlyWorkingDayCalculator;
import tr.edu.cu.ems.service.WorkingDayCalculator;

/**
 * Gerçekçi, TEKRARLANABİLİR örnek veri üreticisi (geliştirme/demo içindir).
 * Aynı {@code randomSeed} ve aynı saat ile her çalıştırmada aynı veri üretilir.
 *
 * <p>Saf Java'dır: Spring, JPA ve veritabanı bilmez; yalnızca entity nesneleri kurar.
 * Kaydetme sırası ve transaction {@link DevDataSeeder}'ın işidir. Bu ayrım sayesinde üretilen verinin
 * veritabanı kısıtlarına uyduğu birim testle doğrulanabilir.
 *
 * <h3>Üretilenler</h3>
 * <ul>
 *   <li>9 departman (biri, HRD, bilerek yöneticisiz: "yönetici yok" iş akışı yolunu denemek için).</li>
 *   <li>Rol çeşitliliği: Sistem Admin, İK, Departman Yöneticisi, sıradan çalışan; ayrıca askıya alınmış
 *       ve işten ayrılmış çalışanlar. İlk 6 hesap, RBAC denemeleri için SABİT e-postalıdır.</li>
 *   <li>İzin talepleri (6 durumun hepsi): geçmiş yıllar, bu yıl geçmişi, gelecek ve şu an izinde olanlar.
 *       Mevsimsellik vardır (yaz ve yıl sonu yoğun), ısı haritası anlamlı görünür.
 *       Talepler elle doldurulmaz, GERÇEK durum makinesinden (LeaveRequest.submit, recordManagerDecision, recordHrDecision, cancel) geçirilir.</li>
 *   <li>Performans kayıtları: önceki yıl 4 çeyrek + yıllık, iki yıl önce yıllık, bu yıl tamamlanan çeyrekler.
 *       Departmanların performans seviyesi farklıdır, çubuk grafiği anlamlı olur.</li>
 * </ul>
 *
 * <p>Bilinçli sınırlamalar: şemada performans dönemleri çeyrek (Q1-Q4) ve yıllıktır (ANNUAL); AYLIK dönem yoktur.
 * Yıllık izin bakiyesi yalnızca içinde bulunulan yılı kapsar (geçmiş yıl izinleri bakiyeyi etkilemez).
 */
public final class SampleDataGenerator {

    /** @param randomSeed aynı değer = aynı veri; @param employeeCount toplam çalışan sayısı (en az 20) */
    public record Config(long randomSeed, int employeeCount) {
        public Config {
            if (employeeCount < 20) {
                throw new IllegalArgumentException("En az 20 çalışan gerekir: " + employeeCount);
            }
        }
    }

    /** Üretilen nesneler (henüz kaydedilmemiş). Yöneticiler, çalışanlar kaydedildikten SONRA atanmalıdır. */
    public record GeneratedData(List<Department> departments,
                                Map<String, Employee> managersByDepartmentCode,
                                List<Employee> employees,
                                List<LeaveRequest> leaveRequests,
                                List<PerformanceRecord> performanceRecords) {
    }

    private record DeptSpec(String code, String name, int weight, double performanceMean,
                            boolean hasManager, int baseSalary, List<String> titles) {
    }

    private record FixedAccount(String number, String first, String last, String email, String deptCode,
                                String title, int salary, List<RoleName> extraRoles) {
    }

    private static final List<DeptSpec> DEPARTMENTS = List.of(
            new DeptSpec("IT", "Bilgi Teknolojileri", 10, 3.6, true, 60000,
                    List.of("Sistem Yöneticisi", "Ağ Uzmanı", "Destek Uzmanı", "Siber Güvenlik Uzmanı")),
            new DeptSpec("HRD", "İnsan Kaynakları", 5, 3.9, false, 50000,
                    List.of("İK Uzmanı", "İşe Alım Uzmanı", "Bordro Uzmanı")),
            new DeptSpec("SWD", "Yazılım Geliştirme", 22, 3.7, true, 85000,
                    List.of("Yazılım Mühendisi", "Kıdemli Yazılım Mühendisi", "Test Mühendisi", "DevOps Mühendisi")),
            new DeptSpec("FIN", "Finans", 8, 3.5, true, 65000,
                    List.of("Mali Uzman", "Muhasebe Uzmanı", "Finansal Analist")),
            new DeptSpec("SAL", "Satış", 18, 3.2, true, 48000,
                    List.of("Satış Temsilcisi", "Kurumsal Satış Uzmanı", "Bölge Satış Sorumlusu")),
            new DeptSpec("MKT", "Pazarlama", 8, 3.4, true, 52000,
                    List.of("Pazarlama Uzmanı", "İçerik Editörü", "Dijital Pazarlama Uzmanı")),
            new DeptSpec("OPS", "Operasyon", 16, 3.0, true, 42000,
                    List.of("Operasyon Uzmanı", "Lojistik Sorumlusu", "Planlama Uzmanı")),
            new DeptSpec("CSV", "Müşteri Hizmetleri", 13, 3.3, true, 36000,
                    List.of("Müşteri Temsilcisi", "Çağrı Merkezi Uzmanı", "Müşteri Deneyimi Uzmanı")),
            new DeptSpec("RND", "Ar-Ge", 9, 4.0, true, 90000,
                    List.of("Ar-Ge Mühendisi", "Araştırmacı", "Veri Bilimci")));

    /** RBAC denemeleri için sabit hesaplar. IT yöneticisi (manager.it) de bunlardan biridir. */
    private static final List<FixedAccount> FIXED_ACCOUNTS = List.of(
            new FixedAccount("E-0001", "Sena", "Admin", "admin@ems.local", "IT", "Sistem Yöneticisi", 60000, List.of(RoleName.SYSTEM_ADMIN)),
            new FixedAccount("E-0002", "Hakan", "İnsan", "hr@ems.local", "HRD", "İK Uzmanı", 55000, List.of(RoleName.HR)),
            new FixedAccount("E-0003", "Hale", "Kaynak", "hr2@ems.local", "HRD", "İK Uzmanı", 55000, List.of(RoleName.HR)),
            new FixedAccount("E-0004", "Mert", "Yönetici", "manager.it@ems.local", "IT", "BT Müdürü", 80000, List.of(RoleName.DEPARTMENT_MANAGER)),
            new FixedAccount("E-0005", "Elif", "Çalışan", "employee.it@ems.local", "IT", "Destek Uzmanı", 50000, List.of()),
            new FixedAccount("E-0006", "Emre", "Personel", "employee.hrd@ems.local", "HRD", "İK Asistanı", 35000, List.of()));

    /** Ay bazında izin yoğunluğu ağırlığı (Ocak..Aralık): yaz ve yılbaşı yoğun. */
    private static final double[] MONTH_WEIGHTS = {0.6, 0.6, 0.7, 0.9, 0.9, 1.2, 1.8, 1.9, 1.2, 0.8, 0.7, 1.3};
    private static final double MAX_MONTH_WEIGHT = 1.9;

    private static final List<String> REJECTION_REASONS = List.of(
            "Proje teslim dönemi nedeniyle uygun değil.", "Aynı tarihlerde ekipten fazla kişi izinli.",
            "Yoğun dönem, tarihleri değiştirip yeniden talep edin.", "İş planlaması bu tarihlere izin vermiyor.");
    private static final List<String> LEAVE_REASONS = List.of(
            "Aile ziyareti", "Tatil", "Kişisel işler", "Sağlık kontrolü", "Taşınma", "Resmi işlemler");
    private static final List<String> REVIEW_COMMENTS = List.of(
            "Hedeflerini büyük ölçüde karşıladı.", "Ekip içi iletişimi güçlü.", "Teslim sürelerinde gelişme gerekiyor.",
            "Girişimci ve çözüm odaklı.", "Kalite çıtasını yükseltti.", "Kıdemli seviyeye hazırlanıyor.");

    private final Config config;
    private final Clock clock;
    private final Map<RoleName, Role> roles;
    private final String passwordHash;
    private final WorkingDayCalculator workingDays = new WeekendOnlyWorkingDayCalculator();
    private final Random rnd;
    private final Faker faker;
    private final LocalDate today;
    private final ZoneId zone;

    private final Map<String, Department> departments = new LinkedHashMap<>();
    private final Map<String, DeptSpec> specByCode = new HashMap<>();
    private final Map<String, Employee> managers = new LinkedHashMap<>();
    private final List<Employee> employees = new ArrayList<>();
    private final Set<String> usedEmails = new HashSet<>();
    private final List<LeaveRequest> leaves = new ArrayList<>();
    private final List<PerformanceRecord> performance = new ArrayList<>();
    private int employeeSequence = 0;
    private boolean used = false;

    /**
     * @param roles        veritabanındaki 4 rol (RoleName -> kayıtlı Role)
     * @param passwordHash TÜM hesaplar için kullanılacak hazır parola özeti (BCrypt yavaş olduğundan bir kez üretilir)
     */
    public SampleDataGenerator(Config config, Clock clock, Map<RoleName, Role> roles, String passwordHash) {
        for (RoleName r : RoleName.values()) {
            if (!roles.containsKey(r)) {
                throw new IllegalArgumentException("Rol eksik: " + r);
            }
        }
        this.config = config;
        this.clock = clock;
        this.roles = roles;
        this.passwordHash = passwordHash;
        this.rnd = new Random(config.randomSeed());
        this.faker = new Faker(Locale.forLanguageTag("tr"), new RandomService(new Random(config.randomSeed())));
        this.today = LocalDate.now(clock);
        this.zone = clock.getZone();
    }

    /** Tek kullanımlıktır: durum alanlarda tutulur. */
    public GeneratedData generate() {
        if (used) {
            throw new IllegalStateException("SampleDataGenerator tek kullanımlıktır");
        }
        used = true;

        createDepartments();
        createFixedAccounts();
        createManagers();
        createExtraAdmin();
        createRegularEmployees();

        for (Employee e : employees) {
            generateLeaves(e);
        }
        for (Employee e : employees) {
            generatePerformance(e);
        }
        return new GeneratedData(List.copyOf(departments.values()), Collections.unmodifiableMap(managers),
                List.copyOf(employees), List.copyOf(leaves), List.copyOf(performance));
    }

    // =================================================================== departman ve çalışanlar

    private void createDepartments() {
        for (DeptSpec spec : DEPARTMENTS) {
            Department d = new Department(spec.code(), spec.name());
            d.setDescription(spec.name() + " departmanı");
            departments.put(spec.code(), d);
            specByCode.put(spec.code(), spec);
        }
    }

    private void createFixedAccounts() {
        for (FixedAccount f : FIXED_ACCOUNTS) {
            usedEmails.add(f.email());
            Employee e = add(f.number(), f.first(), f.last(), f.email(), departments.get(f.deptCode()), f.title(),
                    BigDecimal.valueOf(f.salary()), today.minusDays(900 + rnd.nextInt(1500)),
                    f.extraRoles().toArray(new RoleName[0]));
            if (f.extraRoles().contains(RoleName.DEPARTMENT_MANAGER)) {
                managers.put(f.deptCode(), e);
            }
            employeeSequence++;
        }
    }

    private void createManagers() {
        for (DeptSpec spec : DEPARTMENTS) {
            if (!spec.hasManager() || managers.containsKey(spec.code())) {
                continue;
            }
            String first = faker.name().firstName();
            String last = faker.name().lastName();
            Employee m = add(nextNumber(), first, last, uniqueEmail(first, last), departments.get(spec.code()),
                    spec.name() + " Müdürü", salary(spec.baseSalary() * 1.6, 8), today.minusDays(1500 + rnd.nextInt(2200)),
                    RoleName.DEPARTMENT_MANAGER);
            managers.put(spec.code(), m);
        }
    }

    private void createExtraAdmin() {
        String first = faker.name().firstName();
        String last = faker.name().lastName();
        add(nextNumber(), first, last, uniqueEmail(first, last), departments.get("IT"), "Veritabanı Yöneticisi",
                salary(70000, 5), today.minusDays(700 + rnd.nextInt(1500)), RoleName.SYSTEM_ADMIN);
    }

    private void createRegularEmployees() {
        int remaining = config.employeeCount() - employees.size();
        Map<String, Integer> allocation = allocateByWeight(remaining);
        for (DeptSpec spec : DEPARTMENTS) {
            for (int i = 0; i < allocation.get(spec.code()); i++) {
                createRegularEmployee(spec);
            }
        }
    }

    private void createRegularEmployee(DeptSpec spec) {
        String first = faker.name().firstName();
        String last = faker.name().lastName();
        LocalDate hire = today.minusDays(40 + rnd.nextInt(2900));
        double seniority = 1 + ChronoUnit.YEARS.between(hire, today) * 0.03;
        boolean isHr = spec.code().equals("HRD");
        Employee e = isHr
                ? add(nextNumber(), first, last, uniqueEmail(first, last), departments.get(spec.code()), pick(spec.titles()),
                        salary(spec.baseSalary() * (0.8 + 0.5 * rnd.nextDouble()) * seniority, 1), hire, RoleName.HR)
                : add(nextNumber(), first, last, uniqueEmail(first, last), departments.get(spec.code()), pick(spec.titles()),
                        salary(spec.baseSalary() * (0.8 + 0.5 * rnd.nextDouble()) * seniority, 1), hire);
        if (isHr) {
            return;   // İK personeli hep aktif kalır (onay akışları için)
        }
        double roll = rnd.nextDouble();
        if (roll < 0.05 && ChronoUnit.DAYS.between(hire, today) > 200) {
            e.setStatus(EmploymentStatus.TERMINATED);
            e.setTerminationDate(hire.plusDays(150 + rnd.nextInt((int) ChronoUnit.DAYS.between(hire, today) - 164)));
        } else if (roll < 0.08) {
            e.setStatus(EmploymentStatus.SUSPENDED);
        }
    }

    private Employee add(String number, String first, String last, String email, Department dept, String title,
                         BigDecimal salary, LocalDate hire, RoleName... extraRoles) {
        Employee e = new Employee(number, first, last, email, passwordHash, title, dept, hire, salary);
        e.addRole(roles.get(RoleName.EMPLOYEE));
        for (RoleName r : extraRoles) {
            e.addRole(roles.get(r));
        }
        employees.add(e);
        return e;
    }

    /** En büyük kalan yöntemiyle, ağırlıklara orantılı ve deterministik dağıtım. */
    private Map<String, Integer> allocateByWeight(int total) {
        int sum = DEPARTMENTS.stream().mapToInt(DeptSpec::weight).sum();
        Map<String, Integer> result = new LinkedHashMap<>();
        Map<String, Double> remainders = new LinkedHashMap<>();
        int assigned = 0;
        for (DeptSpec s : DEPARTMENTS) {
            double exact = total * (double) s.weight() / sum;
            result.put(s.code(), (int) exact);
            remainders.put(s.code(), exact - (int) exact);
            assigned += (int) exact;
        }
        List<String> byRemainder = new ArrayList<>(remainders.keySet());
        byRemainder.sort((a, b) -> Double.compare(remainders.get(b), remainders.get(a)));
        for (int i = 0; assigned < total; i++, assigned++) {
            result.merge(byRemainder.get(i % byRemainder.size()), 1, Integer::sum);
        }
        return result;
    }

    // =================================================================== izin talepleri

    private enum Window { PAST_YEARS, CURRENT_PAST, FUTURE }

    private static final List<LeaveStatus> PAST_STATUSES =
            List.of(LeaveStatus.APPROVED, LeaveStatus.REJECTED, LeaveStatus.CANCELLED);
    private static final int[] PAST_WEIGHTS = {80, 12, 8};
    private static final List<LeaveStatus> FUTURE_STATUSES = List.of(LeaveStatus.PENDING_MANAGER_APPROVAL,
            LeaveStatus.PENDING_HR_APPROVAL, LeaveStatus.APPROVED, LeaveStatus.DRAFT, LeaveStatus.REJECTED,
            LeaveStatus.CANCELLED);
    private static final int[] FUTURE_WEIGHTS = {25, 15, 30, 15, 8, 7};

    private void generateLeaves(Employee e) {
        int year = today.getYear();
        Employee manager = managers.get(e.getDepartment().getCode());
        e.setAnnualLeaveBalance(entitlementOf(e));
        List<LocalDate[]> occupied = new ArrayList<>();

        for (int y = year - 2; y <= year - 1; y++) {
            for (int i = rnd.nextInt(5); i > 0; i--) {
                createLeave(e, manager, occupied, LocalDate.of(y, 1, 1), LocalDate.of(y, 12, 31),
                        Window.PAST_YEARS, PAST_STATUSES, PAST_WEIGHTS);
            }
        }
        for (int i = rnd.nextInt(5); i > 0; i--) {
            createLeave(e, manager, occupied, LocalDate.of(year, 1, 1), today.minusDays(1),
                    Window.CURRENT_PAST, PAST_STATUSES, PAST_WEIGHTS);
        }
        if (e.getStatus() == EmploymentStatus.ACTIVE) {
            LocalDate futureEnd = min(today.plusDays(150), LocalDate.of(year, 12, 31));
            for (int i = rnd.nextInt(3); i > 0; i--) {
                createLeave(e, manager, occupied, today.plusDays(1), futureEnd,
                        Window.FUTURE, FUTURE_STATUSES, FUTURE_WEIGHTS);
            }
            if (rnd.nextDouble() < 0.08) {
                createOngoingLeave(e, manager, occupied);
            }
        }
    }

    private void createLeave(Employee e, Employee manager, List<LocalDate[]> occupied, LocalDate windowStart,
                             LocalDate windowEnd, Window window, List<LeaveStatus> statuses, int[] weights) {
        LocalDate from = max(windowStart, e.getHireDate().plusDays(30));
        LocalDate to = e.getTerminationDate() == null ? windowEnd : min(windowEnd, e.getTerminationDate().minusDays(1));
        if (from.isAfter(to)) {
            return;
        }
        LeaveStatus desired = weighted(statuses, weights);
        LeaveType type = pickType(window);
        int days = pickDays(type);

        for (int attempt = 0; attempt < 25; attempt++) {
            LocalDate start = pickStart(from, to);
            if (start == null) {
                continue;
            }
            LocalDate end = addWorkingDays(start, days - 1);
            if (end.isAfter(to) || (desired.occupiesCalendar() && overlaps(occupied, start, end))) {
                continue;
            }
            LeaveRequest r = buildLeave(e, manager, type, start, end, desired);
            leaves.add(r);
            if (r.getStatus().occupiesCalendar()) {
                occupied.add(new LocalDate[] {start, end});
            }
            return;
        }
    }

    /** "Şu an izinde" olanlar: dün/bugün başlamış, bugün hâlâ süren onaylı izin. */
    private void createOngoingLeave(Employee e, Employee manager, List<LocalDate[]> occupied) {
        LocalDate start = today.minusDays(rnd.nextInt(3));
        while (isWeekend(start)) {
            start = start.minusDays(1);
        }
        LocalDate end = addWorkingDays(start, 2 + rnd.nextInt(6));
        if (end.isBefore(today) || start.isBefore(e.getHireDate().plusDays(30)) || overlaps(occupied, start, end)) {
            return;
        }
        LeaveRequest r = buildLeave(e, manager, LeaveType.ANNUAL, start, end, LeaveStatus.APPROVED);
        leaves.add(r);
        occupied.add(new LocalDate[] {start, end});
    }

    /** Talebi kurar ve istenen nihai duruma GERÇEK durum makinesiyle (entity metotlarıyla) getirir. */
    private LeaveRequest buildLeave(Employee e, Employee manager, LeaveType requestedType, LocalDate start,
                                    LocalDate end, LeaveStatus desired) {
        int total = workingDays.countWorkingDays(start, end);
        boolean currentYear = start.getYear() == today.getYear();
        LeaveType type = requestedType;
        // Yıllık izin bakiyesi yetmiyorsa ücretsiz izne çevir (LeaveRequestService de böyle talebi göndermez).
        if (type == LeaveType.ANNUAL && currentYear && desired != LeaveStatus.DRAFT && total > e.getAnnualLeaveBalance()) {
            type = LeaveType.UNPAID;
        }
        boolean consumesBalance = type == LeaveType.ANNUAL && currentYear;

        String reason = rnd.nextDouble() < 0.6 ? pick(LEAVE_REASONS) : null;
        LeaveRequest r = new LeaveRequest(e, type, start, end, total, reason);

        boolean managerStage = manager != null && manager.getStatus() == EmploymentStatus.ACTIVE && manager != e;
        LocalDate submitDay = start.minusDays(4 + rnd.nextInt(27));
        submitDay = max(min(submitDay, today.minusDays(1)), e.getHireDate().plusDays(1));
        Instant submittedAt = bounded(submitDay.atTime(9 + rnd.nextInt(8), rnd.nextInt(60)).atZone(zone).toInstant());
        Instant managerAt = bounded(submittedAt.plus(Duration.ofHours(3 + rnd.nextInt(38))));
        Instant hrAt = bounded(managerAt.plus(Duration.ofHours(3 + rnd.nextInt(46))));
        boolean started = !start.isAfter(today);

        switch (desired) {
            case DRAFT -> { }
            case PENDING_MANAGER_APPROVAL -> submit(r, e, managerStage, submittedAt, consumesBalance);   // yönetici yoksa İK'ya gider
            case PENDING_HR_APPROVAL -> {
                submit(r, e, managerStage, submittedAt, consumesBalance);
                if (managerStage) {
                    r.recordManagerDecision(true, manager, approvalComment(), managerAt);
                }
            }
            case APPROVED -> {
                submit(r, e, managerStage, submittedAt, consumesBalance);
                if (managerStage) {
                    r.recordManagerDecision(true, manager, approvalComment(), managerAt);
                }
                r.recordHrDecision(true, pickHr(e), approvalComment(), hrAt);
            }
            case REJECTED -> {
                submit(r, e, managerStage, submittedAt, consumesBalance);
                if (managerStage && rnd.nextDouble() < 0.55) {
                    r.recordManagerDecision(false, manager, pick(REJECTION_REASONS), managerAt);
                } else {
                    if (managerStage) {
                        r.recordManagerDecision(true, manager, approvalComment(), managerAt);
                    }
                    r.recordHrDecision(false, pickHr(e), pick(REJECTION_REASONS), hrAt);
                }
                release(e, r, consumesBalance);
            }
            case CANCELLED -> {
                double x = rnd.nextDouble();
                if (x < 0.30) {
                    r.cancel(TransitionContext.forCancel(started));            // gönderilmemiş taslağın iptali
                } else {
                    submit(r, e, managerStage, submittedAt, consumesBalance);
                    if (x >= 0.75 && !started) {                                // onaylandıktan sonra, başlamadan iptal
                        if (managerStage) {
                            r.recordManagerDecision(true, manager, approvalComment(), managerAt);
                        }
                        r.recordHrDecision(true, pickHr(e), approvalComment(), hrAt);
                    } else if (managerStage && rnd.nextDouble() < 0.5) {
                        r.recordManagerDecision(true, manager, approvalComment(), managerAt);
                    }
                    r.cancel(TransitionContext.forCancel(started));
                    release(e, r, consumesBalance);
                }
            }
            default -> throw new IllegalStateException("Beklenmeyen durum: " + desired);
        }
        return r;
    }

    /** LeaveRequestService.adjustBalance ile aynı kural: gönderimde rezerve et. */
    private void submit(LeaveRequest r, Employee e, boolean managerStage, Instant at, boolean consumesBalance) {
        r.submit(TransitionContext.forSubmit(managerStage), at);
        if (consumesBalance) {
            e.reserveLeaveDays(r.getTotalDays());
        }
    }

    /** Ret/iptalde rezerve edilen günleri iade et. */
    private void release(Employee e, LeaveRequest r, boolean consumesBalance) {
        if (consumesBalance) {
            e.releaseLeaveDays(r.getTotalDays());
        }
    }

    private Employee pickHr(Employee requester) {
        List<Employee> candidates = employees.stream()
                .filter(x -> x.getStatus() == EmploymentStatus.ACTIVE && x.hasRole(RoleName.HR) && x != requester).toList();
        return candidates.get(rnd.nextInt(candidates.size()));
    }

    private String approvalComment() {
        return rnd.nextDouble() < 0.3 ? "Uygundur." : null;
    }

    // =================================================================== performans kayıtları

    private void generatePerformance(Employee e) {
        DeptSpec spec = specByCode.get(e.getDepartment().getCode());
        double ability = rnd.nextGaussian() * 0.45;
        int year = today.getYear();
        int completedQuarters = (today.getMonthValue() - 1) / 3;

        createRecord(e, spec, ability, year - 2, ReviewPeriodType.ANNUAL);
        for (int q = 1; q <= 4; q++) {
            createRecord(e, spec, ability, year - 1, quarter(q));
        }
        createRecord(e, spec, ability, year - 1, ReviewPeriodType.ANNUAL);
        for (int q = 1; q <= completedQuarters; q++) {
            createRecord(e, spec, ability, year, quarter(q));
        }
    }

    private void createRecord(Employee e, DeptSpec spec, double ability, int year, ReviewPeriodType type) {
        LocalDate periodEnd = switch (type) {
            case Q1 -> LocalDate.of(year, Month.MARCH, 31);
            case Q2 -> LocalDate.of(year, Month.JUNE, 30);
            case Q3 -> LocalDate.of(year, Month.SEPTEMBER, 30);
            case Q4, ANNUAL -> LocalDate.of(year, Month.DECEMBER, 31);
        };
        boolean employedLongEnough = !e.getHireDate().isAfter(periodEnd.minusDays(60));
        boolean stillEmployed = e.getTerminationDate() == null || !e.getTerminationDate().isBefore(periodEnd);
        double skip = rnd.nextDouble();                       // değerlendirmesi yapılmamış dönemler (gerçekçilik)
        if (!employedLongEnough || !stillEmployed || skip < 0.08) {
            return;
        }
        Employee manager = managers.get(e.getDepartment().getCode());
        Employee reviewer = (manager != null && manager != e) ? manager : pickHr(e);

        double noise = type == ReviewPeriodType.ANNUAL ? 0.20 : 0.30;
        double base = clamp(spec.performanceMean() + ability + rnd.nextGaussian() * noise, 1.0, 5.0);

        PerformanceRecord p = new PerformanceRecord(e, reviewer, year, type);
        p.setQualityScore(score(base));
        p.setProductivityScore(score(base));
        p.setTeamworkScore(score(base));
        p.setCommunicationScore(score(base));
        p.setInitiativeScore(score(base));
        if (rnd.nextDouble() < 0.4) {
            p.setComments(pick(REVIEW_COMMENTS));
        }
        performance.add(p);
    }

    private int score(double base) {
        return (int) clamp(Math.round(base + rnd.nextGaussian() * 0.55), 1, 5);
    }

    private static ReviewPeriodType quarter(int q) {
        return switch (q) {
            case 1 -> ReviewPeriodType.Q1;
            case 2 -> ReviewPeriodType.Q2;
            case 3 -> ReviewPeriodType.Q3;
            default -> ReviewPeriodType.Q4;
        };
    }

    // =================================================================== yardımcılar

    private int entitlementOf(Employee e) {
        // 4857 sayılı İş Kanunu m.53: 1-5 yıl 14 gün, 5-15 yıl 20 gün. Dev verisinde "1 yıl dolmalı" şartı aranmaz.
        return ChronoUnit.YEARS.between(e.getHireDate(), today) >= 5 ? 20 : 14;
    }

    private LeaveType pickType(Window window) {
        double x = rnd.nextDouble();
        if (window == Window.FUTURE) {            // ileri tarihli hastalık izni olmaz
            return x < 0.70 ? LeaveType.ANNUAL : (x < 0.85 ? LeaveType.EXCUSE : LeaveType.UNPAID);
        }
        return x < 0.60 ? LeaveType.ANNUAL : (x < 0.78 ? LeaveType.SICK : (x < 0.90 ? LeaveType.EXCUSE : LeaveType.UNPAID));
    }

    private int pickDays(LeaveType type) {
        return switch (type) {
            case ANNUAL -> weighted(List.of(1, 2, 3, 4, 5, 7, 10, 14), new int[] {25, 20, 15, 10, 15, 8, 5, 2});
            case SICK -> 1 + rnd.nextInt(5);
            case EXCUSE -> 1 + rnd.nextInt(2);
            case UNPAID -> 1 + rnd.nextInt(10);
        };
    }

    /** Ay ağırlıklarına göre (red örneklemesiyle) hafta içi bir başlangıç günü seçer; bulamazsa null. */
    private LocalDate pickStart(LocalDate from, LocalDate to) {
        long span = ChronoUnit.DAYS.between(from, to);
        for (int i = 0; i < 40; i++) {
            LocalDate d = from.plusDays(rnd.nextInt((int) span + 1));
            if (rnd.nextDouble() * MAX_MONTH_WEIGHT > MONTH_WEIGHTS[d.getMonthValue() - 1]) {
                continue;
            }
            while (isWeekend(d)) {
                d = d.plusDays(1);
            }
            if (!d.isAfter(to)) {
                return d;
            }
        }
        return null;
    }

    private LocalDate addWorkingDays(LocalDate start, int extraWorkingDays) {
        LocalDate d = start;
        for (int added = 0; added < extraWorkingDays; ) {
            d = d.plusDays(1);
            if (!isWeekend(d)) {
                added++;
            }
        }
        return d;
    }

    private static boolean overlaps(List<LocalDate[]> ranges, LocalDate start, LocalDate end) {
        return ranges.stream().anyMatch(r -> !start.isAfter(r[1]) && !end.isBefore(r[0]));
    }

    private static boolean isWeekend(LocalDate d) {
        return d.getDayOfWeek() == DayOfWeek.SATURDAY || d.getDayOfWeek() == DayOfWeek.SUNDAY;
    }

    /** Gelecekte bir zaman damgası üretmemek için "şimdi"ye kırpar. */
    private Instant bounded(Instant t) {
        Instant now = clock.instant();
        return t.isAfter(now) ? now : t;
    }

    private String nextNumber() {
        return String.format("E-%04d", ++employeeSequence);
    }

    private String uniqueEmail(String first, String last) {
        String base = asciiSlug(first) + "." + asciiSlug(last);
        String email = base + "@ems.local";
        for (int i = 2; !usedEmails.add(email); i++) {
            email = base + i + "@ems.local";
        }
        return email;
    }

    /** "Çağlar Işık" -> "caglar.isik"; Türkçe harfler (özellikle noktasız ı) güvenle ASCII'ye çevrilir. */
    static String asciiSlug(String text) {
        String mapped = text
                .replace('ı', 'i').replace('İ', 'i').replace('ş', 's').replace('Ş', 's')
                .replace('ğ', 'g').replace('Ğ', 'g').replace('ç', 'c').replace('Ç', 'c')
                .replace('ö', 'o').replace('Ö', 'o').replace('ü', 'u').replace('Ü', 'u');
        String ascii = Normalizer.normalize(mapped, Normalizer.Form.NFD).replaceAll("\\p{M}", "");
        String slug = ascii.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]", "");
        return slug.isEmpty() ? "user" : slug;
    }

    private BigDecimal salary(double amount, int roundToHundreds) {
        long rounded = Math.round(amount / (100.0 * roundToHundreds)) * 100L * roundToHundreds;
        return BigDecimal.valueOf(Math.max(rounded, 20000)).setScale(2);
    }

    private <T> T pick(List<T> items) {
        return items.get(rnd.nextInt(items.size()));
    }

    private <T> T weighted(List<T> items, int[] weights) {
        int total = 0;
        for (int w : weights) {
            total += w;
        }
        int roll = rnd.nextInt(total);
        for (int i = 0; i < weights.length; i++) {
            roll -= weights[i];
            if (roll < 0) {
                return items.get(i);
            }
        }
        return items.get(items.size() - 1);
    }

    private static double clamp(double v, double lo, double hi) {
        return Math.max(lo, Math.min(hi, v));
    }

    private static LocalDate max(LocalDate a, LocalDate b) {
        return a.isAfter(b) ? a : b;
    }

    private static LocalDate min(LocalDate a, LocalDate b) {
        return a.isBefore(b) ? a : b;
    }
}
