import os
from datetime import date

import pytest

os.environ.setdefault("DATABASE_URL", "sqlite://")
os.environ.setdefault("SECRET_KEY", "test-only-secret")

from fastapi.testclient import TestClient
from sqlalchemy import create_engine, text
from sqlalchemy.orm import Session, sessionmaker
from sqlalchemy.pool import StaticPool

from app.api import leave_requests
from app.database import Base
from app.deps import get_current_user, get_db
from app.main import app
from app.models import Department, LeaveRequest, Role, User


@pytest.fixture
def leave_api(monkeypatch):
    monkeypatch.setattr(leave_requests, "_local_date", lambda: date(2025, 1, 1))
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
            text("INSERT INTO company_holidays (day, name) VALUES ('2025-01-07', 'Test holiday')")
        )

    session_factory = sessionmaker(bind=engine, expire_on_commit=False)
    db = session_factory()
    department = Department(code="ENG", name="Engineering")
    employee_role = Role(name="EMPLOYEE", description="Employee")
    hr_role = Role(name="HR", description="Human resources")
    db.add_all([department, employee_role, hr_role])
    db.flush()
    employee = User(
        employee_number="E001",
        first_name="Ada",
        last_name="Lovelace",
        email="ada@example.com",
        password_hash="not-used",
        job_title="Engineer",
        department_id=department.id,
        hire_date=date(2020, 1, 1),
        salary=1000,
        annual_leave_balance=5,
        roles=[employee_role],
    )
    hr = User(
        employee_number="H001",
        first_name="Grace",
        last_name="Hopper",
        email="grace@example.com",
        password_hash="not-used",
        job_title="HR",
        department_id=department.id,
        hire_date=date(2020, 1, 1),
        salary=1000,
        annual_leave_balance=5,
        roles=[hr_role],
    )
    db.add_all([employee, hr])
    db.commit()
    actor = {"user": employee}

    def override_db():
        yield db

    app.dependency_overrides[get_db] = override_db
    app.dependency_overrides[get_current_user] = lambda: actor["user"]
    try:
        with TestClient(app) as client:
            yield client, actor, employee, hr, db
    finally:
        app.dependency_overrides.clear()
        db.close()
        Base.metadata.drop_all(engine)
        engine.dispose()


def test_draft_counts_weekdays_and_excludes_company_holidays(leave_api):
    client, _, employee, _, _ = leave_api

    response = client.post(
        "/api/me/leave-requests",
        json={
            "leave_type": "ANNUAL",
            "start_date": "2025-01-06",
            "end_date": "2025-01-08",
            "reason": "Family",
        },
    )

    assert response.status_code == 201
    assert response.json()["total_days"] == 2
    assert response.json()["status"] == "DRAFT"
    assert employee.annual_leave_balance == 5


def test_draft_rejects_past_start_date(leave_api, monkeypatch):
    client, _, _, _, _ = leave_api
    monkeypatch.setattr(leave_requests, "_local_date", lambda: date(2025, 1, 8))

    response = client.post(
        "/api/me/leave-requests",
        json={
            "leave_type": "ANNUAL",
            "start_date": "2025-01-06",
            "end_date": "2025-01-08",
        },
    )

    assert response.status_code == 422
    assert response.json()["detail"] == "İzin başlangıç tarihi geçmişte olamaz"


def test_draft_that_becomes_past_cannot_be_submitted(leave_api, monkeypatch):
    client, _, employee, _, db = leave_api
    draft = client.post(
        "/api/me/leave-requests",
        json={
            "leave_type": "ANNUAL",
            "start_date": "2025-01-06",
            "end_date": "2025-01-06",
        },
    ).json()
    monkeypatch.setattr(leave_requests, "_local_date", lambda: date(2025, 1, 8))

    response = client.post(f"/api/leave-requests/{draft['id']}/submit")

    assert response.status_code == 409
    assert db.get(LeaveRequest, draft["id"]).status == "DRAFT"
    assert employee.annual_leave_balance == 5


@pytest.mark.parametrize("last_day_is_holiday", [False, True])
def test_submit_recalculates_working_days_after_calendar_change(leave_api, last_day_is_holiday):
    client, _, employee, _, db = leave_api
    draft = client.post(
        "/api/me/leave-requests",
        json={"leave_type": "ANNUAL", "start_date": "2025-01-06", "end_date": "2025-01-08"},
    )
    assert draft.status_code == 201
    assert draft.json()["total_days"] == 2
    request_id = draft.json()["id"]
    db.execute(text("INSERT INTO company_holidays (day, name) VALUES ('2025-01-08', 'New holiday')"))
    if last_day_is_holiday:
        db.execute(text("INSERT INTO company_holidays (day, name) VALUES ('2025-01-06', 'New holiday')"))
    db.commit()

    submitted = client.post(f"/api/leave-requests/{request_id}/submit")

    if last_day_is_holiday:
        assert submitted.status_code == 409
        assert db.get(LeaveRequest, request_id).status == "DRAFT"
        assert employee.annual_leave_balance == 5
    else:
        assert submitted.status_code == 200
        assert submitted.json()["total_days"] == 1
        assert employee.annual_leave_balance == 4
        assert client.post(f"/api/leave-requests/{request_id}/cancel").status_code == 200
        assert employee.annual_leave_balance == 5


def test_create_and_submit_rolls_back_on_insufficient_balance(leave_api):
    client, _, employee, _, db = leave_api
    url = "/api/me/leave-requests?submit=true"
    request = {"leave_type": "ANNUAL", "start_date": "2025-01-06", "end_date": "2025-01-15"}

    failed = client.post(url, json=request)

    assert failed.status_code == 409
    assert client.get("/api/me/leave-requests").json() == []
    assert db.execute(text("SELECT count(*) FROM audit_events")).scalar_one() == 0
    assert db.execute(text("SELECT count(*) FROM notifications")).scalar_one() == 0
    assert employee.annual_leave_balance == 5

    submitted = client.post(url, json={**request, "end_date": "2025-01-06"})

    assert submitted.status_code == 201
    assert submitted.json()["status"] == "PENDING_HR_APPROVAL"
    assert employee.annual_leave_balance == 4
    assert client.get("/api/me/leave-requests").json() == [submitted.json()]


def test_submit_reserves_balance_and_hr_approval_keeps_reservation(leave_api):
    client, actor, employee, hr, _ = leave_api
    draft = client.post(
        "/api/me/leave-requests",
        json={
            "leave_type": "ANNUAL",
            "start_date": "2025-01-06",
            "end_date": "2025-01-06",
        },
    ).json()

    submitted = client.post(f"/api/leave-requests/{draft['id']}/submit")

    assert submitted.status_code == 200
    assert submitted.json()["status"] == "PENDING_HR_APPROVAL"
    assert employee.annual_leave_balance == 4

    actor["user"] = hr
    approved = client.post(
        f"/api/leave-requests/{draft['id']}/hr-decision",
        json={"decision": "APPROVE"},
    )

    assert approved.status_code == 200
    assert approved.json()["status"] == "APPROVED"
    assert employee.annual_leave_balance == 4


def test_self_approval_and_rejection_without_reason_are_rejected(leave_api):
    client, actor, employee, hr, _ = leave_api
    draft = client.post(
        "/api/me/leave-requests",
        json={
            "leave_type": "SICK",
            "start_date": "2025-01-06",
            "end_date": "2025-01-06",
        },
    ).json()
    client.post(f"/api/leave-requests/{draft['id']}/submit")

    employee.roles.append(hr.roles[0])
    actor["user"] = employee
    self_decision = client.post(
        f"/api/leave-requests/{draft['id']}/hr-decision",
        json={"decision": "APPROVE"},
    )
    assert self_decision.status_code == 403

    actor["user"] = hr
    no_reason = client.post(
        f"/api/leave-requests/{draft['id']}/hr-decision",
        json={"decision": "REJECT"},
    )
    assert no_reason.status_code == 422
