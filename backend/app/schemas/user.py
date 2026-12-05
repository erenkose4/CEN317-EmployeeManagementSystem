from app.schemas.email import AccountEmail
from datetime import date
from decimal import Decimal

from pydantic import BaseModel


class RoleOut(BaseModel):
    id: int
    name: str
    description: str | None = None

    model_config = {"from_attributes": True}


class DepartmentRef(BaseModel):
    id: int
    code: str
    name: str

    model_config = {"from_attributes": True}


class DepartmentOut(BaseModel):
    id: int
    code: str
    name: str
    description: str | None = None
    manager_id: int | None = None
    version: int

    model_config = {"from_attributes": True}

class UserOut(BaseModel):
    id: int
    employee_number: str
    email: AccountEmail
    first_name: str
    last_name: str
    full_name: str
    job_title: str
    phone: str | None = None
    bio: str | None = None
    hire_date: date
    termination_date: date | None = None
    status: str
    is_active: bool
    annual_leave_balance: int
    version: int
    roles: list[RoleOut]
    department: DepartmentOut | None = None

    model_config = {"from_attributes": True}


class CurrentUserOut(UserOut):
    salary: Decimal | None
