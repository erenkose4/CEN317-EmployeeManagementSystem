package tr.edu.cu.ems.service;

import jakarta.validation.constraints.*;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Set;
import tr.edu.cu.ems.domain.enums.*;

public final class ManagementInputs {
    private ManagementInputs() {}
    public record EmployeeInput(@NotBlank @Size(max=80) String firstName,
        @NotBlank @Size(max=80) String lastName, @NotBlank @Email @Size(max=255) String email,
        @NotBlank @Size(max=100) String jobTitle, @NotNull @Positive Long departmentId,
        @NotNull LocalDate hireDate, @Size(max=500) String reason,
        @Positive @Digits(integer=10,fraction=2) BigDecimal salary, @Size(min=12,max=72) String password,
        @PositiveOrZero Long version) {}
    public record DepartmentInput(@NotBlank @Pattern(regexp="[A-Z0-9_]{1,20}") String code,
        @NotBlank @Size(max=100) String name, @Size(max=500) String description, @PositiveOrZero Long version) {}
    public record ManagerInput(@Positive Long employeeId, @NotNull @PositiveOrZero Long version) {}
    public record TerminationInput(@NotNull LocalDate date, @NotBlank @Size(max=500) String reason,
        @NotNull @PositiveOrZero Long version) {}
    public record SalaryInput(@NotNull @Positive @Digits(integer=10,fraction=2) BigDecimal amount,
        @NotNull LocalDate effectiveDate, @NotBlank @Size(max=500) String reason, @NotNull @PositiveOrZero Long version) {}
    public record RoleInput(@NotNull Set<@NotNull RoleName> roles, @NotNull @PositiveOrZero Long version) {}
    public record StatusInput(@NotNull EmploymentStatus status, @NotNull @PositiveOrZero Long version) {}
    public record PasswordInput(@NotBlank @Size(min=12,max=72) String password) {}
    public record OwnPasswordInput(@NotBlank String currentPassword, @NotBlank @Size(min=12,max=72) String password) {}
    public record ProfileInput(@NotNull @Size(max=30) String phone, @NotNull @Size(max=500) String bio) {}
    public record PerformanceInput(@Min(2000) @Max(2100) int periodYear, @NotNull ReviewPeriodType periodType,
        @Min(1) @Max(5) int qualityScore, @Min(1) @Max(5) int productivityScore,
        @Min(1) @Max(5) int teamworkScore, @Min(1) @Max(5) int communicationScore,
        @Min(1) @Max(5) int initiativeScore, @Size(max=2000) String comments,
        @Size(max=2000) String goals, @NotBlank @Pattern(regexp="DRAFT|PUBLISHED") String reviewStatus,
        @PositiveOrZero Long version) {}
    public record CycleInput(@Min(2000) @Max(2100) int year, @NotNull ReviewPeriodType period, @NotNull LocalDate dueDate) {}
    public record HolidayInput(@NotNull LocalDate day, @NotBlank @Size(max=150) String name) {}
    public record GrantInput(@Min(2000) @Max(2100) int year, @Min(1) @Max(366) int days,
        @NotBlank @Size(max=500) String reason, @NotNull @PositiveOrZero Long version) {}
}
