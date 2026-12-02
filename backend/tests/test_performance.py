import os
from datetime import date, timedelta
from decimal import Decimal

import pytest
from fastapi.testclient import TestClient
from sqlalchemy import create_engine
from sqlalchemy.orm import sessionmaker
from sqlalchemy.pool import StaticPool

os.environ.setdefault("DATABASE_URL", "sqlite://")
os.environ.setdefault("SECRET_KEY", "test-only-secret")

from app.api import performance
from app.database import Base
from app.deps import get_current_user, get_db
from app.main import app
from app.models import Department, Role, User


@pytest.fixture
def performance_api():
    engine = create_engine(
        "sqlite://",
        connect_args={"check_same_thread": False},
        poolclass=StaticPool,
    )
    Base.metadata.create_all(engine)
    session_factory = sessionmaker(bind=engine, expire_on_commit=False)
    db = session_factory()

    roles = {
        name: Role(name=name, description=name)
        for name in ("EMPLOYEE", "DEPARTMENT_MANAGER", "HR", "SYSTEM_ADMIN")
    }
    db.add_all(roles.values())
    db.flush()

    engineering = Department(code="ENG", name="Engineering")
    operations = Department(code="OPS", name="Operations")
    db.add_all([engineering, operations])
    db.flush()

    manager = User(
        employee_number="M001",
        first_name="Morgan",
        last_name="Manager",
        email="manager@example.com",
        password_hash="not-used",
        job_title="Manager",
        department_id=engineering.id,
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
        department_id=engineering.id,
        hire_date=date(2020, 1, 1),
        salary=Decimal("1000"),
        roles=[roles["EMPLOYEE"]],
    )
    hr = User(
        employee_number="H001",
        first_name="Holly",
        last_name="HR",
        email="hr@example.com",
        password_hash="not-used",
        job_title="HR",
        department_id=engineering.id,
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
        department_id=engineering.id,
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
        department_id=operations.id,
        hire_date=date(2020, 1, 1),
        salary=Decimal("1000"),
        roles=[roles["EMPLOYEE"]],
    )
    db.add_all([manager, employee, hr, admin, other_employee])
    db.flush()
    engineering.manager_id = manager.id
    db.commit()
    actor = {"user": employee}

    def override_db():
        yield db

    app.dependency_overrides[get_db] = override_db
    app.dependency_overrides[get_current_user] = lambda: actor["user"]
    try:
        with TestClient(app) as client:
            yield client, actor, manager, employee, hr, admin, other_employee
    finally:
        app.dependency_overrides.clear()
        db.close()
        Base.metadata.drop_all(engine)
        engine.dispose()


def _create_cycle(client: TestClient, period_year: int = 2099):
    return client.post(
        "/performance/cycles",
        json={
            "period_year": period_year,
            "period_type": "Q4",
            "due_date": (date.today() + timedelta(days=30)).isoformat(),
        },
    )


def _draft_payload(employee_id: int):
    return {
        "employee_id": employee_id,
        "period_year": 2099,
        "period_type": "Q4",
        "quality_score": 4,
        "productivity_score": 3,
        "teamwork_score": 4,
        "communication_score": 5,
        "initiative_score": 3,
        "comments": "İyi ilerleme",
        "goals": "Teknik liderlik",
    }


def test_performance_draft_update_publish_and_employee_history(performance_api):
    client, actor, manager, employee, hr, _, _ = performance_api
    actor["user"] = hr

    cycle = _create_cycle(client)
    assert cycle.status_code == 201
    assert cycle.json()["status"] == "OPEN"

    actor["user"] = manager
    created = client.post("/performance", json=_draft_payload(employee.id))
    assert created.status_code == 201
    assert created.json()["review_status"] == "DRAFT"
    assert created.json()["reviewer_id"] == manager.id

    actor["user"] = employee
    employee_history = client.get(f"/performance/employees/{employee.id}")
    assert employee_history.status_code == 200
    assert employee_history.json() == []

    actor["user"] = manager
    updated = client.patch(
        f"/performance/records/{created.json()['id']}",
        json={
            "expected_version": created.json()["version"],
            "quality_score": 5,
        },
    )
    assert updated.status_code == 200
    assert updated.json()["quality_score"] == 5

    stale_update = client.patch(
        f"/performance/records/{created.json()['id']}",
        json={
            "expected_version": created.json()["version"],
            "quality_score": 2,
        },
    )
    assert stale_update.status_code == 409

    published = client.post(f"/performance/records/{created.json()['id']}/publish")
    assert published.status_code == 200
    assert published.json()["review_status"] == "PUBLISHED"

    actor["user"] = employee
    employee_history = client.get(f"/performance/employees/{employee.id}")
    assert employee_history.status_code == 200
    assert len(employee_history.json()) == 1
    assert employee_history.json()[0]["employee_name"] == "Ada Employee"

    actor["user"] = manager
    immutable_update = client.patch(
        f"/performance/records/{created.json()['id']}",
        json={"expected_version": published.json()["version"], "quality_score": 1},
    )
    assert immutable_update.status_code == 409


def test_performance_access_and_cycle_close_rules(performance_api):
    client, actor, manager, employee, hr, _, other_employee = performance_api

    forbidden_cycle = _create_cycle(client)
    assert forbidden_cycle.status_code == 403

    actor["user"] = hr
    cycle = _create_cycle(client)
    assert cycle.status_code == 201
    duplicate_cycle = _create_cycle(client)
    assert duplicate_cycle.status_code == 409

    actor["user"] = manager
    self_review = client.post("/performance", json=_draft_payload(manager.id))
    assert self_review.status_code == 403

    other_department_review = client.post(
        "/performance",
        json=_draft_payload(other_employee.id),
    )
    assert other_department_review.status_code == 403

    created = client.post("/performance", json=_draft_payload(employee.id))
    assert created.status_code == 201

    actor["user"] = hr
    close_with_draft = client.post(f"/performance/cycles/{cycle.json()['id']}/close")
    assert close_with_draft.status_code == 409

    actor["user"] = manager
    published = client.post(f"/performance/records/{created.json()['id']}/publish")
    assert published.status_code == 200

    actor["user"] = hr
    closed = client.post(f"/performance/cycles/{cycle.json()['id']}/close")
    assert closed.status_code == 200
    assert closed.json()["status"] == "CLOSED"


def test_performance_validation_and_cross_department_history_access(performance_api):
    client, actor, manager, employee, hr, _, other_employee = performance_api
    actor["user"] = hr
    assert _create_cycle(client).status_code == 201

    actor["user"] = manager
    invalid_score = _draft_payload(employee.id)
    invalid_score["quality_score"] = 6
    assert client.post("/performance", json=invalid_score).status_code == 422

    actor["user"] = other_employee
    forbidden_history = client.get(f"/performance/employees/{employee.id}")
    assert forbidden_history.status_code == 403

    actor["user"] = manager
    forbidden_cycle_management = _create_cycle(client, period_year=2098)
    assert forbidden_cycle_management.status_code == 403


def test_extend_expired_cycle_to_publish_draft_then_close(performance_api, monkeypatch):
    client, actor, manager, employee, hr, _, _ = performance_api
    actor["user"] = hr
    cycle = _create_cycle(client)
    assert cycle.status_code == 201
    cycle_path = f"/performance/cycles/{cycle.json()['id']}"
    due_date = date.fromisoformat(cycle.json()["due_date"])

    actor["user"] = manager
    draft = client.post("/performance", json=_draft_payload(employee.id))
    assert draft.status_code == 201
    publish_path = f"/performance/records/{draft.json()['id']}/publish"
    monkeypatch.setattr(performance, "_local_date", lambda: due_date + timedelta(days=1))
    new_deadline = {"due_date": (due_date + timedelta(days=7)).isoformat()}

    assert client.post(publish_path).status_code == 409
    assert client.patch(cycle_path, json=new_deadline).status_code == 403

    actor["user"] = hr
    assert client.post(f"{cycle_path}/close").status_code == 409
    assert client.patch(cycle_path, json={"due_date": due_date.isoformat()}).status_code == 422
    extended = client.patch(cycle_path, json=new_deadline)
    assert extended.status_code == 200
    assert extended.json()["due_date"] == new_deadline["due_date"]

    assert client.post(publish_path).status_code == 200
    assert client.post(f"{cycle_path}/close").status_code == 200
    assert client.patch(cycle_path, json=new_deadline).status_code == 409
