import os
from datetime import date

import pytest
from fastapi.testclient import TestClient
from sqlalchemy import create_engine, text
from sqlalchemy.orm import sessionmaker
from sqlalchemy.pool import StaticPool

os.environ.setdefault("DATABASE_URL", "sqlite://")
os.environ.setdefault("SECRET_KEY", "test-only-secret")

from app.api import leave_requests
from app.database import Base
from app.deps import get_current_user, get_db
from app.main import app
from app.models import Department, User, Role
from app.schemas.leave import LeaveDraftCreate


@pytest.fixture
def employee_holiday_api():
    """API fixture with employee user."""
    engine = create_engine(
        "sqlite://",
        connect_args={"check_same_thread": False},
        poolclass=StaticPool,
    )
    Base.metadata.create_all(engine)
    with engine.begin() as connection:
        connection.execute(
            text("CREATE TABLE company_holidays (day DATE PRIMARY KEY, name TEXT NOT NULL)")
        )
        connection.execute(
            text("INSERT INTO company_holidays (day, name) VALUES ('2025-01-07', 'Yeni Yıl')")
        )
    session_factory = sessionmaker(bind=engine, expire_on_commit=False)
    db = session_factory()

    roles = {
        name: Role(name=name, description=name)
        for name in ("EMPLOYEE", "DEPARTMENT_MANAGER", "HR", "SYSTEM_ADMIN")
    }
    db.add_all(roles.values())
    db.flush()

    department = Department(code="ENG", name="Engineering")
    db.add(department)
    db.flush()

    employee = User(
        employee_number="E001",
        first_name="Ada",
        last_name="Employee",
        email="ada@example.com",
        password_hash="not-used",
        job_title="Engineer",
        department_id=department.id,
        hire_date=date(2020, 1, 1),
        salary=1000,
        roles=[roles["EMPLOYEE"]],
    )
    hr = User(
        employee_number="H001",
        first_name="Holly",
        last_name="HR",
        email="hr@example.com",
        password_hash="not-used",
        job_title="HR",
        department_id=department.id,
        hire_date=date(2020, 1, 1),
        salary=3000,
        roles=[roles["HR"]],
    )
    db.add_all([employee, hr])
    db.flush()

    def override_db():
        yield db

    app.dependency_overrides[get_db] = override_db
    app.dependency_overrides[get_current_user] = lambda: employee
    try:
        with TestClient(app) as client:
            yield client, employee, hr, db
    finally:
        app.dependency_overrides.clear()
        db.close()
        Base.metadata.drop_all(engine)
        engine.dispose()


@pytest.fixture
def hr_holiday_api():
    """API fixture with HR user."""
    engine = create_engine(
        "sqlite://",
        connect_args={"check_same_thread": False},
        poolclass=StaticPool,
    )
    Base.metadata.create_all(engine)
    with engine.begin() as connection:
        connection.execute(
            text(
                "CREATE TABLE company_holidays (day DATE PRIMARY KEY, name TEXT NOT NULL, "
                "actor_id INTEGER NOT NULL REFERENCES employees(id))"
            )
        )
    session_factory = sessionmaker(bind=engine, expire_on_commit=False)
    db = session_factory()

    roles = {
        name: Role(name=name, description=name)
        for name in ("EMPLOYEE", "DEPARTMENT_MANAGER", "HR", "SYSTEM_ADMIN")
    }
    db.add_all(roles.values())
    db.flush()

    department = Department(code="ENG", name="Engineering")
    db.add(department)
    db.flush()

    hr = User(
        employee_number="H001",
        first_name="Holly",
        last_name="HR",
        email="hr@example.com",
        password_hash="not-used",
        job_title="HR",
        department_id=department.id,
        hire_date=date(2020, 1, 1),
        salary=3000,
        roles=[roles["HR"]],
    )
    db.add(hr)
    db.flush()

    def override_db():
        yield db

    app.dependency_overrides[get_db] = override_db
    app.dependency_overrides[get_current_user] = lambda: hr
    try:
        with TestClient(app) as client:
            yield client, hr, db
    finally:
        app.dependency_overrides.clear()
        db.close()
        Base.metadata.drop_all(engine)
        engine.dispose()


# ---- GET Holiday Tests (employee user) ----

def test_holidays_get_all(employee_holiday_api):
    """Test GET /holidays/me returns holidays within a date range."""
    client, employee, hr, db = employee_holiday_api
    # Get holidays for January 2025
    response = client.get("/holidays/me?start_date=2025-01-01&end_date=2025-01-31")
    assert response.status_code == 200
    data = response.json()
    assert len(data) >= 1  # At least the New Year holiday we inserted


def test_holidays_get_invalid_date_range(employee_holiday_api):
    """Test that start_date after end_date returns 422."""
    client, employee, hr, db = employee_holiday_api
    response = client.get("/holidays/me?start_date=2025-02-01&end_date=2025-01-01")
    assert response.status_code == 422


def test_holidays_excluded_from_leave_balance(employee_holiday_api, monkeypatch):
    """Test that holidays are considered in leave working day calculations."""
    monkeypatch.setattr(leave_requests, "_local_date", lambda: date(2025, 1, 1))
    client, employee, hr, db = employee_holiday_api
    # Create a leave request that includes the holiday (2025-01-07)
    response = client.post(
        "/api/me/leave-requests",
        json={"leave_type": "ANNUAL", "start_date": "2025-01-06", "end_date": "2025-01-08", "reason": "Test"},
    )
    assert response.status_code == 201
    # The request includes 3 calendar days but 1 holiday, so should be 2 working days
    leave = response.json()
    assert leave["total_days"] == 2  # 3 days - 1 holiday = 2 working days


# ---- POST Holiday Tests (HR user) ----

def test_holiday_admin_can_add(hr_holiday_api):
    """Test HR can add a new holiday."""
    client, hr, db = hr_holiday_api
    # Use a date that's definitely not in the database
    response = client.post(
        "/holidays/",
        json={"holiday_date": "2025-06-15", "name": "Summer Holiday"},
    )
    assert response.status_code == 200, f"Expected 200, got {response.status_code}: {response.text}"
    saved_actor = db.execute(text("SELECT actor_id FROM company_holidays WHERE day = '2025-06-15'")).scalar_one()
    assert saved_actor == hr.id


def test_holiday_duplicate_error(hr_holiday_api):
    """Test adding duplicate holiday date returns 409."""
    client, hr, db = hr_holiday_api
    # First add
    client.post("/holidays/", json={"holiday_date": "2025-06-15", "name": "Summer Holiday"})
    # Second add same date should fail
    response = client.post(
        "/holidays/",
        json={"holiday_date": "2025-06-15", "name": "Summer Holiday Again"},
    )
    assert response.status_code == 409


@pytest.mark.parametrize("name", ["", "  ", "a" * 151])
def test_holiday_invalid_name_error(hr_holiday_api, name):
    client, _, _ = hr_holiday_api
    response = client.post(
        "/holidays/",
        json={"holiday_date": "2025-06-15", "name": name},
    )
    assert response.status_code == 422


def test_holiday_non_hr_cannot_add(employee_holiday_api):
    """Test employee cannot add holiday (gets 403)."""
    client, employee, hr, db = employee_holiday_api
    response = client.post(
        "/holidays/",
        json={"holiday_date": "2025-06-15", "name": "Test"},
    )
    assert response.status_code == 403


def test_holidays_persist_in_db(employee_holiday_api):
    """Test that holidays persist in DB after API calls."""
    client, employee, hr, db = employee_holiday_api
    # Check that holiday table has data
    holiday_count = db.execute(text("SELECT count(*) FROM company_holidays")).scalar()
    assert holiday_count >= 1


def test_holiday_date_range_validation(employee_holiday_api):
    """Test date range validation in GET endpoint."""
    client, employee, hr, db = employee_holiday_api
    # Start after end should return 422
    response = client.get("/holidays/me?start_date=2025-02-01&end_date=2025-01-01")
    assert response.status_code == 422
