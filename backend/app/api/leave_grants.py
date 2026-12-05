from fastapi import APIRouter, Depends, HTTPException, status
from sqlalchemy import text
from sqlalchemy.exc import IntegrityError, SQLAlchemyError
from sqlalchemy.orm import Session
from sqlalchemy.orm.exc import StaleDataError

from app.deps import get_current_user, get_db, require_hr_or_admin
from app.ledger import set_ledger_operation
from app.models.user import User
from app.permissions import require_non_admin
from app.schemas.leave_grant import LeaveGrantCreate

router = APIRouter(prefix="/leave-grants", tags=["leave-grants"])


@router.get("/my", summary="Get own leave grants")
def get_my_leave_grants(
    db: Session = Depends(get_db),
    current_user: User = Depends(get_current_user),
):
    """Employee can see their own leave grants history."""
    grants = db.execute(
        text(
            "SELECT id, employee_id, grant_year, days, reason, created_at "
            "FROM leave_grants WHERE employee_id = :employee_id ORDER BY grant_year DESC"
        ),
        {"employee_id": current_user.id},
    ).fetchall()
    result = []
    for grant in grants:
        result.append(
            {
                "id": grant[0],
                "employee_id": grant[1],
                "grant_year": grant[2],
                "days": grant[3],
                "reason": grant[4],
                "created_at": grant[5].date() if hasattr(grant[5], 'date') else grant[5],
            }
        )
    return result


@router.post("/", status_code=status.HTTP_201_CREATED)
def create_leave_grant(
    grant: LeaveGrantCreate,
    db: Session = Depends(get_db),
    current_user: User = Depends(require_hr_or_admin),
):
    try:
        existing = db.execute(
            text(
                "SELECT id FROM leave_grants "
                "WHERE employee_id = :employee_id AND grant_year = :grant_year"
            ),
            {"employee_id": grant.employee_id, "grant_year": grant.grant_year},
        ).scalar()
        if existing is not None:
            raise HTTPException(
                status_code=status.HTTP_409_CONFLICT,
                detail="Bu çalışan için ilgili yılda zaten bir izin hakkı tanımlı",
            )

        employee = db.query(User).filter(User.id == grant.employee_id).first()
        if employee is None:
            raise HTTPException(
                status_code=status.HTTP_404_NOT_FOUND,
                detail="Çalışan bulunamadı",
            )
        require_non_admin(employee, "izin hakkı tanımı")
        if not employee.is_active:
            raise HTTPException(
                status_code=status.HTTP_409_CONFLICT,
                detail="Etkin olmayan çalışana izin hakkı tanımlanamaz",
            )

        set_ledger_operation(db, current_user.id, "GRANT_LEAVE")
        created = db.execute(
            text(
                "INSERT INTO leave_grants "
                "(employee_id, grant_year, days, reason, actor_id) "
                "VALUES (:employee_id, :grant_year, :days, :reason, :actor_id) "
                "RETURNING id, created_at"
            ),
            {
                "employee_id": grant.employee_id,
                "grant_year": grant.grant_year,
                "days": grant.days,
                "reason": grant.reason,
                "actor_id": current_user.id,
            },
        ).one()
        employee.annual_leave_balance += grant.days
        db.commit()
        return {
            "id": created.id,
            "employee_id": grant.employee_id,
            "grant_year": grant.grant_year,
            "days": grant.days,
            "reason": grant.reason,
            "created_at": created.created_at,
        }
    except HTTPException:
        db.rollback()
        raise
    except StaleDataError as exc:
        db.rollback()
        raise HTTPException(
            status_code=status.HTTP_409_CONFLICT,
            detail="Çalışan bakiyesi eşzamanlı olarak değiştirildi; yeniden deneyin",
        ) from exc
    except IntegrityError as exc:
        db.rollback()
        raise HTTPException(
            status_code=status.HTTP_409_CONFLICT,
            detail="İzin hakkı çakışması veya veritabanı kısıtlaması oluştu",
        ) from exc
    except SQLAlchemyError as exc:
        db.rollback()
        raise HTTPException(
            status_code=status.HTTP_409_CONFLICT,
            detail="İzin hakkı kaydedilemedi; veritabanı işlemi geri alındı",
        ) from exc