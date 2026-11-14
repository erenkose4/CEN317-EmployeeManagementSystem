package tr.edu.cu.ems.seed;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Collection;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;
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
import tr.edu.cu.ems.seed.SampleDataGenerator.GeneratedData;
import tr.edu.cu.ems.service.WeekendOnlyWorkingDayCalculator;

/**
 * Üretilen verinin veritabanı kısıtlarına (V1-V3 migrasyonları) uyduğunu Java tarafında doğrular:
 * her kontrol, ilgili DB kısıtının (ck_*, uq_*, fk_*, ex_*) birebir aynasıdır. Böylece seeder, veritabanı
 * olmadan da güvenle geliştirilebilir. Tek tohumla değil, 30 farklı tohum ve boyutla zorlanır.
 */
class SampleDataGeneratorTest {

    static final Clock CLOCK = Clock.fixed(Instant.parse("2026-10-07T09:00:00Z"), ZoneId.of("Europe/Istanbul"));
    static final LocalDate TODAY = LocalDate.of(2026, 10, 7);
    static final Pattern EMAIL = Pattern.compile("^[^@\\s]+@[^@\\s]+\\.[^@\\s]+$");       // ck_employees_email
    static final Pattern DEPT_CODE = Pattern.compile("^[A-Z0-9_]+$");                      // ck_departments_code

    static Map<RoleName, Role> roles() {
        Map<RoleName, Role> m = new EnumMap<>(RoleName.class);
        for (RoleName n : RoleName.values()) {
            m.put(n, new Role(n, n.name()));
        }
        return m;
    }

    static GeneratedData generate(long seed, int count) {
        return new SampleDataGenerator(new SampleDataGenerator.Config(seed, count), CLOCK, roles(), "{bcrypt}hash").generate();
    }

    // ===================================================================== tohum ve tekrarlanabilirlik

    @Test
    void sameSeedProducesIdenticalDataAndDifferentSeedDoesNot() {
        assertEquals(fingerprint(generate(42, 90)), fingerprint(generate(42, 90)));
        assertNotEquals(fingerprint(generate(42, 90)), fingerprint(generate(43, 90)));
    }

    @Test
    void generatorIsSingleUse() {
        SampleDataGenerator g = new SampleDataGenerator(new SampleDataGenerator.Config(1, 30), CLOCK, roles(), "h");
        g.generate();
        assertThrows(IllegalStateException.class, g::generate);
    }

    @Test
    void rejectsTooFewEmployees() {
        assertThrows(IllegalArgumentException.class, () -> new SampleDataGenerator.Config(1, 19));
    }

    // ===================================================================== kısıtlar: 30 farklı tohum

    @Test
    void generatedDataRespectsEveryDatabaseConstraintForManySeedsAndSizes() {
        for (int i = 1; i <= 30; i++) {
            long seed = i * 7919L;
            int count = 20 + (i * 13) % 110;
            GeneratedData data = generate(seed, count);
            String ctx = "seed=" + seed + " count=" + count + ": ";
            assertEquals(count, data.employees().size(), ctx + "çalışan sayısı");
            checkDepartments(data, ctx);
            checkEmployees(data, ctx);
            checkLeaves(data, ctx);
            checkPerformance(data, ctx);
        }
    }

    private void checkDepartments(GeneratedData data, String ctx) {
        Set<String> codes = new HashSet<>(), names = new HashSet<>();
        for (Department d : data.departments()) {
            assertTrue(DEPT_CODE.matcher(d.getCode()).matches(), ctx + "ck_departments_code: " + d.getCode());
            assertTrue(codes.add(d.getCode()), ctx + "uq_departments_code");
            assertTrue(names.add(d.getName()), ctx + "uq_departments_name");
        }
        Set<Employee> seenManagers = java.util.Collections.newSetFromMap(new java.util.IdentityHashMap<>());
        for (var entry : data.managersByDepartmentCode().entrySet()) {
            Employee m = entry.getValue();
            assertEquals(entry.getKey(), m.getDepartment().getCode(), ctx + "fk_departments_manager: yönetici kendi departmanında olmalı");
            assertEquals(EmploymentStatus.ACTIVE, m.getStatus(), ctx + "yönetici aktif olmalı");
            assertTrue(m.hasRole(RoleName.DEPARTMENT_MANAGER), ctx + "yönetici rolü");
            assertTrue(seenManagers.add(m), ctx + "uq_departments_manager: bir kişi tek departmanı yönetir");
        }
        assertFalse(data.managersByDepartmentCode().containsKey("HRD"), ctx + "HRD bilerek yöneticisiz");
        assertTrue(data.managersByDepartmentCode().size() >= 8, ctx + "diğer departmanların yöneticisi var");
    }

    private void checkEmployees(GeneratedData data, String ctx) {
        Set<String> emails = new HashSet<>(), numbers = new HashSet<>();
        for (Employee e : data.employees()) {
            String who = ctx + e.getEmployeeNumber() + ": ";
            assertTrue(EMAIL.matcher(e.getEmail()).matches(), who + "ck_employees_email: " + e.getEmail());
            assertEquals(e.getEmail(), e.getEmail().toLowerCase(java.util.Locale.ROOT), who + "e-posta küçük harf");
            assertTrue(e.getEmail().chars().allMatch(c -> c < 128), who + "e-posta ASCII olmalı: " + e.getEmail());
            assertTrue(emails.add(e.getEmail()), who + "uq_employees_email_lower");
            assertTrue(numbers.add(e.getEmployeeNumber()), who + "uq_employees_number");
            assertTrue(e.getSalary().signum() > 0, who + "ck_employees_salary");
            assertTrue(e.getAnnualLeaveBalance() >= 0, who + "ck_employees_leave_balance");
            assertFalse(e.getHireDate().isAfter(TODAY), who + "işe giriş tarihi gelecekte");
            assertEquals(e.getStatus() == EmploymentStatus.TERMINATED, e.getTerminationDate() != null,
                    who + "ck_employees_termination_status");
            if (e.getTerminationDate() != null) {
                assertFalse(e.getTerminationDate().isBefore(e.getHireDate()), who + "ck_employees_termination_after_hire");
                assertTrue(e.getTerminationDate().isBefore(TODAY), who + "ayrılış tarihi bugünden önce olmalı");
            }
            assertTrue(e.hasRole(RoleName.EMPLOYEE), who + "EMPLOYEE tabanı");
            if (e.hasRole(RoleName.HR) || e.hasRole(RoleName.SYSTEM_ADMIN) || e.hasRole(RoleName.DEPARTMENT_MANAGER)) {
                assertEquals(EmploymentStatus.ACTIVE, e.getStatus(), who + "yetkili roller aktif kalır");
            }
        }
        // Sabit RBAC hesapları.
        Map<String, Employee> byEmail = data.employees().stream().collect(Collectors.toMap(Employee::getEmail, e -> e));
        assertTrue(byEmail.get("admin@ems.local").hasRole(RoleName.SYSTEM_ADMIN), ctx + "admin");
        assertTrue(byEmail.get("hr@ems.local").hasRole(RoleName.HR), ctx + "hr");
        assertTrue(byEmail.get("hr2@ems.local").hasRole(RoleName.HR), ctx + "hr2");
        assertTrue(byEmail.get("manager.it@ems.local").hasRole(RoleName.DEPARTMENT_MANAGER), ctx + "manager.it");
        assertEquals("IT", byEmail.get("manager.it@ems.local").getDepartment().getCode(), ctx + "manager.it IT'de");
        assertSame(byEmail.get("manager.it@ems.local"), data.managersByDepartmentCode().get("IT"), ctx + "IT yöneticisi sabit hesap");
        assertEquals(1, byEmail.get("employee.it@ems.local").getRoles().size(), ctx + "sıradan çalışanın tek rolü");
    }

    private static void assertSame(Object expected, Object actual, String msg) {
        assertTrue(expected == actual, msg);
    }

    private void checkLeaves(GeneratedData data, String ctx) {
        var calc = new WeekendOnlyWorkingDayCalculator();
        Map<Employee, List<LeaveRequest>> byEmployee = new java.util.IdentityHashMap<>();
        for (LeaveRequest l : data.leaveRequests()) {
            Employee owner = l.getEmployee();
            String who = ctx + owner.getEmployeeNumber() + " " + l.getStatus() + " " + l.getStartDate() + "..: ";
            byEmployee.computeIfAbsent(owner, k -> new ArrayList<>()).add(l);

            assertFalse(l.getEndDate().isBefore(l.getStartDate()), who + "ck_leave_requests_dates");
            long calendarDays = ChronoUnit.DAYS.between(l.getStartDate(), l.getEndDate()) + 1;
            assertTrue(l.getTotalDays() > 0 && l.getTotalDays() <= calendarDays, who + "ck_leave_requests_total_days");
            assertEquals(calc.countWorkingDays(l.getStartDate(), l.getEndDate()), l.getTotalDays(), who + "iş günü sayısı");
            assertFalse(l.getStartDate().isBefore(owner.getHireDate()), who + "işe girişten önce izin");
            if (owner.getTerminationDate() != null) {
                assertTrue(l.getEndDate().isBefore(owner.getTerminationDate()), who + "ayrılıştan sonra izin");
            }

            // ck_leave_requests_submitted
            assertTrue(l.getStatus() == LeaveStatus.DRAFT || l.getStatus() == LeaveStatus.CANCELLED || l.getSubmittedAt() != null,
                    who + "ck_leave_requests_submitted");
            // inceleme çiftleri
            assertEquals(l.getManagerReviewer() == null, l.getManagerReviewedAt() == null, who + "ck_..._manager_review_pair");
            assertEquals(l.getHrReviewer() == null, l.getHrReviewedAt() == null, who + "ck_..._hr_review_pair");
            // kendi talebini inceleyemez
            assertTrue(l.getManagerReviewer() != owner && l.getHrReviewer() != owner, who + "ck_leave_requests_no_self_review");
            if (l.getStatus() == LeaveStatus.APPROVED) {
                assertNotNull(l.getHrReviewer(), who + "ck_..._approved_has_hr");
            }
            if (l.getStatus() == LeaveStatus.REJECTED) {
                assertTrue(l.getManagerReviewer() != null || l.getHrReviewer() != null, who + "ck_..._rejected_has_reviewer");
            }
            // gerçek iş akışı kuralları
            if (l.getManagerReviewer() != null) {
                assertSame(data.managersByDepartmentCode().get(owner.getDepartment().getCode()), l.getManagerReviewer(),
                        who + "1. kademeyi yalnızca departmanın kayıtlı yöneticisi verir");
            }
            if (l.getHrReviewer() != null) {
                assertTrue(l.getHrReviewer().hasRole(RoleName.HR) && l.getHrReviewer().getStatus() == EmploymentStatus.ACTIVE,
                        who + "2. kademeyi aktif bir İK verir");
            }
            if (l.getStatus().isPending()) {
                assertTrue(l.getStartDate().isAfter(TODAY), who + "bekleyen talep geçmişte başlamış olamaz");
            }
            // zaman damgaları gelecekte değil ve sıralı
            Instant now = CLOCK.instant();
            for (Instant t : new Instant[] {l.getSubmittedAt(), l.getManagerReviewedAt(), l.getHrReviewedAt()}) {
                assertTrue(t == null || !t.isAfter(now), who + "gelecekte zaman damgası");
            }
            if (l.getSubmittedAt() != null && l.getManagerReviewedAt() != null) {
                assertFalse(l.getManagerReviewedAt().isBefore(l.getSubmittedAt()), who + "inceleme gönderimden önce");
            }
            if (l.getManagerReviewedAt() != null && l.getHrReviewedAt() != null) {
                assertFalse(l.getHrReviewedAt().isBefore(l.getManagerReviewedAt()), who + "İK, yöneticiden önce");
            }
        }

        for (var entry : byEmployee.entrySet()) {
            Employee owner = entry.getKey();
            List<LeaveRequest> occupying = entry.getValue().stream().filter(l -> l.getStatus().occupiesCalendar()).toList();
            for (int i = 0; i < occupying.size(); i++) {
                for (int j = i + 1; j < occupying.size(); j++) {
                    LeaveRequest a = occupying.get(i), b = occupying.get(j);
                    assertTrue(a.getStartDate().isAfter(b.getEndDate()) || b.getStartDate().isAfter(a.getEndDate()),
                            ctx + owner.getEmployeeNumber() + " ex_leave_requests_no_overlap: " + a.getStartDate() + " / " + b.getStartDate());
                }
            }
        }
        // Bakiye = yasal hak - bu yıl rezerve edilen yıllık izin günleri (LeaveRequestService ile aynı model).
        for (Employee e : data.employees()) {
            int entitlement = ChronoUnit.YEARS.between(e.getHireDate(), TODAY) >= 5 ? 20 : 14;
            int reserved = byEmployee.getOrDefault(e, List.of()).stream()
                    .filter(l -> l.getLeaveType() == LeaveType.ANNUAL && l.getStatus().reservesLeaveBalance()
                            && l.getStartDate().getYear() == TODAY.getYear())
                    .mapToInt(LeaveRequest::getTotalDays).sum();
            assertEquals(entitlement - reserved, e.getAnnualLeaveBalance(), ctx + e.getEmployeeNumber() + " bakiye tutarsız");
        }
    }

    private void checkPerformance(GeneratedData data, String ctx) {
        Set<String> unique = new HashSet<>();
        int completedQuarters = (TODAY.getMonthValue() - 1) / 3;
        for (PerformanceRecord p : data.performanceRecords()) {
            Employee e = p.getEmployee();
            String who = ctx + e.getEmployeeNumber() + " " + p.getPeriodYear() + " " + p.getPeriodType() + ": ";
            assertTrue(unique.add(System.identityHashCode(e) + "|" + p.getPeriodYear() + "|" + p.getPeriodType()),
                    who + "uq_performance_employee_period");
            assertTrue(p.getReviewer() != e, who + "ck_performance_no_self_review");
            for (int s : new int[] {p.getQualityScore(), p.getProductivityScore(), p.getTeamworkScore(),
                    p.getCommunicationScore(), p.getInitiativeScore()}) {
                assertTrue(s >= 1 && s <= 5, who + "puan 1-5");
            }
            assertTrue(p.getPeriodYear() >= 2000 && p.getPeriodYear() <= 2100, who + "ck_performance_year");
            Employee manager = data.managersByDepartmentCode().get(e.getDepartment().getCode());
            assertTrue(p.getReviewer() == manager || p.getReviewer().hasRole(RoleName.HR), who + "değerlendiren yönetici veya İK");
            assertEquals(EmploymentStatus.ACTIVE, p.getReviewer().getStatus(), who + "değerlendiren aktif");

            LocalDate periodEnd = switch (p.getPeriodType()) {
                case Q1 -> LocalDate.of(p.getPeriodYear(), 3, 31);
                case Q2 -> LocalDate.of(p.getPeriodYear(), 6, 30);
                case Q3 -> LocalDate.of(p.getPeriodYear(), 9, 30);
                case Q4, ANNUAL -> LocalDate.of(p.getPeriodYear(), 12, 31);
            };
            assertFalse(e.getHireDate().isAfter(periodEnd.minusDays(60)), who + "dönemde yeterince çalışmamış");
            assertTrue(e.getTerminationDate() == null || !e.getTerminationDate().isBefore(periodEnd), who + "dönem sonunda çalışmıyor");
            if (p.getPeriodYear() == TODAY.getYear()) {
                assertNotEquals(ReviewPeriodType.ANNUAL, p.getPeriodType(), who + "bu yılın yıllık değerlendirmesi henüz yok");
                int q = p.getPeriodType().ordinal() + 1;
                assertTrue(q <= completedQuarters, who + "tamamlanmamış çeyrek");
            }
            assertTrue(p.getPeriodYear() <= TODAY.getYear(), who + "gelecek dönem");
        }
    }

    // ===================================================================== çeşitlilik (varsayılan: seed 42, 90 çalışan)

    @Test
    void defaultDatasetCoversEveryLeaveStatusRoleAndEmploymentStatus() {
        GeneratedData data = generate(42, 90);

        Set<LeaveStatus> statuses = data.leaveRequests().stream().map(LeaveRequest::getStatus).collect(Collectors.toSet());
        assertEquals(EnumSet.allOf(LeaveStatus.class), statuses, "6 izin durumunun hepsi örneklenmeli");
        Set<LeaveType> types = data.leaveRequests().stream().map(LeaveRequest::getLeaveType).collect(Collectors.toSet());
        assertEquals(EnumSet.allOf(LeaveType.class), types, "4 izin türünün hepsi");

        Map<RoleName, Long> roleCounts = new EnumMap<>(RoleName.class);
        for (Employee e : data.employees()) {
            for (Role r : e.getRoles()) {
                roleCounts.merge(r.getName(), 1L, Long::sum);
            }
        }
        for (RoleName r : RoleName.values()) {
            assertTrue(roleCounts.getOrDefault(r, 0L) > 0, "rol temsil edilmiyor: " + r);
        }
        assertTrue(roleCounts.get(RoleName.SYSTEM_ADMIN) >= 2 && roleCounts.get(RoleName.HR) >= 3, "birden fazla admin ve İK");

        Set<EmploymentStatus> empStatuses = data.employees().stream().map(Employee::getStatus).collect(Collectors.toSet());
        assertTrue(empStatuses.containsAll(EnumSet.of(EmploymentStatus.ACTIVE, EmploymentStatus.TERMINATED)));

        Set<ReviewPeriodType> periods = data.performanceRecords().stream().map(PerformanceRecord::getPeriodType).collect(Collectors.toSet());
        assertEquals(EnumSet.allOf(ReviewPeriodType.class), periods, "Q1-Q4 ve ANNUAL");

        long onLeaveToday = data.leaveRequests().stream().filter(l -> l.getStatus() == LeaveStatus.APPROVED
                && !l.getStartDate().isAfter(TODAY) && !l.getEndDate().isBefore(TODAY)).count();
        assertTrue(onLeaveToday > 0, "bugün izinde olan biri olmalı");
    }

    @Test
    void departmentsHaveDifferentPerformanceLevelsSoTheBarChartIsMeaningful() {
        GeneratedData data = generate(42, 90);
        Map<String, double[]> sums = new HashMap<>();
        for (PerformanceRecord p : data.performanceRecords()) {
            if (p.getPeriodYear() == 2025 && p.getPeriodType() == ReviewPeriodType.ANNUAL) {
                double[] s = sums.computeIfAbsent(p.getEmployee().getDepartment().getCode(), k -> new double[2]);
                s[0] += p.calculateOverallScore().doubleValue();
                s[1]++;
            }
        }
        double min = sums.values().stream().mapToDouble(s -> s[0] / s[1]).min().orElseThrow();
        double max = sums.values().stream().mapToDouble(s -> s[0] / s[1]).max().orElseThrow();
        assertTrue(max - min > 0.6, "departman ortalamaları çok birbirine yakın: " + min + " .. " + max);
    }

    @Test
    void leaveIsSeasonalSoTheHeatmapShowsAPattern() {
        GeneratedData data = generate(42, 90);
        int[] daysPerMonth = new int[13];
        for (LeaveRequest l : data.leaveRequests()) {
            if (l.getStatus() == LeaveStatus.APPROVED && l.getStartDate().getYear() == 2026) {
                daysPerMonth[l.getStartDate().getMonthValue()] += l.getTotalDays();
            }
        }
        assertTrue(daysPerMonth[7] + daysPerMonth[8] > 2 * (daysPerMonth[1] + daysPerMonth[2]) * 0.8,
                "yaz ayları kış aylarından belirgin yoğun olmalı: " + java.util.Arrays.toString(daysPerMonth));
    }

    // ===================================================================== yardımcı: e-posta dönüşümü

    @Test
    void asciiSlugHandlesTurkishLetters() {
        assertEquals("caglar", SampleDataGenerator.asciiSlug("Çağlar"));
        assertEquals("isik", SampleDataGenerator.asciiSlug("Işık"));
        assertEquals("ibrahim", SampleDataGenerator.asciiSlug("İbrahim"));
        assertEquals("gokhan", SampleDataGenerator.asciiSlug("Gökhan"));
        assertEquals("suleoz", SampleDataGenerator.asciiSlug("Şule Öz"));
        assertEquals("ummuhan", SampleDataGenerator.asciiSlug("Ümmühan"));
        assertEquals("user", SampleDataGenerator.asciiSlug("!!!"), "boş kalırsa yedek değer");
    }

    // ------------------------------------------------------------------ parmak izi

    private static String fingerprint(GeneratedData d) {
        StringBuilder sb = new StringBuilder();
        d.employees().forEach(e -> sb.append(e.getEmail()).append(e.getHireDate()).append(e.getSalary()).append(e.getStatus())
                .append(e.getAnnualLeaveBalance()).append(';'));
        d.leaveRequests().forEach(l -> sb.append(l.getEmployee().getEmployeeNumber()).append(l.getStartDate()).append(l.getEndDate())
                .append(l.getStatus()).append(l.getLeaveType()).append(l.getSubmittedAt()).append(';'));
        d.performanceRecords().forEach(p -> sb.append(p.getEmployee().getEmployeeNumber()).append(p.getPeriodYear())
                .append(p.getPeriodType()).append(p.getQualityScore()).append(p.getInitiativeScore()).append(';'));
        return Integer.toHexString(sb.toString().hashCode()) + ":" + sb.length();
    }
}
