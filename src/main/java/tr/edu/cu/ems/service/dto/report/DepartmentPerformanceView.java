package tr.edu.cu.ems.service.dto.report;

import java.math.BigDecimal;

/**
 * Bir departmanın seçilen dönemdeki performans özeti. {@code averageScore} 5 yetkinliğin ortalamasıdır
 * (1-5). Yetkinlik ortalamaları radar grafiği için de kullanılabilir.
 */
public record DepartmentPerformanceView(
        Long departmentId,
        String departmentName,
        BigDecimal averageScore,
        long recordCount,
        Competencies competencies) {

    public record Competencies(BigDecimal quality, BigDecimal productivity, BigDecimal teamwork,
                               BigDecimal communication, BigDecimal initiative) {
    }
}
