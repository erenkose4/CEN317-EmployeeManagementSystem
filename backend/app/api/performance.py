from datetime import date, datetime
from zoneinfo import ZoneInfo

from fastapi import APIRouter, Depends, HTTPException, status
from sqlalchemy.exc import IntegrityError
from sqlalchemy.orm import Session, joinedload
from sqlalchemy.orm.exc import StaleDataError

from app.audit import record_audit_event
from app.deps import get_current_user, get_db, require_hr_or_admin
from app.models.department import Department
from app.models.performance import PerformanceRecord, ReviewCycle
from app.models.user import User
from app.models.role import Role
from app.permissions import require_employee_visibility, require_non_admin
from app.schemas.performance import (
    PerformanceCreate,
    PerformanceRecordOut,
    PerformanceUpdate,
    ReviewCycleCreate,
    ReviewCycleDeadlineUpdate,
    ReviewCycleOut,
)

router = APIRouter(prefix="/performance", tags=["performance"])


def _local_date() -> date:
    return datetime.now(ZoneInfo("Europe/Istanbul")).date()


def _can_review_department(user: User, department_id: int, db: Session) -> bool:
    if user.has_role("HR", "SYSTEM_ADMIN"):
        return True
    if not user.has_role("DEPARTMENT_MANAGER"):
        return False
    return (
        db.query(Department.id)
        .filter(
            Department.id == department_id,
            Department.manager_id == user.id,
        )
        .first()
        is not None
    )


def _require_review_access(user: User, department_id: int, db: Session) -> None:
    if not _can_review_department(user, department_id, db):
        raise HTTPException(
            status_code=403,
            detail="Yalnızca yönettiğiniz departmanın değerlendirmelerini yapabilirsiniz",
        )


def _require_open_cycle(db: Session, period_year: int, period_type: str) -> ReviewCycle:
    cycle = (
        db.query(ReviewCycle)
        .filter(
            ReviewCycle.period_year == period_year,
            ReviewCycle.period_type == period_type,
        )
        .first()
    )
    if cycle is None or cycle.status != "OPEN" or cycle.due_date < _local_date():
        raise HTTPException(
            status_code=409,
            detail="Değerlendirme dönemi açık değil veya son tarihi geçmiş",
        )
    return cycle


def _require_view_access(user: User, employee: User, department_id: int, db: Session) -> None:
    require_employee_visibility(user, employee)
    if user.id == employee.id or _can_review_department(user, department_id, db):
        return
    raise HTTPException(
        status_code=403,
        detail="Bu performans kaydını görüntüleme yetkiniz yok",
    )


def _to_out(record: PerformanceRecord) -> PerformanceRecordOut:
    return PerformanceRecordOut(
        id=record.id,
        employee_id=record.employee_id,
        employee_name=record.employee.full_name,
        reviewer_id=record.reviewer_id,
        period_year=record.period_year,
        period_type=record.period_type,
        quality_score=record.quality_score,
        productivity_score=record.productivity_score,
        teamwork_score=record.teamwork_score,
        communication_score=record.communication_score,
        initiative_score=record.initiative_score,
        comments=record.comments,
        goals=record.goals,
        review_status=record.review_status,
        department_id=record.department_id,
        created_at=record.created_at,
        updated_at=record.updated_at,
        version=record.version,
    )


def _get_record(db: Session, record_id: int) -> PerformanceRecord:
    record = (
        db.query(PerformanceRecord)
        .options(joinedload(PerformanceRecord.employee))
        .filter(PerformanceRecord.id == record_id)
        .first()
    )
    if record is None:
        raise HTTPException(status_code=404, detail="Performans kaydı bulunamadı")
    return record


def _require_record_editor(
    record: PerformanceRecord,
    user: User,
    db: Session,
) -> None:
    require_non_admin(record.employee, "performans değerlendirmesi")
    if user.id != record.reviewer_id and not user.has_role("HR", "SYSTEM_ADMIN"):
        raise HTTPException(
            status_code=403,
            detail="Yalnızca değerlendirmeyi oluşturan yönetici veya İK/Admin düzenleyebilir",
        )
    _require_review_access(user, record.department_id, db)


def _commit_record(
    db: Session,
    *,
    actor_id: int,
    action: str,
    subject_id: int,
) -> None:
    record_audit_event(
        db,
        actor_id=actor_id,
        category="PERFORMANCE",
        action=action,
        subject_id=subject_id,
        description=f"Performans değerlendirmesi {action.lower().replace('_', ' ')}",
    )
    db.commit()


@router.get("/cycles", response_model=list[ReviewCycleOut])
def list_review_cycles(
    db: Session = Depends(get_db),
    current_user: User = Depends(get_current_user),
):
    return (
        db.query(ReviewCycle)
        .order_by(ReviewCycle.period_year.desc(), ReviewCycle.period_type)
        .all()
    )


@router.post(
    "/cycles",
    response_model=ReviewCycleOut,
    status_code=status.HTTP_201_CREATED,
)
def create_review_cycle(
    body: ReviewCycleCreate,
    db: Session = Depends(get_db),
    current_user: User = Depends(require_hr_or_admin),
):
    if body.due_date < _local_date():
        raise HTTPException(status_code=422, detail="Son tarih geçmiş bir gün olamaz")
    cycle = ReviewCycle(
        period_year=body.period_year,
        period_type=body.period_type,
        due_date=body.due_date,
        actor_id=current_user.id,
    )
    db.add(cycle)
    try:
        db.flush()
        record_audit_event(
            db,
            actor_id=current_user.id,
            category="PERFORMANCE",
            action="CYCLE_CREATED",
            subject_id=cycle.id,
            description="Performans dönemi oluşturuldu",
        )
        db.commit()
    except IntegrityError as exc:
        db.rollback()
        raise HTTPException(
            status_code=409,
            detail="Bu performans dönemi zaten mevcut veya veritabanı kurallarıyla çakışıyor",
        ) from exc
    db.refresh(cycle)
    return cycle


@router.patch("/cycles/{cycle_id}", response_model=ReviewCycleOut)
def extend_review_cycle(
    cycle_id: int,
    body: ReviewCycleDeadlineUpdate,
    db: Session = Depends(get_db),
    current_user: User = Depends(require_hr_or_admin),
):
    cycle = db.query(ReviewCycle).filter(ReviewCycle.id == cycle_id).with_for_update().first()
    if cycle is None:
        raise HTTPException(status_code=404, detail="Performans dönemi bulunamadı")
    if cycle.status != "OPEN":
        raise HTTPException(status_code=409, detail="Kapalı dönemin son tarihi uzatılamaz")
    if body.due_date < _local_date() or body.due_date <= cycle.due_date:
        raise HTTPException(
            status_code=422,
            detail="Yeni son tarih mevcut son tarihten sonra ve bugün ya da ileride olmalıdır",
        )

    previous_due_date = cycle.due_date
    cycle.due_date = body.due_date
    record_audit_event(
        db,
        actor_id=current_user.id,
        category="PERFORMANCE",
        action="CYCLE_DEADLINE_EXTENDED",
        subject_id=cycle.id,
        description=f"Performans dönemi son tarihi {previous_due_date} tarihinden {cycle.due_date} tarihine uzatıldı",
    )
    db.commit()
    db.refresh(cycle)
    return cycle


@router.post("/cycles/{cycle_id}/close", response_model=ReviewCycleOut)
def close_review_cycle(
    cycle_id: int,
    db: Session = Depends(get_db),
    current_user: User = Depends(require_hr_or_admin),
):
    cycle = db.query(ReviewCycle).filter(ReviewCycle.id == cycle_id).with_for_update().first()
    if cycle is None:
        raise HTTPException(status_code=404, detail="Performans dönemi bulunamadı")
    if cycle.status != "OPEN":
        raise HTTPException(status_code=409, detail="Performans dönemi zaten kapalı")
    if (
        db.query(PerformanceRecord.id)
        .filter(
            PerformanceRecord.period_year == cycle.period_year,
            PerformanceRecord.period_type == cycle.period_type,
            PerformanceRecord.review_status == "DRAFT",
            PerformanceRecord.employee.has(~User.roles.any(Role.name == "SYSTEM_ADMIN")),
        )
        .first()
        is not None
    ):
        raise HTTPException(
            status_code=409,
            detail="Taslak değerlendirmeler yayımlanmadan dönem kapatılamaz",
        )
    cycle.status = "CLOSED"
    try:
        db.flush()
        record_audit_event(
            db,
            actor_id=current_user.id,
            category="PERFORMANCE",
            action="CYCLE_CLOSED",
            subject_id=cycle.id,
            description="Performans dönemi kapatıldı",
        )
        db.commit()
    except IntegrityError as exc:
        db.rollback()
        raise HTTPException(
            status_code=409,
            detail="Dönem kapatılamadı; taslak değerlendirmeleri kontrol edin",
        ) from exc
    db.refresh(cycle)
    return cycle


@router.get(
    "/employees/{employee_id}",
    response_model=list[PerformanceRecordOut],
)
def employee_performance_history(
    employee_id: int,
    db: Session = Depends(get_db),
    current_user: User = Depends(get_current_user),
):
    employee = db.query(User).filter(User.id == employee_id).first()
    if employee is None:
        raise HTTPException(status_code=404, detail="Çalışan bulunamadı")
    _require_view_access(current_user, employee, employee.department_id, db)

    query = (
        db.query(PerformanceRecord)
        .options(joinedload(PerformanceRecord.employee))
        .filter(PerformanceRecord.employee_id == employee_id)
    )
    if current_user.id == employee_id and not current_user.has_role("HR", "SYSTEM_ADMIN"):
        query = query.filter(PerformanceRecord.review_status == "PUBLISHED")
    records = query.order_by(
        PerformanceRecord.period_year.desc(),
        PerformanceRecord.period_type,
        PerformanceRecord.id.desc(),
    ).all()
    return [_to_out(record) for record in records]


@router.get("/records/{record_id}", response_model=PerformanceRecordOut)
def get_performance_record(
    record_id: int,
    db: Session = Depends(get_db),
    current_user: User = Depends(get_current_user),
):
    record = _get_record(db, record_id)
    _require_view_access(current_user, record.employee, record.department_id, db)
    if (
        record.review_status == "DRAFT"
        and current_user.id == record.employee_id
        and not current_user.has_role("HR", "SYSTEM_ADMIN")
    ):
        raise HTTPException(status_code=404, detail="Performans kaydı bulunamadı")
    return _to_out(record)


@router.post(
    "",
    response_model=PerformanceRecordOut,
    status_code=status.HTTP_201_CREATED,
)
def create_performance_draft(
    body: PerformanceCreate,
    db: Session = Depends(get_db),
    current_user: User = Depends(get_current_user),
):
    employee = db.query(User).filter(User.id == body.employee_id).first()
    if employee is None or not employee.is_active:
        raise HTTPException(status_code=404, detail="Etkin çalışan bulunamadı")
    require_non_admin(employee, "performans değerlendirmesi")
    if employee.id == current_user.id:
        raise HTTPException(status_code=403, detail="Kendi performansınızı değerlendiremezsiniz")
    _require_review_access(current_user, employee.department_id, db)

    _require_open_cycle(db, body.period_year, body.period_type)

    record = PerformanceRecord(
        employee_id=employee.id,
        reviewer_id=current_user.id,
        department_id=employee.department_id,
        period_year=body.period_year,
        period_type=body.period_type,
        quality_score=body.quality_score,
        productivity_score=body.productivity_score,
        teamwork_score=body.teamwork_score,
        communication_score=body.communication_score,
        initiative_score=body.initiative_score,
        comments=body.comments,
        goals=body.goals,
        review_status="DRAFT",
    )
    db.add(record)
    try:
        db.flush()
        _commit_record(
            db,
            actor_id=current_user.id,
            action="DRAFT_CREATED",
            subject_id=record.id,
        )
    except IntegrityError as exc:
        db.rollback()
        raise HTTPException(
            status_code=409,
            detail="Bu çalışan için dönem değerlendirmesi zaten var veya dönem kurallarıyla çakışıyor",
        ) from exc
    db.refresh(record)
    return _to_out(record)


@router.patch("/records/{record_id}", response_model=PerformanceRecordOut)
def update_performance_draft(
    record_id: int,
    body: PerformanceUpdate,
    db: Session = Depends(get_db),
    current_user: User = Depends(get_current_user),
):
    record = _get_record(db, record_id)
    _require_record_editor(record, current_user, db)
    if record.review_status != "DRAFT":
        raise HTTPException(status_code=409, detail="Yayımlanmış değerlendirme değiştirilemez")
    _require_open_cycle(db, record.period_year, record.period_type)

    updates = body.model_dump(exclude={"expected_version"}, exclude_unset=True)
    if not updates:
        raise HTTPException(status_code=422, detail="En az bir değerlendirme alanı gönderilmelidir")
    for field in (
        "quality_score",
        "productivity_score",
        "teamwork_score",
        "communication_score",
        "initiative_score",
        "goals",
    ):
        if field in updates and updates[field] is None:
            raise HTTPException(status_code=422, detail=f"{field} alanı null olamaz")
    if record.version != body.expected_version:
        raise HTTPException(
            status_code=409,
            detail="Değerlendirme değişmiş; güncel kaydı yeniden yükleyin",
        )
    for field, value in updates.items():
        setattr(record, field, value)
    try:
        db.flush()
        _commit_record(
            db,
            actor_id=current_user.id,
            action="DRAFT_UPDATED",
            subject_id=record.id,
        )
    except StaleDataError as exc:
        db.rollback()
        raise HTTPException(
            status_code=409,
            detail="Değerlendirme eşzamanlı olarak değiştirildi; güncel kaydı yeniden yükleyin",
        ) from exc
    except IntegrityError as exc:
        db.rollback()
        raise HTTPException(
            status_code=409,
            detail="Değerlendirme dönemi kapalı veya kayıt veritabanı kurallarıyla çakışıyor",
        ) from exc
    db.refresh(record)
    return _to_out(record)


@router.post("/records/{record_id}/publish", response_model=PerformanceRecordOut)
def publish_performance_record(
    record_id: int,
    db: Session = Depends(get_db),
    current_user: User = Depends(get_current_user),
):
    record = _get_record(db, record_id)
    _require_record_editor(record, current_user, db)
    if record.review_status != "DRAFT":
        raise HTTPException(status_code=409, detail="Değerlendirme zaten yayımlanmış")
    _require_open_cycle(db, record.period_year, record.period_type)
    record.review_status = "PUBLISHED"
    try:
        db.flush()
        _commit_record(
            db,
            actor_id=current_user.id,
            action="PUBLISHED",
            subject_id=record.id,
        )
    except StaleDataError as exc:
        db.rollback()
        raise HTTPException(
            status_code=409,
            detail="Değerlendirme eşzamanlı olarak değiştirildi; güncel kaydı yeniden yükleyin",
        ) from exc
    except IntegrityError as exc:
        db.rollback()
        raise HTTPException(
            status_code=409,
            detail="Değerlendirme dönemi kapalı veya yayımlama veritabanı kurallarıyla çakışıyor",
        ) from exc
    db.refresh(record)
    return _to_out(record)
