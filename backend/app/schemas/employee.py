from app.schemas.email import AccountEmail
from datetime import date
from decimal import Decimal
from typing import Annotated

from pydantic import AfterValidator, BaseModel, Field, model_validator

from app.schemas.user import UserOut


def validate_password_length(value: str) -> str:
    if len(value.encode("utf-8")) > 72:
        raise ValueError("Parola UTF-8 kodlamasında en fazla 72 bayt olabilir")
    return value


def validate_non_blank(value: str) -> str:
    if not value.strip():
        raise ValueError("Bu alan yalnızca boşluk karakterlerinden oluşamaz")
    return value


EmployeePassword = Annotated[str, Field(min_length=8), AfterValidator(validate_password_length)]
NonBlankText = Annotated[str, Field(min_length=1), AfterValidator(validate_non_blank)]
SalaryAmount = Annotated[Decimal, Field(gt=0, max_digits=12, decimal_places=2)]


class EmployeeCreate(BaseModel):
    employee_number: NonBlankText = Field(max_length=20)
    email: AccountEmail
    password: EmployeePassword
    first_name: NonBlankText = Field(max_length=80)
    last_name: NonBlankText = Field(max_length=80)
    job_title: NonBlankText = Field(max_length=100)
    department_id: int = Field(gt=0)
    hire_date: date
    salary: SalaryAmount | None = None
    annual_leave_balance: int = Field(default=14, ge=0, le=2_147_483_647)
    phone: str = Field(default="", max_length=30)
    bio: str = Field(default="", max_length=500)
    role_names: list[str] = Field(default_factory=lambda: ["EMPLOYEE"], min_length=1)


    @model_validator(mode="after")
    def validate_admin_pay(self):
        if "SYSTEM_ADMIN" in self.role_names:
            if self.salary is not None:
                raise ValueError("Sistem adminine maaş tanımlanamaz")
            self.annual_leave_balance = 0
        elif self.salary is None:
            raise ValueError("Çalışan maaşı zorunludur")
        return self


class EmployeeUpdate(BaseModel):
    expected_version: int = Field(ge=0)
    email: AccountEmail | None = None
    password: EmployeePassword | None = None
    first_name: NonBlankText | None = Field(default=None, max_length=80)
    last_name: NonBlankText | None = Field(default=None, max_length=80)
    job_title: NonBlankText | None = Field(default=None, max_length=100)
    department_id: int | None = Field(default=None, gt=0)
    salary: SalaryAmount | None = None
    salary_effective_date: date | None = None
    phone: str | None = Field(default=None, max_length=30)
    bio: str | None = Field(default=None, max_length=500)
    role_names: list[str] | None = Field(default=None, min_length=1)
    reason: str | None = Field(default=None, min_length=1, max_length=500)


__all__ = ["EmployeeCreate", "EmployeeUpdate", "UserOut"]
