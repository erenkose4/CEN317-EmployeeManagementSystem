package tr.edu.cu.ems.repository;

import java.math.BigDecimal;
import java.util.List;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;
import tr.edu.cu.ems.domain.entity.Employee;

/**
 * Rapor/dashboard için toplulaştırma sorguları (yalnızca okuma).
 *
 * <p>Neden NATIVE SQL? "Aylık izin yoğunluğu" için bir izin talebinin günlerini AY AY saymak gerekir
 * (30 Eylül'de başlayıp 3 Ekim'de biten izin iki aya bölünür); bu, JPQL'de yazılamayan
 * {@code generate_series} ile yapılır. Tutarlılık için üç sorgu da native SQL'dir.
 *
 * <p>Notlar: takma adlar çift tırnaklıdır, böylece PostgreSQL büyük/küçük harfi korur ve arayüz
 * projeksiyonlarındaki getter adlarıyla eşleşir. Tür dönüşümleri {@code ::} yerine {@code CAST}'tir;
 * {@code ::} ve {@code :param} sözdizimi native sorgularda karışabilir. Çalışan sayıları güncel departmana göre; izin/performans raporları
 * kaydın sakladığı departman kimliğine göre hesaplanır.
 */
public interface ReportRepository extends Repository<Employee, Long> {

    // ------------------------------------------------------------------ departman bazlı ortalama performans

    String PERFORMANCE_SELECT = """
            SELECT d.id AS "departmentId", d.name AS "departmentName",
                   ROUND(AVG((p.quality_score + p.productivity_score + p.teamwork_score
                              + p.communication_score + p.initiative_score) / 5.0), 2) AS "averageScore",
                   ROUND(AVG(p.quality_score), 2)       AS "quality",
                   ROUND(AVG(p.productivity_score), 2)  AS "productivity",
                   ROUND(AVG(p.teamwork_score), 2)      AS "teamwork",
                   ROUND(AVG(p.communication_score), 2) AS "communication",
                   ROUND(AVG(p.initiative_score), 2)    AS "initiative",
                   COUNT(*) AS "recordCount"
            FROM performance_records p
            JOIN employees e ON e.id = p.employee_id
            JOIN departments d ON d.id = p.department_id
            WHERE p.period_year = :year AND p.period_type = :periodType AND p.review_status = 'PUBLISHED'
            """;
    String PERFORMANCE_GROUP = " GROUP BY d.id, d.name ORDER BY \"averageScore\" DESC, d.name";

    @Query(value = PERFORMANCE_SELECT + PERFORMANCE_GROUP, nativeQuery = true)
    List<DepartmentPerformanceRow> averagePerformanceByDepartment(@Param("year") int year,
                                                                  @Param("periodType") String periodType);

    @Query(value = PERFORMANCE_SELECT + " AND d.id = :departmentId" + PERFORMANCE_GROUP, nativeQuery = true)
    List<DepartmentPerformanceRow> averagePerformanceForDepartment(@Param("year") int year,
                                                                   @Param("periodType") String periodType,
                                                                   @Param("departmentId") Long departmentId);

    // ------------------------------------------------------------------ aylık izin kullanım yoğunluğu

    /**
     * Onaylı izinlerin hafta içi günleri, ay bazında. {@code generate_series} timestamp'e CAST edilir:
     * date verilirse PostgreSQL timestamptz seçer ve gün hesabı oturum saat dilimine bağlı kayabilir.
     */
    String LEAVE_SELECT = """
            SELECT d.id AS "departmentId", d.name AS "departmentName",
                   CAST(EXTRACT(MONTH FROM g.leave_day) AS integer) AS "month",
                   COUNT(*) AS "leaveDays"
            FROM leave_requests l
            JOIN employees e ON e.id = l.employee_id
            JOIN departments d ON d.id = l.department_id
            CROSS JOIN LATERAL generate_series(CAST(l.start_date AS timestamp), CAST(l.end_date AS timestamp),
                                               interval '1 day') AS g(leave_day)
            WHERE l.status = 'APPROVED'
              AND EXTRACT(ISODOW FROM g.leave_day) < 6
              AND NOT EXISTS (SELECT 1 FROM company_holidays h WHERE h.day = CAST(g.leave_day AS date))
              AND EXTRACT(YEAR FROM g.leave_day) = :year
            """;
    String LEAVE_GROUP = " GROUP BY d.id, d.name, EXTRACT(MONTH FROM g.leave_day) ORDER BY d.name, \"month\"";

    @Query(value = LEAVE_SELECT + LEAVE_GROUP, nativeQuery = true)
    List<LeaveIntensityRow> approvedLeaveDaysByDepartmentAndMonth(@Param("year") int year);

    @Query(value = LEAVE_SELECT + " AND d.id = :departmentId" + LEAVE_GROUP, nativeQuery = true)
    List<LeaveIntensityRow> approvedLeaveDaysForDepartmentByMonth(@Param("year") int year,
                                                                  @Param("departmentId") Long departmentId);

    // ------------------------------------------------------------------ departmanlara göre çalışan sayısı

    @Query(value = """
            SELECT d.id AS "departmentId", d.name AS "departmentName", COUNT(e.id) AS "employeeCount"
            FROM departments d
            LEFT JOIN employees e ON e.department_id = d.id AND e.status <> 'TERMINATED'
            GROUP BY d.id, d.name
            ORDER BY COUNT(e.id) DESC, d.name
            """, nativeQuery = true)
    List<HeadcountRow> headcountByDepartment();

    // ------------------------------------------------------------------ arayüz projeksiyonları

    interface DepartmentPerformanceRow {
        Long getDepartmentId();

        String getDepartmentName();

        BigDecimal getAverageScore();

        BigDecimal getQuality();

        BigDecimal getProductivity();

        BigDecimal getTeamwork();

        BigDecimal getCommunication();

        BigDecimal getInitiative();

        Long getRecordCount();
    }

    interface LeaveIntensityRow {
        Long getDepartmentId();

        String getDepartmentName();

        Integer getMonth();

        Long getLeaveDays();
    }

    interface HeadcountRow {
        Long getDepartmentId();

        String getDepartmentName();

        Long getEmployeeCount();
    }
}
