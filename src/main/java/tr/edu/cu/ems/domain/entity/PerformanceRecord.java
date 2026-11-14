package tr.edu.cu.ems.domain.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.math.RoundingMode;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.hibernate.annotations.Formula;
import tr.edu.cu.ems.domain.enums.ReviewPeriodType;

/**
 * Dönemlik performans kaydı: 5 yetkinlik puanı (1-5). Radar/çubuk/çizgi grafiklerinin
 * ham verisidir.
 *
 * <p>İlişkiler: {@code employee} (değerlendirilen) ve {@code reviewer} (değerlendiren),
 * ikisi de Employee'ye N — 1, LAZY. Kişi kendini değerlendiremez (DB: ck_performance_no_self_review).
 */
@Entity
@Table(
        name = "performance_records",
        uniqueConstraints = @UniqueConstraint(
                name = "uq_performance_employee_period",
                columnNames = {"employee_id", "period_year", "period_type"}))
@Getter
@Setter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class PerformanceRecord extends BaseEntity {

    @NotNull
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "employee_id", nullable = false, updatable = false)
    private Employee employee;

    @NotNull
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "reviewer_id", nullable = false)
    private Employee reviewer;

    @Min(2000)
    @Max(2100)
    @Column(name = "period_year", nullable = false, updatable = false)
    private int periodYear;

    @NotNull
    @Enumerated(EnumType.STRING)
    @Column(name = "period_type", nullable = false, length = 10, updatable = false)
    private ReviewPeriodType periodType;

    @Min(1) @Max(5)
    @Column(name = "quality_score", nullable = false)
    private int qualityScore;

    @Min(1) @Max(5)
    @Column(name = "productivity_score", nullable = false)
    private int productivityScore;

    @Min(1) @Max(5)
    @Column(name = "teamwork_score", nullable = false)
    private int teamworkScore;

    @Min(1) @Max(5)
    @Column(name = "communication_score", nullable = false)
    private int communicationScore;

    @Min(1) @Max(5)
    @Column(name = "initiative_score", nullable = false)
    private int initiativeScore;

    @Size(max = 2000)
    @Column(name = "comments", length = 2000)
    private String comments;

    /**
     * Genel puan DB'de SAKLANMAZ (türetilmiş veri, tutarsızlık riski); okunurken hesaplanır.
     * Salt okunurdur ve kayıt/güncelleme sonrası entity yeniden yüklenene kadar null olabilir;
     * bellek içi hesap için {@link #calculateOverallScore()} kullanın.
     * Dashboard sorgularında (AVG vb.) HQL içinde de kullanılabilir.
     */
    @Setter(AccessLevel.NONE)
    @Formula("ROUND((quality_score + productivity_score + teamwork_score"
            + " + communication_score + initiative_score) / 5.0, 2)")
    private BigDecimal overallScore;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "department_id", nullable = false, updatable = false)
    private Department departmentSnapshot;

    public PerformanceRecord(Employee employee, Employee reviewer,
                             int periodYear, ReviewPeriodType periodType) {
        this.employee = employee;
        this.departmentSnapshot = employee.getDepartment();
        this.reviewer = reviewer;
        this.periodYear = periodYear;
        this.periodType = periodType;
    }

    /** 5 yetkinliğin ortalaması (2 ondalık); DB formülüyle aynı sonucu verir. */
    public BigDecimal calculateOverallScore() {
        int sum = qualityScore + productivityScore + teamworkScore + communicationScore + initiativeScore;
        return BigDecimal.valueOf(sum).divide(BigDecimal.valueOf(5), 2, RoundingMode.HALF_UP);
    }
}
