package tr.edu.cu.ems.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.lang.reflect.Proxy;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import tr.edu.cu.ems.domain.entity.Department;
import tr.edu.cu.ems.domain.enums.ReviewPeriodType;
import tr.edu.cu.ems.domain.exception.DepartmentNotFoundException;
import tr.edu.cu.ems.domain.exception.InvalidReportParameterException;
import tr.edu.cu.ems.repository.DepartmentRepository;
import tr.edu.cu.ems.repository.ReportRepository;
import tr.edu.cu.ems.repository.ReportRepository.DepartmentPerformanceRow;
import tr.edu.cu.ems.repository.ReportRepository.HeadcountRow;
import tr.edu.cu.ems.repository.ReportRepository.LeaveIntensityRow;
import tr.edu.cu.ems.service.dto.report.HeadcountReport;
import tr.edu.cu.ems.service.dto.report.LeaveIntensityReport;
import tr.edu.cu.ems.service.dto.report.PerformanceByDepartmentReport;

/** Rapor servisinin şekillendirme ve doğrulama mantığı (SQL'in kendisi PostgreSQL üzerinde ayrıca doğrulandı). */
class ReportServiceTest {

    static final Clock CLOCK = Clock.fixed(Instant.parse("2026-10-07T09:00:00Z"), ZoneId.of("Europe/Istanbul"));

    // ---- sahte depolar: satırlar arayüz projeksiyonlarının Proxy'leridir
    final List<Object[]> calls = new ArrayList<>();
    List<Object> performanceRows = new ArrayList<>();
    List<Object> leaveRows = new ArrayList<>();
    List<Object> headcountRows = new ArrayList<>();
    final Map<Long, Department> departmentsById = new HashMap<>();

    final ReportRepository reportRepo = (ReportRepository) Proxy.newProxyInstance(
            getClass().getClassLoader(), new Class<?>[] {ReportRepository.class}, (p, m, a) -> {
                calls.add(new Object[] {m.getName(), a});
                return switch (m.getName()) {
                    case "averagePerformanceByDepartment", "averagePerformanceForDepartment" -> performanceRows;
                    case "approvedLeaveDaysByDepartmentAndMonth", "approvedLeaveDaysForDepartmentByMonth" -> leaveRows;
                    case "headcountByDepartment" -> headcountRows;
                    default -> throw new UnsupportedOperationException(m.getName());
                };
            });

    final DepartmentRepository departmentRepo = (DepartmentRepository) Proxy.newProxyInstance(
            getClass().getClassLoader(), new Class<?>[] {DepartmentRepository.class}, (p, m, a) -> switch (m.getName()) {
                case "findAll" -> new ArrayList<>(departmentsById.values());
                case "findById" -> Optional.ofNullable(departmentsById.get((Long) a[0]));
                default -> throw new UnsupportedOperationException(m.getName());
            });

    final ReportService service = new ReportService(reportRepo, departmentRepo, CLOCK);

    Department dept(long id, String name) {
        Department d = new Department("D" + id, name);
        LeaveTestWorld.Reflect.setId(d, id);
        departmentsById.put(id, d);
        return d;
    }

    @SuppressWarnings("unchecked")
    static <T> T row(Class<T> type, Map<String, Object> values) {
        return (T) Proxy.newProxyInstance(type.getClassLoader(), new Class<?>[] {type}, (p, m, a) -> {
            String property = Character.toLowerCase(m.getName().charAt(3)) + m.getName().substring(4);
            if (!values.containsKey(property)) {
                throw new IllegalStateException("Satırda yok: " + property);
            }
            return values.get(property);
        });
    }

    static DepartmentPerformanceRow perf(long id, String name, String avg, long count) {
        BigDecimal v = new BigDecimal(avg);
        return row(DepartmentPerformanceRow.class, Map.of("departmentId", id, "departmentName", name, "averageScore", v,
                "quality", v, "productivity", v, "teamwork", v, "communication", v, "initiative", v, "recordCount", count));
    }

    static LeaveIntensityRow leave(long id, String name, int month, long days) {
        return row(LeaveIntensityRow.class, Map.of("departmentId", id, "departmentName", name, "month", month, "leaveDays", days));
    }

    static HeadcountRow headcount(long id, String name, long n) {
        return row(HeadcountRow.class, Map.of("departmentId", id, "departmentName", name, "employeeCount", n));
    }

    // ===================================================================== performans

    @Test
    void performanceDefaultsToCurrentYearAndAnnualPeriod() {
        PerformanceByDepartmentReport report = service.performanceByDepartment(null, null);

        assertEquals(2026, report.year());
        assertEquals(ReviewPeriodType.ANNUAL, report.period());
        Object[] call = calls.get(0);
        assertEquals("averagePerformanceByDepartment", call[0]);
        assertEquals(2026, ((Object[]) call[1])[0]);
        assertEquals("ANNUAL", ((Object[]) call[1])[1], "dönem, SQL'e enum adı olarak gider");
    }

    @Test
    void performanceIsSortedByScoreThenByTurkishName() {
        performanceRows = List.of(perf(1, "Zeta", "3.50", 5), perf(2, "Çözüm", "3.50", 7), perf(3, "Alfa", "4.10", 9),
                perf(4, "İnsan", "3.50", 2), perf(5, "Işık", "3.50", 2));

        List<String> names = service.performanceByDepartment(2025, ReviewPeriodType.Q1).departments().stream()
                .map(d -> d.departmentName()).toList();

        // Eşit puanda Türkçe alfabe: Çözüm (Ç, C'den sonra) < Işık (I, ı) < İnsan (İ) < Zeta
        assertEquals(List.of("Alfa", "Çözüm", "Işık", "İnsan", "Zeta"), names);
    }

    @Test
    void emptyPeriodReturnsAnEmptyListNotAnError() {
        PerformanceByDepartmentReport report = service.performanceByDepartment(2023, ReviewPeriodType.Q1);
        assertTrue(report.departments().isEmpty());
        assertEquals(2023, report.year());
    }

    @Test
    void yearOutsideTheSupportedRangeIsRejected() {
        assertThrows(InvalidReportParameterException.class, () -> service.performanceByDepartment(1999, null));
        assertThrows(InvalidReportParameterException.class, () -> service.leaveIntensity(2101));
        assertThrows(InvalidReportParameterException.class, () -> service.performanceByDepartment(-5, null));
        service.performanceByDepartment(2000, null);     // sınır değerler kabul edilir
        service.performanceByDepartment(2100, null);
    }

    @Test
    void departmentPerformanceRequiresAnExistingDepartmentAndPassesItsId() {
        assertThrows(DepartmentNotFoundException.class, () -> service.performanceForDepartment(99L, 2025, null));
        dept(7, "Finans");

        service.performanceForDepartment(7L, 2025, ReviewPeriodType.Q2);

        Object[] call = calls.get(calls.size() - 1);
        assertEquals("averagePerformanceForDepartment", call[0]);
        assertEquals(7L, ((Object[]) call[1])[2]);
    }

    // ===================================================================== izin yoğunluğu (ısı haritası)

    @Test
    void leaveHeatmapIsFilledWithZerosAndPlacedAtTheRightCells() {
        dept(1, "Satış");
        dept(2, "Finans");
        leaveRows = List.of(leave(2, "Finans", 7, 12), leave(1, "Satış", 1, 3), leave(2, "Finans", 12, 5));

        LeaveIntensityReport report = service.leaveIntensity(2026);

        assertEquals(2 * 12, report.cells().size(), "her (departman, ay) için bir hücre; seyrek değil");
        assertEquals(List.of("Finans", "Satış"), report.departments().stream().map(d -> d.name()).toList());
        Map<String, Long> byCell = new HashMap<>();
        report.cells().forEach(c -> byCell.put(c.departmentIndex() + "/" + c.month(), c.leaveDays()));
        assertEquals(12L, byCell.get("0/7"), "Finans temmuz");
        assertEquals(5L, byCell.get("0/12"), "Finans aralık");
        assertEquals(3L, byCell.get("1/1"), "Satış ocak");
        assertEquals(0L, byCell.get("0/1"), "izin olmayan hücre 0");
        assertEquals(12L, report.maxLeaveDays());
        assertEquals(List.of(1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 11, 12), report.months());
    }

    @Test
    void leaveDepartmentsAreOrderedByTurkishAlphabet() {
        dept(1, "Finans");
        dept(2, "Çağrı Merkezi");
        dept(3, "Zeta");
        dept(4, "İnsan Kaynakları");
        dept(5, "Ar-Ge");

        List<String> names = service.leaveIntensity(2026).departments().stream().map(d -> d.name()).toList();

        assertEquals(List.of("Ar-Ge", "Çağrı Merkezi", "Finans", "İnsan Kaynakları", "Zeta"), names,
                "Ç, F'den ÖNCE gelmeli (ASCII sıralamasında sona düşerdi)");
    }

    @Test
    void duplicateRowsForTheSameCellAreSummedAndUnknownDepartmentsIgnored() {
        dept(1, "Satış");
        leaveRows = List.of(leave(1, "Satış", 3, 4), leave(1, "Satış", 3, 6), leave(42, "Hayalet", 3, 99));

        LeaveIntensityReport report = service.leaveIntensity(2026);

        assertEquals(10L, report.cells().stream().filter(c -> c.month() == 3).findFirst().orElseThrow().leaveDays());
        assertEquals(10L, report.maxLeaveDays(), "kayıtlı olmayan departman sayılmaz");
    }

    @Test
    void departmentLeaveHeatmapHasASingleRow() {
        dept(1, "Satış");
        dept(2, "Finans");
        leaveRows = List.of(leave(2, "Finans", 5, 8));

        LeaveIntensityReport report = service.leaveIntensityForDepartment(2L, 2026);

        assertEquals(1, report.departments().size());
        assertEquals("Finans", report.departments().get(0).name());
        assertEquals(12, report.cells().size());
        assertEquals(8L, report.maxLeaveDays());
        assertThrows(DepartmentNotFoundException.class, () -> service.leaveIntensityForDepartment(404L, 2026));
    }

    @Test
    void emptyLeaveDataStillProducesAZeroGridWithPositiveScaleBase() {
        dept(1, "Satış");
        LeaveIntensityReport report = service.leaveIntensity(2026);
        assertEquals(12, report.cells().size());
        assertTrue(report.cells().stream().allMatch(c -> c.leaveDays() == 0));
        assertEquals(0L, report.maxLeaveDays());
    }

    // ===================================================================== çalışan sayısı

    @Test
    void headcountIsOrderedByCountThenNameAndTotalsCorrectly() {
        headcountRows = List.of(headcount(1, "Zeta", 5), headcount(2, "Çözüm", 5), headcount(3, "Alfa", 12), headcount(4, "Boş", 0));

        HeadcountReport report = service.headcountByDepartment();

        assertEquals(22L, report.total());
        assertEquals(List.of("Alfa", "Çözüm", "Zeta", "Boş"), report.departments().stream().map(d -> d.departmentName()).toList());
        assertEquals(0L, report.departments().get(3).employeeCount(), "çalışanı olmayan departman 0 ile yer alır");
    }
}
