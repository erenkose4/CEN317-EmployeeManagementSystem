import os
from datetime import date
from types import SimpleNamespace
from unittest.mock import Mock

import pytest

os.environ.setdefault("DATABASE_URL", "sqlite://")
os.environ.setdefault("SECRET_KEY", "test-only-secret")

from fastapi.testclient import TestClient
from sqlalchemy import create_engine, text
from sqlalchemy.orm import sessionmaker
from sqlalchemy.pool import StaticPool

from app import ledger
from app.api import leave_grants
from app.database import Base
from app.deps import get_current_user, get_db
from app.main import app
from app.models import Department, Role, User


@pytest.fixture
def leave_grant_api():
    engine = create_engine(
        "sqlite://",
        connect_args={"check_same_thread": False},
        poolclass=StaticPool,
    )
    Base.metadata.create_all(engine)
    session_factory = sessionmaker(bind=engine, expire_on_commit=False)
    db = session_factory()
    db.execute(
        text(
            "CREATE TABLE leave_grants ("
            "id INTEGER PRIMARY KEY AUTOINCREMENT, "
            "employee_id INTEGER NOT NULL, "
            "grant_year INTEGER NOT NULL, "
            "days INTEGER NOT NULL, "
            "reason VARCHAR(500) NOT NULL, "
            "actor_id INTEGER NOT NULL, "
            "created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP, "
            "UNIQUE(employee_id, grant_year))"
        )
    )

    department = Department(code="ENG", name="Engineering")
    employee_role = Role(name="EMPLOYEE", description="Employee")
    hr_role = Role(name="HR", description="Human resources")
    admin_role = Role(name="SYSTEM_ADMIN", description="System administrator")
    db.add_all([department, employee_role, hr_role, admin_role])
    db.flush()

    def make_user(number, first, last, role, status="ACTIVE"):
        return User(
            employee_number=number,
            first_name=first,
            last_name=last,
            email=f"{number.lower()}@example.com",
            password_hash="not-used",
            job_title=role.name,
            department_id=department.id,
            hire_date=date(2020, 1, 1),
            salary=1000,
            annual_leave_balance=5,
            status=status,
            roles=[role],
        )

    employee = make_user("E001", "Ada", "Employee", employee_role)
    inactive_employee = make_user(
        "E002", "Inactive", "Employee", employee_role, status="SUSPENDED"
    )
    hr = make_user("H001", "Holly", "HR", hr_role)
    admin = make_user("A001", "Alex", "Admin", admin_role)
    db.add_all([employee, inactive_employee, hr, admin])
    db.commit()
    actor = {"user": hr}

    def override_db():
        yield db

    app.dependency_overrides[get_db] = override_db
    app.dependency_overrides[get_current_user] = lambda: actor["user"]
    try:
        with TestClient(app) as client:
            yield client, actor, employee, inactive_employee, hr, admin, db
    finally:
        app.dependency_overrides.clear()
        db.close()
        Base.metadata.drop_all(engine)
        engine.dispose()


def _payload(employee_id):
    return {
        "employee_id": employee_id,
        "grant_year": 2026,
        "days": 14,
        "reason": "Annual leave allocation",
    }


def test_employee_cannot_create_leave_grants(leave_grant_api):
    client, actor, employee, _, _, _, db = leave_grant_api
    actor["user"] = employee

    response = client.post("/leave-grants/", json=_payload(employee.id))

    assert response.status_code == 403
    assert employee.annual_leave_balance == 5
    assert db.execute(text("SELECT count(*) FROM leave_grants")).scalar() == 0


def test_system_admin_can_create_leave_grant(leave_grant_api):
    client, actor, employee, _, _, admin, _ = leave_grant_api
    actor["user"] = admin

    response = client.post("/leave-grants/", json=_payload(employee.id))

    assert response.status_code == 201
    assert employee.annual_leave_balance == 19


@pytest.mark.parametrize(
    "changes",
    [
        {"employee_id": 0},
        {"grant_year": 1999},
        {"grant_year": 2101},
        {"days": 0},
        {"days": 367},
        {"reason": "   "},
        {"reason": "x" * 501},
        {"reason": None},
    ],
)
def test_invalid_leave_grant_fields_are_rejected(leave_grant_api, changes):
    client, _, employee, _, _, _, _ = leave_grant_api
    payload = _payload(employee.id)
    payload.update(changes)

    response = client.post("/leave-grants/", json=payload)

    assert response.status_code == 422


def test_inactive_employee_cannot_receive_leave_grant(leave_grant_api):
    client, _, _, inactive_employee, _, _, db = leave_grant_api

    response = client.post("/leave-grants/", json=_payload(inactive_employee.id))

    assert response.status_code == 409
    assert inactive_employee.annual_leave_balance == 5
    assert db.execute(text("SELECT count(*) FROM leave_grants")).scalar() == 0


def test_duplicate_leave_grant_is_rejected_without_changing_balance(leave_grant_api):
    client, _, employee, _, _, _, db = leave_grant_api
    payload = _payload(employee.id)

    first = client.post("/leave-grants/", json=payload)
    duplicate = client.post("/leave-grants/", json=payload)

    assert first.status_code == 201
    assert duplicate.status_code == 409
    assert employee.annual_leave_balance == 19
    assert db.execute(text("SELECT count(*) FROM leave_grants")).scalar() == 1


def test_successful_grant_updates_balance_and_sets_ledger_context(
    leave_grant_api, monkeypatch
):
    client, _, employee, _, hr, _, db = leave_grant_api
    calls = []
    set_operation = leave_grants.set_ledger_operation

    def capture_operation(session, actor_id, operation):
        calls.append((actor_id, operation))
        set_operation(session, actor_id, operation)

    monkeypatch.setattr(leave_grants, "set_ledger_operation", capture_operation)

    response = client.post("/leave-grants/", json=_payload(employee.id))
    grant = db.execute(
        text("SELECT employee_id, grant_year, days, reason, actor_id FROM leave_grants")
    ).one()

    assert response.status_code == 201
    assert response.json()["id"] == 1
    assert employee.annual_leave_balance == 19
    assert tuple(grant) == (
        employee.id,
        2026,
        14,
        "Annual leave allocation",
        hr.id,
    )
    assert calls == [(hr.id, "GRANT_LEAVE")]


def test_database_failure_rolls_back_grant_and_balance(leave_grant_api):
    client, _, employee, _, _, _, db = leave_grant_api
    db.execute(
        text(
            "CREATE TRIGGER reject_leave_balance_update "
            "BEFORE UPDATE OF annual_leave_balance ON employees "
            "BEGIN SELECT RAISE(ABORT, 'test ledger failure'); END"
        )
    )
    db.commit()

    response = client.post("/leave-grants/", json=_payload(employee.id))

    db.expire(employee)
    assert response.status_code == 409
    assert employee.annual_leave_balance == 5
    assert db.execute(text("SELECT count(*) FROM leave_grants")).scalar() == 0


def test_ledger_context_is_transaction_local_for_postgresql():
    db = SimpleNamespace(
        bind=SimpleNamespace(dialect=SimpleNamespace(name="postgresql")),
        execute=Mock(),
    )

    ledger.set_ledger_operation(db, actor_id=42, operation="GRANT_LEAVE")

    statement, parameters = db.execute.call_args.args
    assert "set_config('ems.actor_id', :actor_id, true)" in str(statement)
    assert "set_config('ems.operation', :operation, true)" in str(statement)
    assert parameters == {"actor_id": "42", "operation": "GRANT_LEAVE"}
