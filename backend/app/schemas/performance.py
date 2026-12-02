from datetime import date, datetime
from typing import Literal

from pydantic import BaseModel, Field


PeriodType = Literal["Q1", "Q2", "Q3", "Q4", "ANNUAL"]


class ReviewCycleCreate(BaseModel):
    period_year: int = Field(ge=2000, le=2100)
    period_type: PeriodType
    due_date: date


class ReviewCycleDeadlineUpdate(BaseModel):
    due_date: date


class ReviewCycleOut(BaseModel):
    id: int
    period_year: int
    period_type: str
    due_date: date
    status: str
    actor_id: int
    created_at: datetime

    model_config = {"from_attributes": True}


class PerformanceCreate(BaseModel):
    employee_id: int = Field(gt=0)
    period_year: int = Field(ge=2000, le=2100)
    period_type: PeriodType
    quality_score: int = Field(ge=1, le=5)
    productivity_score: int = Field(ge=1, le=5)
    teamwork_score: int = Field(ge=1, le=5)
    communication_score: int = Field(ge=1, le=5)
    initiative_score: int = Field(ge=1, le=5)
    comments: str | None = Field(default=None, max_length=2000)
    goals: str = Field(default="", max_length=2000)


class PerformanceUpdate(BaseModel):
    expected_version: int = Field(ge=0)
    quality_score: int | None = Field(default=None, ge=1, le=5)
    productivity_score: int | None = Field(default=None, ge=1, le=5)
    teamwork_score: int | None = Field(default=None, ge=1, le=5)
    communication_score: int | None = Field(default=None, ge=1, le=5)
    initiative_score: int | None = Field(default=None, ge=1, le=5)
    comments: str | None = Field(default=None, max_length=2000)
    goals: str | None = Field(default=None, max_length=2000)


class PerformanceRecordOut(BaseModel):
    id: int
    employee_id: int
    employee_name: str
    reviewer_id: int
    period_year: int
    period_type: str
    quality_score: int
    productivity_score: int
    teamwork_score: int
    communication_score: int
    initiative_score: int
    comments: str | None
    goals: str
    review_status: str
    department_id: int
    created_at: datetime
    updated_at: datetime
    version: int
