from datetime import date

import pytest
from pydantic import ValidationError

from app.schemas.employee import EmployeeCreate, EmployeeUpdate


@pytest.fixture
def employee_data():
    return {
        "employee_number": "EMP001",
        "email": "employee@example.com",
        "password": "example-password",
        "first_name": "Ayşe",
        "last_name": "Yılmaz",
        "job_title": "Mühendis",
        "department_id": 1,
        "hire_date": date(2026, 1, 1),
        "salary": "50000.00",
    }


def test_employee_password_limit_applies_to_utf8_bytes(employee_data):
    password = "ş" * 36
    assert EmployeeCreate(**{**employee_data, "password": password}).password == password
    assert EmployeeUpdate(expected_version=0, password=password).password == password

    with pytest.raises(ValidationError, match="72 bayt"):
        EmployeeCreate(**{**employee_data, "password": password + "a"})
    with pytest.raises(ValidationError, match="72 bayt"):
        EmployeeUpdate(expected_version=0, password=password + "a")


@pytest.mark.parametrize("field", ["employee_number", "first_name", "last_name", "job_title"])
def test_employee_create_rejects_blank_required_text(employee_data, field):
    with pytest.raises(ValidationError, match=field):
        EmployeeCreate(**{**employee_data, field: " \t "})


@pytest.mark.parametrize("field", ["first_name", "last_name", "job_title"])
def test_employee_update_rejects_blank_required_text(field):
    with pytest.raises(ValidationError, match=field):
        EmployeeUpdate(expected_version=0, **{field: " \t "})


def test_employee_leave_balance_must_fit_database_integer(employee_data):
    maximum = 2_147_483_647
    employee = EmployeeCreate(**employee_data, annual_leave_balance=maximum)
    assert employee.annual_leave_balance == maximum
    with pytest.raises(ValidationError, match="annual_leave_balance"):
        EmployeeCreate(**employee_data, annual_leave_balance=maximum + 1)
