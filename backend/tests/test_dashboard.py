import os
from datetime import date, datetime, timezone
from decimal import Decimal

import pytest
from fastapi.testclient import TestClient
from sqlalchemy import create_engine, text
from sqlalchemy.orm import sessionmaker
from sqlalchemy.pool import StaticPool

os.environ.setdefault("DATABASE_URL", "sqlite://")
os.environ.setdefault("SECRET_KEY", "test-only-secret")

from app.database import Base
from app.deps import get_current_user, get_db
from app.main import app
from app.models import Department, LeaveRequest, Role, User


@pytest.fixture
def dashboard_api():
    engine = create_engine(
        "sqlite://",
        connect_args={"check_same_thread": False},
        poolclass=StaticPool,
    )
    Base.metadata.create_all(engine)
    with engine.begin() as connection:
        connection.execute(
            text(
                "CREATE TABLE performance_records ("
                "employee_id INTEGER, department_id INTEGER, "
                "quality_score INTEGER, productivity_score INTEGER, "
                "teamwork_score INTEGER, communication_score INTEGER, "
                "initiative_score INTEGER, review_status TEXT)"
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
    other_department = Department(code="OPS", name="Operations")
    db.add_all([department, other_department])
    db.flush()

    manager = User(
        employee_number="M001",
        first_name="Morgan",
        last_name="Manager",
        email="manager@example.com",
        password_hash="not-used",
        job_title="Manager",
        department_id=department.id,
        hire_date=date(2020, 1, 1),
        salary=Decimal("1000"),
        roles=[roles["EMPLOYEE"], roles["DEPARTMENT_MANAGER"]],
    )
    employee = User(
        employee_number="E001",
        first_name="Ada",
        last_name="Employee",
        email="ada@example.com",
        password_hash="not-used",
        job_title="Engineer",
        department_id=department.id,
        hire_date=date(2020, 1, 1),
        salary=Decimal("1000"),
        annual_leave_balance=8,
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
        salary=Decimal("1000"),
        roles=[roles["HR"]],
    )
    admin = User(
        employee_number="A001",
        first_name="Alex",
        last_name="Admin",
        email="admin@example.com",
        password_hash="not-used",
        job_title="Admin",
        department_id=department.id,
        hire_date=date(2020, 1, 1),
        salary=Decimal("1000"),
        roles=[roles["SYSTEM_ADMIN"]],
    )
    other_employee = User(
        employee_number="E002",
        first_name="Ollie",
        last_name="Other",
        email="other@example.com",
        password_hash="not-used",
        job_title="Operator",
        department_id=other_department.id,
        hire_date=date(2020, 1, 1),
        salary=Decimal("1000"),
        roles=[roles["EMPLOYEE"]],
    )
    db.add_all([manager, employee, hr, admin, other_employee])
    db.flush()
    department.manager_id = manager.id
    db.execute(
        text(
            "INSERT INTO performance_records "
            "(employee_id, department_id, quality_score, productivity_score, "
            "teamwork_score, communication_score, initiative_score, review_status) "
            "VALUES (:employee_id, :department_id, 5, 4, 3, 2, 1, 'PUBLISHED'), "
            "(:other_employee_id, :other_department_id, 5, 5, 5, 5, 5, 'PUBLISHED'), "
            "(:employee_id, :department_id, 1, 1, 1, 1, 1, 'DRAFT')"
        ),
        {
            "employee_id": employee.id,
            "department_id": department.id,
            "other_employee_id": other_employee.id,
            "other_department_id": other_department.id,
        },
    )

    requests = [
        LeaveRequest(
            employee_id=employee.id,
            department_id=department.id,
            leave_type="ANNUAL",
            start_date=date(2025, 1, 6),
            end_date=date(2025, 1, 6),
            total_days=1,
            status="PENDING_MANAGER_APPROVAL",
            submitted_at=datetime(2025, 1, 5, tzinfo=timezone.utc),
        ),
        LeaveRequest(
            employee_id=employee.id,
            department_id=department.id,
            leave_type="ANNUAL",
            start_date=date(2025, 2, 6),
            end_date=date(2025, 2, 6),
            total_days=1,
            status="DRAFT",
        ),
        LeaveRequest(
            employee_id=other_employee.id,
            department_id=other_department.id,
            leave_type="SICK",
            start_date=date(2025, 2, 10),
            end_date=date(2025, 2, 10),
            total_days=1,
            status="PENDING_HR_APPROVAL",
            submitted_at=datetime(2025, 2, 9, tzinfo=timezone.utc),
        ),
    ]
    db.add_all(requests)
    db.commit()
    actor = {"user": employee}

    def override_db():
        yield db

    app.dependency_overrides[get_db] = override_db
    app.dependency_overrides[get_current_user] = lambda: actor["user"]
    try:
        with TestClient(app) as client:
            yield client, actor, employee, manager, hr, admin, db
    finally:
        app.dependency_overrides.clear()
        db.close()
        Base.metadata.drop_all(engine)
        engine.dispose()


def test_summary_is_scoped_to_employee_and_manager(dashboard_api):
    client, actor, employee, manager, _, _, _ = dashboard_api

    employee_summary = client.get("/dashboard/summary")
    assert employee_summary.status_code == 200
    assert employee_summary.json() == {
        "pending_leaves": 1,
        "remaining_annual_days": 8,
        "average_performance": 60.0,
    }

    actor["user"] = manager
    manager_summary = client.get("/dashboard/summary")
    assert manager_summary.status_code == 200
    assert manager_summary.json() == {
        "pending_approvals": 1,
        "average_performance": 60.0,
    }


def test_hr_and_admin_summaries(dashboard_api):
    client, actor, _, _, hr, admin, _ = dashboard_api

    actor["user"] = hr
    hr_summary = client.get("/dashboard/summary")
    assert hr_summary.status_code == 200
    assert hr_summary.json() == {
        "total_employees": 5,
        "hr_pending_approvals": 1,
        "average_performance": 80.0,
    }

    actor["user"] = admin
    admin_summary = client.get("/dashboard/summary")
    assert admin_summary.status_code == 200
    assert admin_summary.json() == {
        "total_employees": 5,
        "total_leaves": 3,
        "average_performance": 80.0,
    }


def test_leave_statistics_are_hr_admin_only_and_exclude_drafts(dashboard_api):
    client, actor, _, _, hr, _, _ = dashboard_api

    forbidden = client.get("/dashboard/dept-leave-stats")
    assert forbidden.status_code == 403

    actor["user"] = hr
    department_stats = client.get("/dashboard/dept-leave-stats")
    assert department_stats.status_code == 200
    assert department_stats.json() == [
        {"department_id": 1, "department": "Engineering", "total": 1},
        {"department_id": 2, "department": "Operations", "total": 1},
    ]

    trend = client.get("/dashboard/monthly-trend")
    assert trend.status_code == 200
    assert trend.json() == [
        {"year": 2025, "month": 1, "total": 1},
        {"year": 2025, "month": 2, "total": 1},
    ]
