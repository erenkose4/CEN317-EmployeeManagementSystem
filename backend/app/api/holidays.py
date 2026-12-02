from datetime import date
from typing import Annotated

from fastapi import APIRouter, Depends, HTTPException, status
from pydantic import BaseModel, Field, StringConstraints
from sqlalchemy import text
from sqlalchemy.orm import Session

from app.deps import get_current_user, get_db, require_hr_or_admin
from app.models.user import User


class HolidayCreate(BaseModel):
    holiday_date: date = Field(description="Tatil tarih", ge=date(2000, 1, 1))
    name: Annotated[str, StringConstraints(strip_whitespace=True, min_length=1, max_length=150)]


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
    """Add one company holiday per date."""
    added_day = db.execute(
        text(
            "INSERT INTO company_holidays (day, name, actor_id) "
            "VALUES (:day, :name, :actor_id) "
            "ON CONFLICT (day) DO NOTHING RETURNING day"
        ),
        {"day": holiday.holiday_date, "name": holiday.name, "actor_id": current_user.id},
    ).scalar_one_or_none()
    if added_day is None:
        raise HTTPException(
            status_code=status.HTTP_409_CONFLICT,
            detail=f"{holiday.holiday_date} tarihinde zaten bir tatil var",
        )
    db.commit()

    return {"message": f"{holiday.name} {holiday.holiday_date} tarihli yeni tatil eklendi"}
