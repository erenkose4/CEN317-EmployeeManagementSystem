from datetime import date
from fastapi import APIRouter, Depends, HTTPException, status
from sqlalchemy import text
from sqlalchemy.orm import Session

from app.deps import get_current_user, get_db
from app.models.department import Department
from app.models.history import SalaryHistory, CareerHistory
from app.models.user import User
from app.schemas.history import (
    SalaryHistoryItem,
    SalaryHistoryList,
    CareerHistoryItem,
    CareerHistoryList,
)

router = APIRouter(prefix="/history", tags=["history"])


def _can_view_salary(current_user: User, db: Session, employee_id: int) -> bool:
    if current_user.has_role("HR", "SYSTEM_ADMIN"):
        return True
    return False


def _can_view_career(current_user: User, db: Session, employee_id: int) -> bool | None:
    """Return True if allowed, False if not, None if employee not found."""
    # Check if employee exists first
    employee = db.query(User).filter(User.id == employee_id).first()
    if employee is None:
        return None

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
            detail="Maaş geçmişine HR/SYSTEM_ADMIN yetkisi gereklidir",
        )

    # Check if employee exists
    employee = db.query(User).filter(User.id == employee_id).first()
    if employee is None:
        raise HTTPException(status_code=404, detail="Çalışan bulunamadı")

    records = (
        db.query(SalaryHistory)
        .filter(SalaryHistory.employee_id == employee_id)
        .order_by(SalaryHistory.effective_date.desc())
        .all()
    )

    return SalaryHistoryList(items=records, total=len(records))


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