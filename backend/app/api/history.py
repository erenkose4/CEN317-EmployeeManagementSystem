from datetime import date, datetime, time, timedelta
from fastapi import APIRouter, Depends, HTTPException, Query, status
from sqlalchemy import text
from sqlalchemy.orm import Session

from app import salaries
from app.permissions import manages_employee, require_employee_visibility
from app.deps import get_current_user, get_db, require_admin
from app.models.department import Department
from app.models.history import AuditEvent, SalaryHistory, CareerHistory
from app.models.user import User
from app.schemas.history import (
    SalaryHistoryItem,
    SalaryHistoryList,
    CareerHistoryItem,
    CareerHistoryList,
    AuditEventList,
)

router = APIRouter(prefix="/history", tags=["history"])


@router.get("/audit", response_model=AuditEventList, summary="List audit events")
def list_audit_events(
    category: str | None = Query(default=None, min_length=1, max_length=30),
    action: str | None = Query(default=None, min_length=1, max_length=80),
    actor_id: int | None = Query(default=None, gt=0),
    subject_id: int | None = Query(default=None, gt=0),
    from_date: date | None = None,
    to_date: date | None = None,
    limit: int = Query(default=50, ge=1, le=100),
    offset: int = Query(default=0, ge=0),
    db: Session = Depends(get_db),
    current_user: User = Depends(require_admin),
) -> AuditEventList:
    if from_date is not None and to_date is not None and from_date > to_date:
        raise HTTPException(status_code=422, detail="from_date must be on or before to_date")

    query = db.query(AuditEvent)
    if category is not None:
        query = query.filter(AuditEvent.category == category.upper())
    if action is not None:
        query = query.filter(AuditEvent.action == action.upper())
    if actor_id is not None:
        query = query.filter(AuditEvent.actor_id == actor_id)
    if subject_id is not None:
        query = query.filter(AuditEvent.subject_id == subject_id)
    if from_date is not None:
        query = query.filter(AuditEvent.created_at >= datetime.combine(from_date, time.min))
    if to_date is not None:
        query = query.filter(AuditEvent.created_at < datetime.combine(to_date + timedelta(days=1), time.min))

    total = query.count()
    events = query.order_by(AuditEvent.created_at.desc(), AuditEvent.id.desc()).offset(offset).limit(limit).all()
    return AuditEventList(items=events, total=total, limit=limit, offset=offset)


def _can_view_salary(current_user: User, db: Session, employee_id: int) -> bool:
    if current_user.has_role("HR", "SYSTEM_ADMIN"):
        return True
    employee = db.query(User).filter(User.id == employee_id).first()
    return employee is not None and employee.has_role("HR") and not employee.has_role("SYSTEM_ADMIN") and manages_employee(db, current_user, employee)


def _can_view_career(current_user: User, db: Session, employee_id: int) -> bool | None:
    """Return True if allowed, False if not, None if employee not found."""
    # Check if employee exists first
    employee = db.query(User).filter(User.id == employee_id).first()
    if employee is None:
        return None
    require_employee_visibility(current_user, employee)

    if current_user.has_role("HR", "SYSTEM_ADMIN"):
        return True
    if current_user.has_role("EMPLOYEE") and current_user.id == employee_id:
        return True
    if current_user.has_role("DEPARTMENT_MANAGER"):
        # Only allow if the manager's department matches and
        # the manager is actually assigned as department.manager_id
        emp_dept = employee.department_id
        mgr_dept = current_user.department_id
        if emp_dept is not None and emp_dept == mgr_dept:
            # Stricter check: verify current_user is the actual manager of that department
            department = db.query(Department).filter(Department.id == emp_dept).first()
            if department is not None and department.manager_id == current_user.id:
                return True
    return False


@router.get(
    "/salary/{employee_id}",
    response_model=SalaryHistoryList,
    summary="Get salary history for an employee",
)
def get_salary_history(
    employee_id: int,
    db: Session = Depends(get_db),
    current_user: User = Depends(get_current_user),
):
    if not _can_view_salary(current_user, db, employee_id):
        raise HTTPException(
            status_code=status.HTTP_403_FORBIDDEN,
            detail="Bu çalışanın maaş geçmişini görüntüleme yetkiniz yok",
        )

    # Check if employee exists
    employee = db.query(User).filter(User.id == employee_id).first()
    if employee is None:
        raise HTTPException(status_code=404, detail="Çalışan bulunamadı")
    require_employee_visibility(current_user, employee)

    records = (
        db.query(SalaryHistory)
        .filter(SalaryHistory.employee_id == employee_id)
        .order_by(SalaryHistory.effective_date.desc(), SalaryHistory.id.desc())
        .all()
    )

    current_salary = salaries.amount_on(db, employee, salaries.today())
    return SalaryHistoryList(items=records, total=len(records), current_salary=current_salary)


@router.get(
    "/career/{employee_id}",
    response_model=CareerHistoryList,
    summary="Get career history for an employee",
)
def get_career_history(
    employee_id: int,
    db: Session = Depends(get_db),
    current_user: User = Depends(get_current_user),
):
    result = _can_view_career(current_user, db, employee_id)
    if result is None:
        raise HTTPException(status_code=404, detail="Çalışan bulunamadı")
    if not result:
        raise HTTPException(
            status_code=status.HTTP_403_FORBIDDEN,
            detail="Kariyer geçmişine erişim yetkiniz yok",
        )

    records = (
        db.query(CareerHistory)
        .filter(CareerHistory.employee_id == employee_id)
        .order_by(CareerHistory.effective_date.desc(), CareerHistory.id.desc())
        .all()
    )

    return CareerHistoryList(items=records, total=len(records))
