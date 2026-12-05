from datetime import date, datetime
from decimal import Decimal
from zoneinfo import ZoneInfo

from sqlalchemy import select
from sqlalchemy.orm import Session

from app.models.history import SalaryHistory
from app.models.user import User


def today() -> date:
    return datetime.now(ZoneInfo("Europe/Istanbul")).date()


def amount_on(db: Session, employee: User, effective_date: date) -> Decimal | None:
    if employee.has_role("SYSTEM_ADMIN"):
        return None
    amount = db.scalar(
        select(SalaryHistory.amount)
        .where(SalaryHistory.employee_id == employee.id, SalaryHistory.effective_date <= effective_date)
        .order_by(SalaryHistory.effective_date.desc(), SalaryHistory.id.desc())
        .limit(1)
    )
    return employee.salary if amount is None else amount
