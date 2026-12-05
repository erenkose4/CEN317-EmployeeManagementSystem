from datetime import date, datetime
from decimal import Decimal
from pydantic import BaseModel, Field


class SalaryHistoryItem(BaseModel):
    id: int
    employee_id: int
    amount: Decimal
    effective_date: date
    reason: str
    actor_id: int | None = None
    created_at: datetime | None = None

    class Config:
        from_attributes = True


class CareerHistoryItem(BaseModel):
    id: int
    employee_id: int
    department_id: int
    job_title: str
    effective_date: date
    reason: str
    actor_id: int | None = None
    created_at: datetime | None = None

    class Config:
        from_attributes = True


class SalaryHistoryList(BaseModel):
    items: list[SalaryHistoryItem]
    total: int
    current_salary: Decimal | None


class CareerHistoryList(BaseModel):
    items: list[CareerHistoryItem]
    total: int


class AuditEventItem(BaseModel):
    id: int
    actor_id: int | None
    category: str
    action: str
    subject_id: int | None
    description: str
    created_at: datetime

    model_config = {"from_attributes": True}


class AuditEventList(BaseModel):
    items: list[AuditEventItem]
    total: int
    limit: int
    offset: int
