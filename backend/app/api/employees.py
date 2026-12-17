from fastapi import APIRouter, Depends, HTTPException, status
from sqlalchemy import func, text
from sqlalchemy.exc import IntegrityError
from sqlalchemy.orm.exc import StaleDataError

from sqlalchemy.orm import Session, joinedload

from app import salaries
from app.audit import record_audit_event
from app.core.security import hash_password
from app.deps import (
    get_current_user,
    get_db,
    require_admin,
    require_hr,
    require_hr_or_admin,
    require_manager,
)
from app.models.department import Department
from app.models.history import SalaryHistory
from app.models.role import Role
from app.models.user import User
from app.permissions import (
    manages_employee,
    manages_own_department,
    require_employee_visibility,
    require_salary_editor,
)
from app.ledger import set_ledger_operation
from app.schemas.employee import EmployeeCreate, EmployeeUpdate
from app.schemas.user import UserOut

router = APIRouter(prefix="/employees", tags=["employees"])


def load_roles(db: Session, role_names: set[str]) -> list[Role]:
    role_names.add("EMPLOYEE")
    roles = db.query(Role).filter(Role.name.in_(role_names)).all()
    if {role.name for role in roles} != role_names:
        raise HTTPException(status_code=400, detail="Geçersiz rol")
    return roles


def validate_department(db: Session, department_id: int) -> Department:
    department = db.query(Department).filter(Department.id == department_id).first()
    if department is None:
        raise HTTPException(status_code=400, detail="Geçersiz departman")
    return department


def assign_vacant_department_manager(db: Session, employee: User, actor: User) -> None:
    """Make an active manager-role employee the manager of their department if it has none.

    The role only makes someone eligible; team access follows the department assignment.
    An existing manager is never replaced here; that stays a decision in department management.
    """
    if not employee.is_active or not employee.has_role("DEPARTMENT_MANAGER"):
        return
    if db.query(Department.id).filter(Department.manager_id == employee.id).first():
        return
    department = (
        db.query(Department)
        .filter(Department.id == employee.department_id)
        .populate_existing()
        .with_for_update()
        .first()
    )
    if department is None or department.manager_id is not None:
        return
    department.manager_id = employee.id
    db.flush()
    record_audit_event(
        db,
        actor_id=actor.id,
        category="DEPARTMENT",
        action="UPDATED",
        subject_id=department.id,
        description="Departman yöneticisi otomatik atandı",
    )


@router.get("/", response_model=list[UserOut])
def list_employees(
    db: Session = Depends(get_db),
    current_user: User = Depends(require_hr_or_admin),
):
    query = (
        db.query(User)
        .options(joinedload(User.roles), joinedload(User.department))
        .filter(User.status == "ACTIVE")
    )
    if not current_user.has_role("SYSTEM_ADMIN"):
        query = query.filter(~User.roles.any(Role.name == "SYSTEM_ADMIN"))
    return query.order_by(User.id).all()


@router.get("/department", response_model=list[UserOut])
def list_managed_department_employees(
    db: Session = Depends(get_db),
    current_user: User = Depends(get_current_user),
):
    if current_user.has_role("SYSTEM_ADMIN"):
        return list_employees(db, current_user)
    if not current_user.has_role("DEPARTMENT_MANAGER") or current_user.has_role("HR"):
        raise HTTPException(status_code=403, detail="Bu uç yalnızca departman yöneticileri içindir")
    if not manages_own_department(db, current_user):
        raise HTTPException(status_code=403, detail="Bu departmanın yöneticisi değilsiniz")
    return (
        db.query(User)
        .options(joinedload(User.roles), joinedload(User.department))
        .filter(
            User.department_id == current_user.department_id,
            User.status == "ACTIVE",
            ~User.roles.any(Role.name == "SYSTEM_ADMIN"),
        )
        .order_by(User.id)
        .all()
    )


@router.get("/{employee_id}", response_model=UserOut)
def get_employee(
    employee_id: int,
    db: Session = Depends(get_db),
    current_user: User = Depends(get_current_user),
):
    employee = (
        db.query(User)
        .options(joinedload(User.roles), joinedload(User.department))
        .filter(User.id == employee_id)
        .first()
    )
    if employee is None:
        raise HTTPException(status_code=404, detail="Çalışan bulunamadı")
    require_employee_visibility(current_user, employee)
    if current_user.id == employee.id or current_user.has_role("HR", "SYSTEM_ADMIN"):
        return employee
    if not manages_employee(db, current_user, employee):
        raise HTTPException(status_code=403, detail="Bu personel kaydına erişim yetkiniz yok")
    return employee


@router.post("/", response_model=UserOut, status_code=status.HTTP_201_CREATED)
def create_employee(
    employee_data: EmployeeCreate,
    db: Session = Depends(get_db),
    current_user: User = Depends(require_hr),
):
    email = str(employee_data.email)
    if db.query(User.id).filter(func.lower(User.email) == email.lower()).first():
        raise HTTPException(status_code=409, detail="Bu e-posta adresi zaten kayıtlı")
    validate_department(db, employee_data.department_id)

    requested_roles = set(employee_data.role_names)
    if requested_roles - {"EMPLOYEE"} and not current_user.has_role("SYSTEM_ADMIN"):
        raise HTTPException(
            status_code=403,
            detail="Ek roller yalnızca Sistem Admini tarafından atanabilir",
        )
    roles = load_roles(db, requested_roles)
    employee = User(
        employee_number=employee_data.employee_number,
        email=email,
        password_hash=hash_password(employee_data.password),
        first_name=employee_data.first_name,
        last_name=employee_data.last_name,
        job_title=employee_data.job_title,
        department_id=employee_data.department_id,
        hire_date=employee_data.hire_date,
        salary=employee_data.salary,
        annual_leave_balance=employee_data.annual_leave_balance,
        phone=employee_data.phone,
        bio=employee_data.bio,
        roles=roles,
    )
    db.add(employee)
    try:
        db.flush()
        if not employee.has_role("SYSTEM_ADMIN"):
            db.add(
                SalaryHistory(
                    employee_id=employee.id,
                    amount=employee.salary,
                    effective_date=employee.hire_date,
                    reason="İşe giriş ücreti",
                    actor_id=current_user.id,
                )
            )
        db.execute(
            text(
                "INSERT INTO career_history "
                "(employee_id, department_id, job_title, effective_date, reason, actor_id) "
                "VALUES (:employee_id, :department_id, :job_title, :effective_date, :reason, :actor_id)"
            ),
            {
                "employee_id": employee.id,
                "department_id": employee.department_id,
                "job_title": employee.job_title,
                "effective_date": employee.hire_date,
                "reason": "İşe giriş kaydı",
                "actor_id": current_user.id,
            },
        )
        record_audit_event(
            db,
            actor_id=current_user.id,
            category="EMPLOYEE",
            action="CREATED",
            subject_id=employee.id,
            description="Çalışan kaydı oluşturuldu",
        )
        assign_vacant_department_manager(db, employee, current_user)
        db.commit()
    except StaleDataError:
        db.rollback()
        raise HTTPException(
            status_code=409,
            detail="Departman bilgileri eşzamanlı olarak değiştirildi; tekrar deneyin",
        )
    except IntegrityError:
        db.rollback()
        raise HTTPException(
            status_code=409,
            detail="Çalışan kaydı veritabanı kurallarıyla çakışıyor",
        )
    db.refresh(employee)
    return employee


@router.patch("/{employee_id}", response_model=UserOut)
def update_employee(
    employee_id: int,
    employee_data: EmployeeUpdate,
    db: Session = Depends(get_db),
    current_user: User = Depends(require_manager),
):
    updates = employee_data.model_dump(exclude_unset=True)
    query = db.query(User).options(joinedload(User.roles)).filter(User.id == employee_id)
    # Serialize salary, role and department changes with leave submissions.
    query = query.populate_existing().with_for_update(of=User, key_share=True)
    employee = query.first()
    if employee is None:
        raise HTTPException(status_code=404, detail="Çalışan bulunamadı")
    require_employee_visibility(current_user, employee)

    if not current_user.has_role("HR", "SYSTEM_ADMIN"):
        require_salary_editor(db, current_user, employee)
        if set(updates) - {"expected_version", "salary", "salary_effective_date", "reason"}:
            raise HTTPException(status_code=403, detail="Yönetici yalnızca kendi departmanındaki İK maaşını değiştirebilir")
    next_roles = set(updates.get("role_names") or employee.role_names)
    was_department_manager_role = employee.has_role("DEPARTMENT_MANAGER")
    previous_department_id = employee.department_id
    was_admin = employee.has_role("SYSTEM_ADMIN")
    will_be_admin = "SYSTEM_ADMIN" in next_roles
    if will_be_admin and updates.get("salary") is not None:
        raise HTTPException(status_code=422, detail="Sistem adminine maaş tanımlanamaz")
    if was_admin and not will_be_admin:
        if not current_user.has_role("SYSTEM_ADMIN"):
            raise HTTPException(status_code=403, detail="Rol değiştirme yetkiniz yok")
        if updates.get("salary") is None or updates.get("salary_effective_date") not in (None, salaries.today()):
            raise HTTPException(status_code=422, detail="Admin rolü kaldırılırken bugün geçerli bir çalışan maaşı girilmelidir")
    if will_be_admin and not was_admin:
        pending = db.execute(text(
            "SELECT 1 FROM leave_requests WHERE employee_id=:id AND ("
            "status IN ('DRAFT','PENDING_MANAGER_APPROVAL','PENDING_HR_APPROVAL') "
            "OR (status='APPROVED' AND end_date >= CURRENT_DATE)) "
            "UNION ALL SELECT 1 FROM performance_records WHERE employee_id=:id AND review_status='DRAFT' "
            "UNION ALL SELECT 1 FROM salary_history WHERE employee_id=:id AND effective_date > CURRENT_DATE LIMIT 1"
        ), {"id": employee.id}).first()
        if pending:
            raise HTTPException(status_code=409, detail="Admin rolü vermeden önce açık izin/değerlendirmeleri ve ileri tarihli maaş planlarını tamamlayın")
    expected_version = updates.pop("expected_version")
    if employee.version != expected_version:
        raise HTTPException(
            status_code=409,
            detail="Çalışan bilgileri değişmiş; güncel kaydı yeniden yükleyin",
        )
    reason = (updates.pop("reason", None) or "").strip()
    for field in ("email", "password", "first_name", "last_name", "job_title", "salary"):
        if field in updates and updates[field] is None:
            raise HTTPException(status_code=422, detail=f"{field} alanı null olamaz")
    if "department_id" in updates and updates["department_id"] is None:
        raise HTTPException(status_code=422, detail="department_id alanı null olamaz")
    for field in ("phone", "bio", "role_names"):
        if field in updates and updates[field] is None:
            raise HTTPException(status_code=422, detail=f"{field} alanı null olamaz")
    changes_career = any(
        field in updates and getattr(employee, field) != updates[field]
        for field in ("department_id", "job_title")
    )
    if changes_career and not reason:
        raise HTTPException(
            status_code=422,
            detail="Departman veya pozisyon değişikliği için reason zorunludur",
        )

    salary = updates.pop("salary", None)
    salary_effective_date = updates.pop("salary_effective_date", None)
    if salary_effective_date is not None and salary is None:
        raise HTTPException(status_code=422, detail="Geçerlilik tarihi için maaş tutarı zorunludur")
    salary_change = None
    if salary is not None:
        # A role change away from admin must supply the new employee salary.
        if not (was_admin and not will_be_admin and current_user.has_role("SYSTEM_ADMIN")):
            require_salary_editor(db, current_user, employee)
        effective_date = salary_effective_date or salaries.today()
        if effective_date < employee.hire_date:
            raise HTTPException(status_code=422, detail="Maaşın geçerlilik tarihi işe girişten önce olamaz")
        if salary != salaries.amount_on(db, employee, effective_date):
            if not reason:
                raise HTTPException(status_code=422, detail="Maaş değişikliği için gerekçe zorunludur")
            salary_change = SalaryHistory(
                employee_id=employee.id,
                amount=salary,
                effective_date=effective_date,
                reason=reason,
                actor_id=current_user.id,
            )

    if "email" in updates:
        email = str(updates["email"])
        existing = (
            db.query(User.id)
            .filter(func.lower(User.email) == email.lower(), User.id != employee_id)
            .first()
        )
        if existing:
            raise HTTPException(status_code=409, detail="Bu e-posta adresi zaten kayıtlı")
        updates["email"] = email

    if "department_id" in updates and updates["department_id"] is not None:
        validate_department(db, updates["department_id"])
        if updates["department_id"] != employee.department_id:
            pending_leave = db.execute(
                text(
                    "SELECT 1 FROM leave_requests "
                    "WHERE employee_id = :employee_id AND ("
                    "status IN ('PENDING_MANAGER_APPROVAL', 'PENDING_HR_APPROVAL') "
                    "OR (status = 'APPROVED' AND end_date >= CURRENT_DATE)) "
                    "LIMIT 1"
                ),
                {"employee_id": employee.id},
            ).first()
            if pending_leave:
                raise HTTPException(
                    status_code=409,
                    detail="Bekleyen veya gelecekte onaylanmış izin varken departman değiştirilemez",
                )
    if "role_names" in updates and updates["role_names"] is not None:
        requested_roles = set(updates["role_names"])
        if not current_user.has_role("SYSTEM_ADMIN"):
            raise HTTPException(
                status_code=403,
                detail="Roller yalnızca Sistem Admini tarafından değiştirilebilir",
            )
        employee.roles = load_roles(db, set(updates.pop("role_names")))
        employee.auth_version += 1
    if "password" in updates:
        if not current_user.has_role("SYSTEM_ADMIN"):
            raise HTTPException(
                status_code=403,
                detail="Parola yalnızca Sistem Admini tarafından yenilenebilir",
            )
        employee.password_hash = hash_password(updates.pop("password"))
        employee.auth_version += 1

    if will_be_admin:
        employee.salary = None
        if not was_admin:
            set_ledger_operation(db, current_user.id, "ADMIN_ROLE_ASSIGNED")
            employee.annual_leave_balance = 0
    elif was_admin:
        employee.salary = salary

    for field, value in updates.items():
        setattr(employee, field, value)
    try:
        if salary_change is not None:
            # Changes to salary history also invalidate stale employee edits.
            employee.version += 1
        db.flush()
        if salary_change is not None:
            db.add(salary_change)
        if changes_career:
            db.execute(
                text(
                    "INSERT INTO career_history "
                    "(employee_id, department_id, job_title, effective_date, reason, actor_id) "
                    "VALUES (:employee_id, :department_id, :job_title, CURRENT_DATE, :reason, :actor_id)"
                ),
                {
                    "employee_id": employee.id,
                    "department_id": employee.department_id,
                    "job_title": employee.job_title,
                    "reason": reason,
                    "actor_id": current_user.id,
                },
            )
        record_audit_event(
            db,
            actor_id=current_user.id,
            category="EMPLOYEE",
            action="UPDATED",
            subject_id=employee.id,
            description="Maaş değişikliği kaydedildi" if salary_change is not None else "Çalışan kaydı güncellendi",
        )
        # Only a newly granted manager role or a department move fills a vacant manager seat.
        if not was_department_manager_role or employee.department_id != previous_department_id:
            assign_vacant_department_manager(db, employee, current_user)
        db.commit()
    except StaleDataError:
        db.rollback()
        raise HTTPException(
            status_code=409,
            detail="Çalışan bilgileri eşzamanlı olarak değiştirildi; güncel kaydı yeniden yükleyin",
        )
    except IntegrityError:
        db.rollback()
        raise HTTPException(
            status_code=409,
            detail="Çalışan güncellemesi veritabanı kurallarıyla çakışıyor",
        )
    db.refresh(employee)
    return employee


@router.delete("/{employee_id}", status_code=status.HTTP_204_NO_CONTENT)
def deactivate_employee(
    employee_id: int,
    db: Session = Depends(get_db),
    current_user: User = Depends(require_admin),
):
    employee = db.query(User).filter(User.id == employee_id).first()
    if employee is None:
        raise HTTPException(status_code=404, detail="Çalışan bulunamadı")
    employee.status = "SUSPENDED"
    employee.auth_version += 1
    try:
        record_audit_event(
            db,
            actor_id=current_user.id,
            category="EMPLOYEE",
            action="SUSPENDED",
            subject_id=employee.id,
            description="Çalışan hesabı askıya alındı",
        )
        db.commit()
    except StaleDataError:
        db.rollback()
        raise HTTPException(
            status_code=409,
            detail="Çalışan bilgileri eşzamanlı olarak değiştirildi",
        )
    except IntegrityError:
        db.rollback()
        raise HTTPException(
            status_code=409,
            detail="Çalışan, veritabanı bütünlük kuralları nedeniyle askıya alınamadı",
        )
