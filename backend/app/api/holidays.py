from datetime import date

from fastapi import APIRouter, Depends, HTTPException, status
from sqlalchemy import text
from sqlalchemy.orm import Session

from app.deps import get_current_user, get_db, require_hr_or_admin
from app.models.user import User
from pydantic import BaseModel, Field


class HolidayCreate(BaseModel):
    holiday_date: date = Field(description="Tatil tarih", ge=date(2000, 1, 1))
    name: str = Field(description="Tatil adı", min_length=1)


router = APIRouter(prefix="/holidays", tags=["holidays"])


def _get_holidays(db: Session, start_date: date, end_date: date) -> list[dict]:
    """Get holidays within date range from company_holidays table."""
    holiday_rows = db.execute(
        text("SELECT day, name FROM company_holidays WHERE day BETWEEN :start AND :end"),
        {"start": start_date, "end": end_date},
    ).fetchall()
    holidays = []
    for day, name in holiday_rows:
        holidays.append({"day": day.isoformat() if hasattr(day, 'isoformat') else str(day), "name": name})
    return holidays


@router.get("/me", response_model=list[dict], summary="Get company holidays for date range")
def get_company_holidays(
    start_date: date,
    end_date: date,
    db: Session = Depends(get_db),
    current_user: User = Depends(get_current_user),
):
    """Get company holidays within a date range.
    
    Employees can see holidays for planning purposes.
    Holidays are excluded from leave working day calculations automatically.
    """
    if end_date < start_date:
        raise HTTPException(
            status_code=status.HTTP_422_UNPROCESSABLE_ENTITY,
            detail="Bitiş tarihi başlangıç tarihinden önce olamaz",
        )
    
    holidays = _get_holidays(db, start_date, end_date)
    return holidays


@router.post("/", response_model=dict, summary="Add company holiday (HR/Admin only)")
def add_company_holiday(
    holiday: HolidayCreate,
    db: Session = Depends(get_db),
    current_user: User = Depends(require_hr_or_admin),
):
    """Add a new company holiday.
    
    Only HR or SYSTEM_ADMIN can add holidays.
    Holiday name must be non-empty and unique within the date range.
    """
    if not holiday.name or not holiday.name.strip():
        raise HTTPException(
            status_code=status.HTTP_422_UNPROCESSABLE_ENTITY,
            detail="Tatil adı boş olamaz",
        )
    
    # Check for duplicate holiday on the same date
    existing = db.execute(
        text("SELECT day FROM company_holidays WHERE day = :date"),
        {"date": holiday.holiday_date},
    ).scalar()
    if existing is not None:
        raise HTTPException(
            status_code=status.HTTP_409_CONFLICT,
            detail=f"{holiday.holiday_date} tarihli zaten bir tatil var",
        )
    
    db.execute(
        text(
            "INSERT INTO company_holidays (day, name) "
            "VALUES (:date, :name)"
        ),
        {"date": holiday.holiday_date, "name": holiday.name.strip()},
    )
    db.commit()
    
    return {"message": f"{holiday.name} {holiday.holiday_date} tarihli yeni tatil eklendi"}