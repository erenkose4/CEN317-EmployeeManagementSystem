from datetime import date, datetime
from typing import Literal

from pydantic import BaseModel, Field


class LeaveDraftCreate(BaseModel):
    leave_type: Literal["ANNUAL", "SICK", "UNPAID", "EXCUSE"]
    start_date: date
    end_date: date
    reason: str | None = Field(default=None, max_length=500)


class LeaveDecisionInput(BaseModel):
    decision: Literal["APPROVE", "REJECT"]
    comment: str | None = Field(default=None, max_length=500)


class LeaveRequestOut(BaseModel):
    id: int
    employee_id: int
    department_id: int
    leave_type: str
    start_date: date
    end_date: date
    total_days: int
    reason: str | None
    status: str
    submitted_at: datetime | None
    manager_reviewer_id: int | None
    manager_reviewed_at: datetime | None
    manager_comment: str | None
    hr_reviewer_id: int | None
    hr_reviewed_at: datetime | None
    hr_comment: str | None
    version: int
    employee_name: str

    model_config = {"from_attributes": True}
