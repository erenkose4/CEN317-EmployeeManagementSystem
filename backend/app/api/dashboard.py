from fastapi import APIRouter, Depends
from sqlalchemy import BigInteger, Integer, String, column, extract, func, table
from sqlalchemy.orm import Session

from app.deps import get_current_user, get_db, require_hr_or_admin
from app.models.department import Department
from app.models.leave_request import LeaveRequest
from app.models.user import User
from app.models.role import Role
from app.permissions import manages_own_department
from app.schemas.dashboard import (
    AdminDashboardSummary,
    DepartmentLeaveStat,
    EmployeeDashboardSummary,
    HRDashboardSummary,
    ManagerDashboardSummary,
    MonthlyLeaveTrend,
)

router = APIRouter(prefix="/dashboard", tags=["dashboard"])
PENDING_LEAVE_STATUSES = ("PENDING_MANAGER_APPROVAL", "PENDING_HR_APPROVAL")
performance_records = table(
    "performance_records",
    column("employee_id", BigInteger),
    column("department_id", BigInteger),
    column("quality_score", Integer),
    column("productivity_score", Integer),
    column("teamwork_score", Integer),
    column("communication_score", Integer),
    column("initiative_score", Integer),
    column("review_status", String),
)


def _average_performance(
    db: Session,
    *,
    employee_id: int | None = None,
    department_id: int | None = None,
) -> float | None:
    record_score = (
        performance_records.c.quality_score
        + performance_records.c.productivity_score
        + performance_records.c.teamwork_score
        + performance_records.c.communication_score
        + performance_records.c.initiative_score
    )
    query = db.query(func.avg(record_score * 4.0)).filter(
        performance_records.c.review_status == "PUBLISHED",
        performance_records.c.employee_id.in_(db.query(User.id).filter(~User.roles.any(Role.name == "SYSTEM_ADMIN"))),
    )
    if employee_id is not None:
        query = query.filter(performance_records.c.employee_id == employee_id)
    if department_id is not None:
        query = query.filter(performance_records.c.department_id == department_id)
    average = query.scalar()
    return round(float(average), 2) if average is not None else None


@router.get(
    "/summary",
    response_model=(
        EmployeeDashboardSummary
        | ManagerDashboardSummary
        | HRDashboardSummary
        | AdminDashboardSummary
    ),
)
def get_summary(
    db: Session = Depends(get_db),
    current_user: User = Depends(get_current_user),
) -> (
    EmployeeDashboardSummary
    | ManagerDashboardSummary
    | HRDashboardSummary
    | AdminDashboardSummary
):
    if current_user.has_role("SYSTEM_ADMIN"):
        return AdminDashboardSummary(
            total_employees=db.query(User).filter(User.status == "ACTIVE").count(),
            total_leaves=db.query(LeaveRequest).count(),
            average_performance=_average_performance(db),
        )

    if current_user.has_role("HR"):
        return HRDashboardSummary(
            total_employees=db.query(User)
            .filter(User.status == "ACTIVE", ~User.roles.any(Role.name == "SYSTEM_ADMIN"))
            .count(),
            hr_pending_approvals=db.query(LeaveRequest)
            .filter(LeaveRequest.status == "PENDING_HR_APPROVAL")
            .count(),
            average_performance=_average_performance(db),
        )

    if manages_own_department(db, current_user):
        pending_approvals = (
            db.query(LeaveRequest)
            .join(Department, Department.id == LeaveRequest.department_id)
            .filter(
                Department.manager_id == current_user.id,
                LeaveRequest.status == "PENDING_MANAGER_APPROVAL",
            )
            .count()
        )
        return ManagerDashboardSummary(
            pending_approvals=pending_approvals,
            average_performance=_average_performance(
                db,
                department_id=current_user.department_id,
            ),
        )

    pending_leaves = (
        db.query(LeaveRequest)
        .filter(
            LeaveRequest.employee_id == current_user.id,
            LeaveRequest.status.in_(PENDING_LEAVE_STATUSES),
        )
        .count()
    )
    return EmployeeDashboardSummary(
        pending_leaves=pending_leaves,
        remaining_annual_days=current_user.annual_leave_balance,
        average_performance=_average_performance(db, employee_id=current_user.id),
    )


@router.get(
    "/dept-leave-stats",
    response_model=list[DepartmentLeaveStat],
)
def department_leave_stats(
    db: Session = Depends(get_db),
    current_user: User = Depends(require_hr_or_admin),
) -> list[DepartmentLeaveStat]:
    rows = (
        db.query(
            Department.id.label("department_id"),
            Department.name.label("department"),
            func.count(LeaveRequest.id).label("total"),
        )
        .outerjoin(
            LeaveRequest,
            (LeaveRequest.department_id == Department.id)
            & (LeaveRequest.submitted_at.is_not(None))
            & (LeaveRequest.status != "CANCELLED"),
        )
        .group_by(Department.id, Department.name)
        .order_by(Department.name)
        .all()
    )
    return [DepartmentLeaveStat.model_validate(row._mapping) for row in rows]


@router.get(
    "/monthly-trend",
    response_model=list[MonthlyLeaveTrend],
)
def monthly_leave_trend(
    db: Session = Depends(get_db),
    current_user: User = Depends(require_hr_or_admin),
) -> list[MonthlyLeaveTrend]:
    year = extract("year", LeaveRequest.submitted_at).label("year")
    month = extract("month", LeaveRequest.submitted_at).label("month")
    rows = (
        db.query(year, month, func.count(LeaveRequest.id).label("total"))
        .filter(
            LeaveRequest.submitted_at.is_not(None),
            LeaveRequest.status != "CANCELLED",
        )
        .group_by(year, month)
        .order_by(year, month)
        .all()
    )
    return [
        MonthlyLeaveTrend(
            year=int(row.year),
            month=int(row.month),
            total=row.total,
        )
        for row in rows
    ]
