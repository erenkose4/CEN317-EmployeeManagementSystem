package tr.edu.cu.ems.service;

import java.text.Collator;
import java.time.Clock;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tr.edu.cu.ems.domain.entity.Department;
import tr.edu.cu.ems.domain.enums.ReviewPeriodType;
import tr.edu.cu.ems.domain.exception.DepartmentNotFoundException;
import tr.edu.cu.ems.domain.exception.InvalidReportParameterException;
import tr.edu.cu.ems.repository.DepartmentRepository;
import tr.edu.cu.ems.repository.ReportRepository;
import tr.edu.cu.ems.repository.ReportRepository.DepartmentPerformanceRow;
import tr.edu.cu.ems.repository.ReportRepository.HeadcountRow;
import tr.edu.cu.ems.repository.ReportRepository.LeaveIntensityRow;
import tr.edu.cu.ems.service.dto.report.DepartmentPerformanceView;
import tr.edu.cu.ems.service.dto.report.DepartmentRef;
import tr.edu.cu.ems.service.dto.report.HeadcountReport;
import tr.edu.cu.ems.service.dto.report.LeaveIntensityReport;
import tr.edu.cu.ems.service.dto.report.PerformanceByDepartmentReport;

/**
 * Dashboard raporları. Sorguları {@link ReportRepository} yapar; bu sınıf yalnızca parametreleri doğrular
 * ve sonucu grafik dostu biçime sokar (eksik ayları 0 ile doldurmak, Türkçe sıralama, DTO'ya çevirmek).
 *
 * <p>YETKİ bu sınıfta DEĞİL, controller'daki {@code @PreAuthorize} politikalarındadır: şirket geneli
 * raporlar {@code REPORT_COMPANY}, departman raporları {@code CAN_ACCESS_DEPARTMENT_REPORT} ister.
 * Departman raporları, çağıran yetkili olsa da yalnızca istenen departmanı döndürür.
 */
@Service
@Transactional(readOnly = true)
public class ReportService {

    static final int MIN_YEAR = 2000;
    static final int MAX_YEAR = 2100;

    private final ReportRepository reports;
    private final DepartmentRepository departments;
    private final Clock clock;
    /** Türkçe harf sıralaması (Ç, Ğ, İ, Ö, Ş, Ü doğru yerde); DB harmanlamasından bağımsızdır. */
    private final Collator turkish = Collator.getInstance(Locale.forLanguageTag("tr"));

    public ReportService(ReportRepository reports, DepartmentRepository departments, Clock clock) {
        this.reports = reports;
        this.departments = departments;
        this.clock = clock;
    }

    // ===================================================================== departman bazlı ortalama performans

    public PerformanceByDepartmentReport performanceByDepartment(Integer year, ReviewPeriodType period) {
        int y = resolveYear(year);
        ReviewPeriodType p = period == null ? ReviewPeriodType.ANNUAL : period;
        return performanceReport(y, p, reports.averagePerformanceByDepartment(y, p.name()));
    }

    public PerformanceByDepartmentReport performanceForDepartment(Long departmentId, Integer year, ReviewPeriodType period) {
        requireDepartment(departmentId);
        int y = resolveYear(year);
        ReviewPeriodType p = period == null ? ReviewPeriodType.ANNUAL : period;
        return performanceReport(y, p, reports.averagePerformanceForDepartment(y, p.name(), departmentId));
    }

    private PerformanceByDepartmentReport performanceReport(int year, ReviewPeriodType period,
                                                            List<DepartmentPerformanceRow> rows) {
        List<DepartmentPerformanceView> views = new ArrayList<>();
        for (DepartmentPerformanceRow r : rows) {
            views.add(new DepartmentPerformanceView(r.getDepartmentId(), r.getDepartmentName(), r.getAverageScore(),
                    r.getRecordCount(), new DepartmentPerformanceView.Competencies(r.getQuality(), r.getProductivity(),
                    r.getTeamwork(), r.getCommunication(), r.getInitiative())));
        }
        // Puana göre azalan; eşitlikte Türkçe ada göre (SQL sıralaması DB harmanlamasına bağlıdır).
        views.sort(Comparator.comparing(DepartmentPerformanceView::averageScore).reversed()
                .thenComparing(DepartmentPerformanceView::departmentName, turkish));
        return new PerformanceByDepartmentReport(year, period, List.copyOf(views));
    }

    // ===================================================================== aylık izin kullanım yoğunluğu

    public LeaveIntensityReport leaveIntensity(Integer year) {
        int y = resolveYear(year);
        List<Department> all = departments.findAll().stream()
                .sorted(Comparator.comparing(Department::getName, turkish)).toList();
        return leaveReport(y, all, reports.approvedLeaveDaysByDepartmentAndMonth(y));
    }

    public LeaveIntensityReport leaveIntensityForDepartment(Long departmentId, Integer year) {
        Department department = requireDepartment(departmentId);
        int y = resolveYear(year);
        return leaveReport(y, List.of(department), reports.approvedLeaveDaysForDepartmentByMonth(y, departmentId));
    }

    private LeaveIntensityReport leaveReport(int year, List<Department> axis, List<LeaveIntensityRow> rows) {
        Map<Long, Map<Integer, Long>> daysByDepartmentAndMonth = new HashMap<>();
        for (LeaveIntensityRow r : rows) {
            daysByDepartmentAndMonth.computeIfAbsent(r.getDepartmentId(), k -> new HashMap<>())
                    .merge(r.getMonth(), r.getLeaveDays(), Long::sum);
        }
        List<LeaveIntensityReport.Cell> cells = new ArrayList<>();
        long max = 0;
        for (int i = 0; i < axis.size(); i++) {
            Map<Integer, Long> months = daysByDepartmentAndMonth.getOrDefault(axis.get(i).getId(), Map.of());
            for (int month = 1; month <= 12; month++) {
                long days = months.getOrDefault(month, 0L);
                cells.add(new LeaveIntensityReport.Cell(i, month, days));
                max = Math.max(max, days);
            }
        }
        List<DepartmentRef> refs = axis.stream().map(d -> new DepartmentRef(d.getId(), d.getName())).toList();
        return new LeaveIntensityReport(year, refs, List.of(1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 11, 12),
                List.copyOf(cells), max);
    }

    // ===================================================================== departmanlara göre çalışan sayısı

    public HeadcountReport headcountByDepartment() {
        List<HeadcountReport.Item> items = new ArrayList<>();
        long total = 0;
        for (HeadcountRow r : reports.headcountByDepartment()) {
            items.add(new HeadcountReport.Item(r.getDepartmentId(), r.getDepartmentName(), r.getEmployeeCount()));
            total += r.getEmployeeCount();
        }
        items.sort(Comparator.comparingLong(HeadcountReport.Item::employeeCount).reversed()
                .thenComparing(HeadcountReport.Item::departmentName, turkish));
        return new HeadcountReport(total, List.copyOf(items));
    }

    // ===================================================================== yardımcılar

    private int resolveYear(Integer year) {
        int y = year == null ? LocalDate.now(clock).getYear() : year;
        if (y < MIN_YEAR || y > MAX_YEAR) {
            throw new InvalidReportParameterException("Yıl " + MIN_YEAR + " ile " + MAX_YEAR + " arasında olmalıdır: " + y);
        }
        return y;
    }

    private Department requireDepartment(Long departmentId) {
        return departments.findById(departmentId).orElseThrow(() -> new DepartmentNotFoundException(departmentId));
    }
}
