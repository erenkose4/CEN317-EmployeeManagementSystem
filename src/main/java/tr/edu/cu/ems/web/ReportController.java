package tr.edu.cu.ems.web;

import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import tr.edu.cu.ems.domain.enums.ReviewPeriodType;
import tr.edu.cu.ems.domain.exception.DepartmentNotFoundException;
import tr.edu.cu.ems.domain.exception.InvalidReportParameterException;
import tr.edu.cu.ems.security.Policies;
import tr.edu.cu.ems.service.ReportService;
import tr.edu.cu.ems.service.dto.report.HeadcountReport;
import tr.edu.cu.ems.service.dto.report.LeaveIntensityReport;
import tr.edu.cu.ems.service.dto.report.PerformanceByDepartmentReport;

/**
 * Raporlama / dashboard verisi (grafik kütüphanesi için JSON).
 *
 * <pre>
 * UÇ NOKTA                                                  | ÇALIŞAN | DEPT.YÖN. | HR | SİS.ADMİN
 * ----------------------------------------------------------+---------+-----------+----+----------
 * GET /api/reports/company/performance-by-department        | -       | -         | T  | -
 * GET /api/reports/company/leave-intensity                  | -       | -         | T  | -
 * GET /api/reports/company/headcount-by-department          | -       | -         | T  | -
 * GET /api/reports/departments/{departmentId}/performance   | -       | D         | T  | -
 * GET /api/reports/departments/{departmentId}/leave-intensity | -     | D         | T  | -
 * </pre>
 * Şirket geneli uç noktalar tüm departmanları gösterdiği için yalnızca HR'dadır. Departman yöneticisi,
 * aynı grafiklerin KENDİ departmanına ait sürümünü departman uç noktalarından alır; başka bir departmanın
 * id'siyle çağırırsa 403 alır. Sistem Admin hiçbirine erişemez (İK verisine erişimi yoktur).
 *
 * <p>Sorgu parametreleri: {@code year} (varsayılan: bu yıl), {@code period} (Q1, Q2, Q3, Q4, ANNUAL;
 * varsayılan ANNUAL). Bireysel çalışan kendi performansını {@code /api/me/performance-records} ile görür.
 */
@RestController
@RequestMapping("/api/reports")
public class ReportController {

    private final ReportService reports;

    public ReportController(ReportService reports) {
        this.reports = reports;
    }

    // ------------------------------------------------------------------ şirket geneli (yalnızca HR)

    @PreAuthorize(Policies.REPORT_COMPANY)
    @GetMapping("/company/performance-by-department")
    public PerformanceByDepartmentReport companyPerformance(
            @RequestParam(name = "year", required = false) Integer year,
            @RequestParam(name = "period", required = false) ReviewPeriodType period) {
        return reports.performanceByDepartment(year, period);
    }

    @PreAuthorize(Policies.REPORT_COMPANY)
    @GetMapping("/company/leave-intensity")
    public LeaveIntensityReport companyLeaveIntensity(
            @RequestParam(name = "year", required = false) Integer year) {
        return reports.leaveIntensity(year);
    }

    @PreAuthorize(Policies.REPORT_COMPANY)
    @GetMapping("/company/headcount-by-department")
    public HeadcountReport companyHeadcount() {
        return reports.headcountByDepartment();
    }

    // ------------------------------------------------------------------ departman kapsamı (yönetici kendi departmanı, HR hepsi)

    @PreAuthorize(Policies.CAN_ACCESS_DEPARTMENT_REPORT)
    @GetMapping("/departments/{departmentId}/performance")
    public PerformanceByDepartmentReport departmentPerformance(
            @PathVariable Long departmentId,
            @RequestParam(name = "year", required = false) Integer year,
            @RequestParam(name = "period", required = false) ReviewPeriodType period) {
        return reports.performanceForDepartment(departmentId, year, period);
    }

    @PreAuthorize(Policies.CAN_ACCESS_DEPARTMENT_REPORT)
    @GetMapping("/departments/{departmentId}/leave-intensity")
    public LeaveIntensityReport departmentLeaveIntensity(
            @PathVariable Long departmentId,
            @RequestParam(name = "year", required = false) Integer year) {
        return reports.leaveIntensityForDepartment(departmentId, year);
    }

    // ------------------------------------------------------------------ hata eşleme (yalnızca bu controller)

    @ExceptionHandler(InvalidReportParameterException.class)
    public ResponseEntity<Map<String, String>> invalidParameter(InvalidReportParameterException e) {
        return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(Map.of("error", e.getMessage()));
    }

    @ExceptionHandler(DepartmentNotFoundException.class)
    public ResponseEntity<Map<String, String>> departmentNotFound(DepartmentNotFoundException e) {
        return ResponseEntity.status(HttpStatus.NOT_FOUND).body(Map.of("error", e.getMessage()));
    }
}
