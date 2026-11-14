package tr.edu.cu.ems.service.dto.report;

import java.util.List;
import tr.edu.cu.ems.domain.enums.ReviewPeriodType;

/** "Departman bazlı ortalama performans": ortalama puana göre azalan sıralıdır. Veri yoksa liste boştur. */
public record PerformanceByDepartmentReport(int year, ReviewPeriodType period,
                                            List<DepartmentPerformanceView> departments) {
}
