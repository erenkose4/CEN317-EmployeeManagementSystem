from datetime import date
from decimal import Decimal

from pydantic import BaseModel, EmailStr, Field

from app.schemas.user import UserOut


class EmployeeCreate(BaseModel):
    employee_number: str = Field(min_length=1, max_length=20)
    email: EmailStr
    password: str = Field(min_length=8)
    first_name: str = Field(min_length=1, max_length=80)
    last_name: str = Field(min_length=1, max_length=80)
    job_title: str = Field(min_length=1, max_length=100)
    department_id: int = Field(gt=0)
    hire_date: date
    salary: Decimal = Field(gt=0, max_digits=12, decimal_places=2)
    annual_leave_balance: int = Field(default=14, ge=0)
    phone: str = Field(default="", max_length=30)
    bio: str = Field(default="", max_length=500)
    role_names: list[str] = Field(default_factory=lambda: ["EMPLOYEE"], min_length=1)


class EmployeeUpdate(BaseModel):
    expected_version: int = Field(ge=0)
    email: EmailStr | None = None
    password: str | None = Field(default=None, min_length=8)
    first_name: str | None = Field(default=None, min_length=1, max_length=80)
    last_name: str | None = Field(default=None, min_length=1, max_length=80)
    job_title: str | None = Field(default=None, min_length=1, max_length=100)
    department_id: int | None = Field(default=None, gt=0)
    phone: str | None = Field(default=None, max_length=30)
    bio: str | None = Field(default=None, max_length=500)
    role_names: list[str] | None = Field(default=None, min_length=1)
    reason: str | None = Field(default=None, min_length=1, max_length=500)


__all__ = ["EmployeeCreate", "EmployeeUpdate", "UserOut"]
