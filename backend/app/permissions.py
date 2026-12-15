"""Business permissions shared by employee and salary endpoints."""

from fastapi import HTTPException
from sqlalchemy.orm import Session

from app.models.department import Department
from app.models.user import User


def require_employee_visibility(actor: User, employee: User) -> None:
    if employee.has_role("SYSTEM_ADMIN") and not actor.has_role("SYSTEM_ADMIN"):
        raise HTTPException(status_code=403, detail="Bu personel kaydına erişim yetkiniz yok")


def manages_own_department(db: Session, actor: User) -> bool:
    return actor.has_role("DEPARTMENT_MANAGER") and db.query(Department.id).filter(
        Department.id == actor.department_id,
        Department.manager_id == actor.id,
    ).first() is not None


def manages_employee(db: Session, actor: User, employee: User) -> bool:
    return actor.department_id == employee.department_id and manages_own_department(db, actor)


def can_edit_salary(db: Session, actor: User, employee: User) -> bool:
    if employee.has_role("SYSTEM_ADMIN") or actor.id == employee.id:
        return False
    if actor.has_role("SYSTEM_ADMIN"):
        return True
    if employee.has_role("HR"):
        return manages_employee(db, actor, employee)
    return actor.has_role("HR")


def require_salary_editor(db: Session, actor: User, employee: User) -> None:
    if not can_edit_salary(db, actor, employee):
        raise HTTPException(
            status_code=403,
            detail="Maaş değişikliği yetkiniz yok. İK maaşını yalnızca admin veya kendi departmanının yöneticisi değiştirebilir; kendi maaşınız değiştirilemez.",
        )


def require_non_admin(employee: User, operation: str) -> None:
    if employee.has_role("SYSTEM_ADMIN"):
        raise HTTPException(status_code=403, detail=f"Sistem admini için {operation} yapılamaz")
