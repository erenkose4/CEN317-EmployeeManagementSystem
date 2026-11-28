from datetime import date, datetime
from zoneinfo import ZoneInfo

from fastapi import APIRouter, Depends, HTTPException, status
from sqlalchemy import text
from sqlalchemy.exc import IntegrityError
from sqlalchemy.orm import Session, joinedload
from sqlalchemy.orm.exc import StaleDataError

from app.audit import record_audit_event
from app.deps import get_current_user, get_db, require_hr_or_admin
from app.models.department import Department
from app.models.history import SalaryHistory
from app.models.notification import Notification
from app.models.leave_request import LeaveRequest
from app.models.user import User
from app.ledger import set_ledger_operation
from app.schemas.leave import LeaveDecisionInput, LeaveDraftCreate, LeaveRequestOut

router = APIRouter()
OCCUPYING_STATUSES = (
    "PENDING_MANAGER_APPROVAL",
    "PENDING_HR_APPROVAL",
    "APPROVED",
)


def _local_date() -> date:
    return datetime.now(ZoneInfo("Europe/Istanbul")).date()


def _working_days(db: Session, start: date, end: date) -> int:
    holiday_rows = db.execute(
        text("SELECT day FROM company_holidays WHERE day BETWEEN :start AND :end"),
        {"start": start, "end": end},
    ).scalars()
    holidays = {
        date.fromisoformat(day) if isinstance(day, str) else day
        for day in holiday_rows
    }
    days = 0
    current = start
    while current <= end:
        if current.weekday() < 5 and current not in holidays:
            days += 1
        current = date.fromordinal(current.toordinal() + 1)
    return days


def _to_out(request: LeaveRequest) -> LeaveRequestOut:
    return LeaveRequestOut(
        id=request.id,
        employee_id=request.employee_id,
        leave_type=request.leave_type,
        start_date=request.start_date,
        end_date=request.end_date,
        total_days=request.total_days,
        reason=request.reason,
        status=request.status,
        submitted_at=request.submitted_at,
        manager_reviewer_id=request.manager_reviewer_id,
        manager_reviewed_at=request.manager_reviewed_at,
        manager_comment=request.manager_comment,
        hr_reviewer_id=request.hr_reviewer_id,
        hr_reviewed_at=request.hr_reviewed_at,
        hr_comment=request.hr_comment,
        version=request.version,
        employee_name=request.employee.full_name,
    )


def _load_request(db: Session, request_id: int) -> LeaveRequest:
    request = (
        db.query(LeaveRequest)
        .options(joinedload(LeaveRequest.employee))
        .filter(LeaveRequest.id == request_id)
        .first()
    )
    if request is None:
        raise HTTPException(status_code=404, detail="İzin talebi bulunamadı")
    return request


def _require_active(user: User) -> None:
    if not user.is_active:
        raise HTTPException(status_code=401, detail="Kullanıcı hesabı etkin değil")


def _serialize_after_commit(db: Session, request: LeaveRequest) -> LeaveRequestOut:
    try:
        db.flush()
        db.commit()
        db.refresh(request)
        return _to_out(request)
    except StaleDataError as exc:
        db.rollback()
        raise HTTPException(
            status_code=409,
            detail="İzin talebi veya bakiye eşzamanlı olarak değiştirildi; güncel kaydı yeniden yükleyin",
        ) from exc
    except IntegrityError as exc:
        db.rollback()
        if "ex_leave_requests_no_overlap" in str(exc.orig):
            raise HTTPException(
                status_code=409,
                detail="Bu tarih aralığı başka bir bekleyen veya onaylı izinle çakışıyor",
            ) from exc
        raise


def _record_change(db: Session, actor_id: int, request: LeaveRequest, action: str) -> None:
    record_audit_event(
        db,
        actor_id=actor_id,
        category="LEAVE",
        action=action,
        subject_id=request.id,
        description=f"İzin talebi {action.lower().replace('_', ' ')}",
    )


def _create_notification(
    db: Session,
    employee_id: int,
    title: str,
    body: str,
) -> None:
    """Create a notification for an employee. Added to db session; committed with transaction."""
    notification = Notification(
        employee_id=employee_id,
        title=title,
        body=body,
    )
    db.add(notification)


def _require_owner(actor: User, request: LeaveRequest) -> None:
    if actor.id != request.employee_id:
        raise HTTPException(status_code=403, detail="Yalnızca talep sahibi bu işlemi yapabilir")


def _manager_for(db: Session, department_id: int) -> User | None:
    department = db.query(Department).filter(Department.id == department_id).first()
    if department is None or department.manager_id is None:
        return None
    manager = db.query(User).filter(User.id == department.manager_id).first()
    if manager is None or not manager.is_active:
        return None
    return manager


def _require_view_access(actor: User, request: LeaveRequest, db: Session) -> None:
    if actor.id == request.employee_id or actor.has_role("HR", "SYSTEM_ADMIN"):
        return
    manager = _manager_for(db, request.department_id)
    if manager is not None and manager.id == actor.id and actor.has_role("DEPARTMENT_MANAGER"):
        return
    raise HTTPException(status_code=403, detail="Bu izin talebini görüntüleme yetkiniz yok")


def _set_status(request: LeaveRequest, new_status: str) -> None:
    allowed = {
        "DRAFT": {"PENDING_MANAGER_APPROVAL", "PENDING_HR_APPROVAL", "CANCELLED"},
        "PENDING_MANAGER_APPROVAL": {"PENDING_HR_APPROVAL", "REJECTED", "CANCELLED"},
        "PENDING_HR_APPROVAL": {"APPROVED", "REJECTED", "CANCELLED"},
        "APPROVED": {"CANCELLED"},
    }
    if new_status not in allowed.get(request.status, set()):
        raise HTTPException(
            status_code=409,
            detail=f"{request.status} durumundaki talep {new_status} durumuna geçirilemez",
        )
    if request.status == "APPROVED" and request.start_date <= _local_date():
        raise HTTPException(status_code=409, detail="Başlamış izin iptal edilemez")
    request.status = new_status


@router.post(
    "/api/me/leave-requests",
    response_model=LeaveRequestOut,
    status_code=status.HTTP_201_CREATED,
)
def create_draft(
    body: LeaveDraftCreate,
    db: Session = Depends(get_db),
    current_user: User = Depends(get_current_user),
):
    _require_active(current_user)
    if body.end_date < body.start_date:
        raise HTTPException(status_code=422, detail="Bitiş tarihi başlangıç tarihinden önce olamaz")
    if (body.end_date - body.start_date).days + 1 > 366:
        raise HTTPException(status_code=422, detail="Tek talep en fazla 366 günü kapsayabilir")
    days = _working_days(db, body.start_date, body.end_date)
    if days <= 0:
        raise HTTPException(status_code=422, detail="Seçilen tarih aralığında iş günü yok")

    request = LeaveRequest(
        employee_id=current_user.id,
        leave_type=body.leave_type,
        start_date=body.start_date,
        end_date=body.end_date,
        total_days=days,
        reason=body.reason.strip() if body.reason and body.reason.strip() else None,
        status="DRAFT",
        department_id=current_user.department_id,
    )
    db.add(request)
    db.flush()
    _record_change(db, current_user.id, request, "DRAFT_CREATED")

    # Notify department manager about new draft
    manager = _manager_for(db, current_user.department_id)
    if manager is not None:
        _create_notification(
            db,
            employee_id=manager.id,
            title="Yeni izin talebi oluşturuldu",
            body=f"{current_user.full_name} tarafından {body.leave_type} için izin talep oluşturuldu. Onay bekliyor.",
        )

    return _serialize_after_commit(db, request)


@router.get("/api/me/leave-requests", response_model=list[LeaveRequestOut])
def list_own(
    db: Session = Depends(get_db),
    current_user: User = Depends(get_current_user),
):
    rows = (
        db.query(LeaveRequest)
        .options(joinedload(LeaveRequest.employee))
        .filter(LeaveRequest.employee_id == current_user.id)
        .order_by(LeaveRequest.id.desc())
        .all()
    )
    return [_to_out(row) for row in rows]


@router.get("/api/leave-requests", response_model=list[LeaveRequestOut])
def list_all(
    db: Session = Depends(get_db),
    current_user: User = Depends(require_hr_or_admin),
):
    rows = (
        db.query(LeaveRequest)
        .options(joinedload(LeaveRequest.employee))
        .order_by(LeaveRequest.id.desc())
        .all()
    )
    return [_to_out(row) for row in rows]


@router.get("/api/manager/leave-requests", response_model=list[LeaveRequestOut])
def list_manager_queue(
    db: Session = Depends(get_db),
    current_user: User = Depends(get_current_user),
):
    if not current_user.has_role("DEPARTMENT_MANAGER") or current_user.has_role("HR", "SYSTEM_ADMIN"):
        raise HTTPException(status_code=403, detail="Bu uç yalnızca departman yöneticileri içindir")
    department = db.query(Department).filter(
        Department.id == current_user.department_id,
        Department.manager_id == current_user.id,
    ).first()
    if department is None:
        raise HTTPException(status_code=403, detail="Bu departmanın yöneticisi değilsiniz")
    requests = (
        db.query(LeaveRequest)
        .options(joinedload(LeaveRequest.employee))
        .filter(
            LeaveRequest.department_id == department.id,
            LeaveRequest.status == "PENDING_MANAGER_APPROVAL",
        )
        .order_by(LeaveRequest.id.desc())
        .all()
    )
    return [_to_out(request) for request in requests]


@router.get("/api/leave-requests/{request_id}", response_model=LeaveRequestOut)
def get_one(
    request_id: int,
    db: Session = Depends(get_db),
    current_user: User = Depends(get_current_user),
):
    request = _load_request(db, request_id)
    _require_view_access(current_user, request, db)
    return _to_out(request)


@router.post("/api/leave-requests/{request_id}/submit", response_model=LeaveRequestOut)
def submit(
    request_id: int,
    db: Session = Depends(get_db),
    current_user: User = Depends(get_current_user),
):
    _require_active(current_user)
    request = _load_request(db, request_id)
    _require_owner(current_user, request)
    set_ledger_operation(db, current_user.id, "SUBMIT_LEAVE")

    manager = _manager_for(db, request.department_id)
    if manager is not None and manager.id != request.employee_id:
        request.status = "PENDING_MANAGER_APPROVAL"
        # Notify manager about pending request
        _create_notification(
            db,
            employee_id=manager.id,
            title="Yeni izin talebi onaya girildi",
            body=f"{current_user.full_name} tarafından {request.leave_type} için izin talep onaya gönderildi. Talep ID: {request.id}",
        )
    else:
        request.status = "PENDING_HR_APPROVAL"
        # Notify HR about pending request (or employee if HR-only)
        _create_notification(
            db,
            employee_id=request.employee_id,
            title="Yeni izin talebi HR'ya gönderildi",
            body=f"{current_user.full_name} tarafından {request.leave_type} için izin talep HR'ya gönderildi. Talep ID: {request.id}",
        )

    if request.leave_type == "ANNUAL":
        if current_user.annual_leave_balance < request.total_days:
            raise HTTPException(status_code=409, detail="Yıllık izin bakiyesi yetersiz")
        current_user.annual_leave_balance -= request.total_days
    request.submitted_at = datetime.now(ZoneInfo("Europe/Istanbul"))
    _record_change(db, current_user.id, request, "SUBMITTED")
    return _serialize_after_commit(db, request)


@router.post("/api/leave-requests/{request_id}/cancel", response_model=LeaveRequestOut)
def cancel(
    request_id: int,
    db: Session = Depends(get_db),
    current_user: User = Depends(get_current_user),
):
    _require_active(current_user)
    request = _load_request(db, request_id)
    _require_owner(current_user, request)
    was_reserved = request.status in OCCUPYING_STATUSES
    _set_status(request, "CANCELLED")
    set_ledger_operation(db, current_user.id, "CANCEL_LEAVE")
    if was_reserved and request.leave_type == "ANNUAL":
        current_user.annual_leave_balance += request.total_days
    _record_change(db, current_user.id, request, "CANCELLED")
    return _serialize_after_commit(db, request)


def _decide(
    *,
    request_id: int,
    body: LeaveDecisionInput,
    db: Session,
    actor: User,
    stage: str,
) -> LeaveRequestOut:
    _require_active(actor)
    request = _load_request(db, request_id)
    if request.employee_id == actor.id:
        raise HTTPException(status_code=403, detail="Kendi izin talevinizi karara bağlayamazsınız")
    if stage == "MANAGER":
        manager = _manager_for(db, request.department_id)
        if manager is None or manager.id != actor.id or not actor.has_role("DEPARTMENT_MANAGER"):
            raise HTTPException(status_code=403, detail="Bu talebin departman yöneticisi değilsiniz")
        if request.status != "PENDING_MANAGER_APPROVAL":
            raise HTTPException(status_code=409, detail="Talep yönetici kararı beklemiyor")
        next_status = "PENDING_HR_APPROVAL" if body.decision == "APPROVE" else "REJECTED"
        request.manager_reviewer_id = actor.id
        request.manager_reviewed_at = datetime.now(ZoneInfo("Europe/Istanbul"))
        request.manager_comment = body.comment.strip() if body.comment and body.comment.strip() else None
    else:
        if not actor.has_role("HR"):
            raise HTTPException(status_code=403, detail="İK yetkisi gereklidir")
        if request.status != "PENDING_HR_APPROVAL":
            raise HTTPException(status_code=409, detail="Talep İK karısı beklemiyor")
        next_status = "APPROVED" if body.decision == "APPROVE" else "REJECTED"
        request.hr_reviewer_id = actor.id
        request.hr_reviewed_at = datetime.now(ZoneInfo("Europe/Istanbul"))
        request.hr_comment = body.comment.strip() if body.comment and body.comment.strip() else None

    if body.decision == "REJECT" and not (body.comment and body.comment.strip()):
        raise HTTPException(status_code=422, detail="Ret kararı için gerekçe yazmak zorunludur")

    was_reserved = request.status in OCCUPYING_STATUSES
    _set_status(request, next_status)
    if was_reserved and next_status not in OCCUPYING_STATUSES and request.leave_type == "ANNUAL":
        set_ledger_operation(db, actor.id, f"{stage}_REJECT")
        owner = db.query(User).filter(User.id == request.employee_id).first()
        if owner is not None:
            owner.annual_leave_balance += request.total_days
    action = f"{stage}_{body.decision}"
    _record_change(db, actor.id, request, action)

    # Create notifications based on decision stage and outcome
    if stage == "MANAGER":
        if body.decision == "APPROVE":
            # Notify HR that manager approved
            hr = db.query(User).filter(User.has_role("HR")).first()
            if hr is not None:
                _create_notification(
                    db,
                    employee_id=hr.id,
                    title="Departman yöneticisi onayı",
                    body=f"{request.employee.full_name} için {request.leave_type} izni yönetici tarafından onaylandı. Talep ID: {request.id}, sonraki aşama: HR kararı.",
                )
        else:
            # REJECTED by manager - notify employee
            _create_notification(
                db,
                employee_id=request.employee_id,
                title="İzin talebi reddedildi",
                body=f"{actor.full_name} tarafından {request.leave_type} izin talebiniz reddedildi. Neden: {request.manager_comment or 'Gerekçe belirlendi'}. Talep ID: {request.id}",
            )
    else:  # stage == "HR"
        if body.decision == "APPROVE":
            # APPROVED by HR - notify employee
            _create_notification(
                db,
                employee_id=request.employee_id,
                title="İzin talebi onaylandı",
                body=f"{actor.full_name} tarafından {request.leave_type} izin talebiniz onaylandı. Başlangıç tarihi: {request.start_date}, bitiş tarihi: {request.end_date}. Toplam gün: {request.total_days}.",
            )
        else:
            # REJECTED by HR - notify employee
            _create_notification(
                db,
                employee_id=request.employee_id,
                title="İzin talebi reddedildi",
                body=f"{actor.full_name} tarafından {request.leave_type} izin talebiniz reddedildi. Neden: {request.hr_comment or 'Gerekçe belirlendi'}. Talep ID: {request.id}, bakiye geri yüklendi.",
            )

    return _serialize_after_commit(db, request)


@router.post("/api/leave-requests/{request_id}/manager-decision", response_model=LeaveRequestOut)
def manager_decision(
    request_id: int,
    body: LeaveDecisionInput,
    db: Session = Depends(get_db),
    current_user: User = Depends(get_current_user),
):
    return _decide(request_id=request_id, body=body, db=db, actor=current_user, stage="MANAGER")


@router.post("/api/leave-requests/{request_id}/hr-decision", response_model=LeaveRequestOut)
def hr_decision(
    request_id: int,
    body: LeaveDecisionInput,
    db: Session = Depends(get_db),
    current_user: User = Depends(get_current_user),
):
    return _decide(request_id=request_id, body=body, db=db, actor=current_user, stage="HR")
