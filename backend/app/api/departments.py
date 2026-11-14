from fastapi import APIRouter, Depends, HTTPException, status
from sqlalchemy.exc import IntegrityError
from sqlalchemy.orm import Session
from sqlalchemy.orm.exc import StaleDataError

from app.audit import record_audit_event
from app.deps import get_current_user, get_db, require_hr
from app.models.department import Department
from app.models.user import User
from app.schemas.department import DepartmentCreate, DepartmentUpdate
from app.schemas.user import DepartmentOut, DepartmentRef

router = APIRouter(prefix="/departments", tags=["departments"])


def validate_manager(
    db: Session,
    manager_id: int | None,
    department_id: int | None = None,
) -> None:
    if manager_id is None:
        return
    manager = db.query(User).filter(User.id == manager_id).first()
    if manager is None or not manager.is_active:
        raise HTTPException(status_code=400, detail="Yönetici etkin bir çalışan olmalıdır")
    if not manager.has_role("DEPARTMENT_MANAGER"):
        raise HTTPException(
            status_code=400,
            detail="Çalışana Departman Yöneticisi rolü atanmalıdır",
        )
    if department_id is not None and manager.department_id != department_id:
        raise HTTPException(
            status_code=400,
            detail="Yönetici ilgili departmanda çalışmalıdır",
        )


def check_department_access(department: Department, current_user: User) -> None:
    if (
        current_user.has_role("DEPARTMENT_MANAGER")
        and not current_user.has_role("HR", "SYSTEM_ADMIN")
        and department.manager_id != current_user.id
    ):
        raise HTTPException(
            status_code=403,
            detail="Yalnızca yönettiğiniz departmanın ayrıntılarını görüntüleyebilirsiniz",
        )
    if (
        current_user.has_role("EMPLOYEE")
        and not current_user.has_role("HR", "SYSTEM_ADMIN", "DEPARTMENT_MANAGER")
        and department.id != current_user.department_id
    ):
        raise HTTPException(
            status_code=403,
            detail="Yalnızca kendi departmanınızın ayrıntılarını görüntüleyebilirsiniz",
        )


@router.get("/", response_model=list[DepartmentRef])
def list_departments(
    db: Session = Depends(get_db),
    current_user: User = Depends(get_current_user),
):
    return (
        db.query(Department.id, Department.code, Department.name)
        .order_by(Department.name)
        .all()
    )


@router.get("/{department_id}", response_model=DepartmentOut)
def get_department(
    department_id: int,
    db: Session = Depends(get_db),
    current_user: User = Depends(get_current_user),
):
    department = db.query(Department).filter(Department.id == department_id).first()
    if department is None:
        raise HTTPException(status_code=404, detail="Departman bulunamadı")
    check_department_access(department, current_user)
    return department


@router.post("/", response_model=DepartmentOut, status_code=status.HTTP_201_CREATED)
def create_department(
    department_data: DepartmentCreate,
    db: Session = Depends(get_db),
    current_user: User = Depends(require_hr),
):
    validate_manager(db, department_data.manager_id)
    department = Department(**department_data.model_dump())
    db.add(department)
    try:
        db.flush()
        record_audit_event(
            db,
            actor_id=current_user.id,
            category="DEPARTMENT",
            action="CREATED",
            subject_id=department.id,
            description="Departman kaydı oluşturuldu",
        )
        db.commit()
    except IntegrityError:
        db.rollback()
        raise HTTPException(
            status_code=409,
            detail="Departman bilgileri veritabanı kurallarıyla çakışıyor",
        )
    db.refresh(department)
    return department


@router.patch("/{department_id}", response_model=DepartmentOut)
def update_department(
    department_id: int,
    department_data: DepartmentUpdate,
    db: Session = Depends(get_db),
    current_user: User = Depends(require_hr),
):
    department = db.query(Department).filter(Department.id == department_id).first()
    if department is None:
        raise HTTPException(status_code=404, detail="Departman bulunamadı")

    updates = department_data.model_dump(exclude_unset=True)
    expected_version = updates.pop("expected_version")
    if department.version != expected_version:
        raise HTTPException(
            status_code=409,
            detail="Departman bilgileri değişmiş; güncel kaydı yeniden yükleyin",
        )
    for field in ("code", "name"):
        if field in updates and updates[field] is None:
            raise HTTPException(status_code=422, detail=f"{field} alanı null olamaz")
    if "manager_id" in updates:
        validate_manager(db, updates["manager_id"], department_id)

    for field, value in updates.items():
        setattr(department, field, value)
    try:
        record_audit_event(
            db,
            actor_id=current_user.id,
            category="DEPARTMENT",
            action="UPDATED",
            subject_id=department.id,
            description="Departman kaydı güncellendi",
        )
        db.commit()
    except StaleDataError:
        db.rollback()
        raise HTTPException(
            status_code=409,
            detail="Departman bilgileri eşzamanlı olarak değiştirildi",
        )
    except IntegrityError:
        db.rollback()
        raise HTTPException(
            status_code=409,
            detail="Departman güncellemesi veritabanı kurallarıyla çakışıyor",
        )
    db.refresh(department)
    return department
