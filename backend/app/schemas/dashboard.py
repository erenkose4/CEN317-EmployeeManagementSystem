from pydantic import BaseModel


class EmployeeDashboardSummary(BaseModel):
    pending_leaves: int
    remaining_annual_days: int
    average_performance: float | None


class ManagerDashboardSummary(BaseModel):
    pending_approvals: int
    average_performance: float | None


class HRDashboardSummary(BaseModel):
    total_employees: int
    hr_pending_approvals: int
    average_performance: float | None


class AdminDashboardSummary(BaseModel):
    total_employees: int
    total_leaves: int
    average_performance: float | None


class DepartmentLeaveStat(BaseModel):
    department_id: int
    department: str
    total: int


class MonthlyLeaveTrend(BaseModel):
    year: int
    month: int
    total: int
