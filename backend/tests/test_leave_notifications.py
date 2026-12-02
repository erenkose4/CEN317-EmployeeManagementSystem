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
from app.models import Department, LeaveRequest, Role, User, Notification


@pytest.fixture
def leave_notification_api(monkeypatch):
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

    roles = {
        name: Role(name=name, description=name)
        for name in ("EMPLOYEE", "DEPARTMENT_MANAGER", "HR", "SYSTEM_ADMIN")
    }
    db.add_all(roles.values())
    db.flush()

    department = Department(code="ENG", name="Engineering")
    db.add(department)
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
        salary=1000,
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
    db.add_all([manager, employee, hr])
    db.flush()
    department.manager_id = manager.id
    db.commit()

    def override_db():
        yield db

    app.dependency_overrides[get_db] = override_db
    app.dependency_overrides[get_current_user] = lambda: employee
    try:
        with TestClient(app) as client:
            yield client, employee, manager, hr, db
    finally:
        app.dependency_overrides.clear()
        db.close()
        Base.metadata.drop_all(engine)
        engine.dispose()


def _create_draft_and_submit(client):
    """Helper to create a draft and submit it."""
    # Create draft
    draft = client.post(
        "/api/me/leave-requests",
        json={"leave_type": "ANNUAL", "start_date": "2025-01-06", "end_date": "2025-01-06", "reason": "Test"},
    )
    assert draft.status_code == 201
    request_id = draft.json()["id"]

    # Submit
    submit = client.post(f"/api/leave-requests/{request_id}/submit")
    assert submit.status_code == 200
    assert submit.json()["status"] == "PENDING_MANAGER_APPROVAL"
    return request_id


# ---- Notification Tests ----

def test_draft_endpoint_returns_200(leave_notification_api):
    """Test that draft creation endpoint returns 200/201."""
    client, employee, manager, hr, db = leave_notification_api
    response = client.post(
        "/api/me/leave-requests",
        json={"leave_type": "ANNUAL", "start_date": "2025-01-06", "end_date": "2025-01-06", "reason": "Test"},
    )
    assert response.status_code in (200, 201)


def test_manager_is_notified_only_after_leave_is_submitted(leave_notification_api):
    client, _, manager, _, db = leave_notification_api
    draft = client.post(
        "/api/me/leave-requests",
        json={
            "leave_type": "ANNUAL",
            "start_date": "2025-01-06",
            "end_date": "2025-01-06",
        },
    )
    assert draft.status_code == 201
    assert db.query(Notification).filter_by(employee_id=manager.id).count() == 0

    submitted = client.post(f"/api/leave-requests/{draft.json()['id']}/submit")

    assert submitted.status_code == 200
    notifications = db.query(Notification).filter_by(employee_id=manager.id).all()
    assert len(notifications) == 1
    assert notifications[0].title == "Yeni izin talebi onaya girildi"


def test_submit_only_reserves_balance_once(leave_notification_api):
    client, employee, manager, _, db = leave_notification_api
    start_balance = employee.annual_leave_balance
    request_id = _create_draft_and_submit(client)
    notifications = db.query(Notification).filter_by(employee_id=manager.id).count()
    assert employee.annual_leave_balance == start_balance - 1

    repeat = client.post(f"/api/leave-requests/{request_id}/submit")
    assert repeat.status_code == 409
    assert employee.annual_leave_balance == start_balance - 1
    assert db.query(Notification).filter_by(employee_id=manager.id).count() == notifications

    assert client.post(f"/api/leave-requests/{request_id}/cancel").status_code == 200
    assert employee.annual_leave_balance == start_balance


def test_manager_approval_notifies_hr(leave_notification_api):
    client, _, manager, hr, db = leave_notification_api
    request_id = _create_draft_and_submit(client)
    app.dependency_overrides[get_current_user] = lambda: manager
    approve = client.post(
        f"/api/leave-requests/{request_id}/manager-decision",
        json={"decision": "APPROVE", "comment": "Good"},
    )
    assert approve.status_code == 200
    assert approve.json()["status"] == "PENDING_HR_APPROVAL"
    notification = db.query(Notification).filter_by(employee_id=hr.id).one()
    assert notification.title == "Departman yöneticisi onayı"


@pytest.mark.parametrize("additional_role", ["HR", "SYSTEM_ADMIN"])
def test_manager_with_additional_role_can_review_own_department(leave_notification_api, additional_role):
    client, _, manager, _, db = leave_notification_api
    manager.roles.append(db.query(Role).filter_by(name=additional_role).one())
    db.commit()
    request_id = _create_draft_and_submit(client)
    app.dependency_overrides[get_current_user] = lambda: manager

    queue = client.get("/api/manager/leave-requests")

    assert queue.status_code == 200
    assert [item["id"] for item in queue.json()] == [request_id]
    assert queue.json()[0]["department_id"] == manager.department_id
    approved = client.post(f"/api/leave-requests/{request_id}/manager-decision", json={"decision": "APPROVE"})
    assert approved.status_code == 200
    assert approved.json()["status"] == "PENDING_HR_APPROVAL"


def test_draft_submitted_after_transfer_uses_new_department(leave_notification_api):
    client, employee, old_manager, hr, db = leave_notification_api
    draft = client.post(
        "/api/me/leave-requests",
        json={"leave_type": "SICK", "start_date": "2025-01-06", "end_date": "2025-01-06"},
    )
    assert draft.status_code == 201
    assert draft.json()["department_id"] == old_manager.department_id

    new_department = Department(code="OPS", name="Operations")
    db.add(new_department)
    db.commit()
    app.dependency_overrides[get_current_user] = lambda: hr
    transfer = client.patch(
        f"/employees/{employee.id}",
        json={"expected_version": employee.version, "department_id": new_department.id, "reason": "Transfer"},
    )
    assert transfer.status_code == 200
    app.dependency_overrides[get_current_user] = lambda: employee
    submitted = client.post(f"/api/leave-requests/{draft.json()['id']}/submit")

    assert submitted.status_code == 200
    assert submitted.json()["department_id"] == new_department.id
    assert submitted.json()["status"] == "PENDING_HR_APPROVAL"
    app.dependency_overrides[get_current_user] = lambda: old_manager
    queue = client.get("/api/manager/leave-requests")
    assert queue.status_code == 200
    assert queue.json() == []
    assert db.query(Notification).filter_by(employee_id=old_manager.id).count() == 0


def test_hr_decision_endpoint_works(leave_notification_api):
    client, employee, manager, hr, db = leave_notification_api
    request_id = _create_draft_and_submit(client)
    app.dependency_overrides[get_current_user] = lambda: manager
    approve = client.post(
        f"/api/leave-requests/{request_id}/manager-decision",
        json={"decision": "APPROVE", "comment": "Good"},
    )
    assert approve.status_code == 200

    app.dependency_overrides[get_current_user] = lambda: hr
    hr_approve = client.post(
        f"/api/leave-requests/{request_id}/hr-decision",
        json={"decision": "APPROVE", "comment": "Approved"},
    )
    assert hr_approve.status_code == 200
    assert hr_approve.json()["status"] == "APPROVED"
    notification = db.query(Notification).filter_by(employee_id=employee.id).one()
    assert notification.title == "İzin talebi onaylandı"


def test_long_rejection_reason_is_saved_without_overflowing_notification(leave_notification_api):
    client, employee, manager, _, db = leave_notification_api
    request_id = _create_draft_and_submit(client)
    app.dependency_overrides[get_current_user] = lambda: manager
    comment = "ş" * 500
    rejected = client.post(
        f"/api/leave-requests/{request_id}/manager-decision",
        json={"decision": "REJECT", "comment": comment},
    )

    assert rejected.status_code == 200
    assert rejected.json()["manager_comment"] == comment
    notification = db.query(Notification).filter_by(employee_id=employee.id).one()
    assert len(notification.body) == 500
    assert notification.body.endswith("…")
    assert f"Talep ID: {request_id}" in notification.body


def test_cancel_endpoint_returns_200(leave_notification_api):
    """Test that cancel endpoint returns 200."""
    client, employee, manager, hr, db = leave_notification_api
    request_id = _create_draft_and_submit(client)
    cancel = client.post(f"/api/leave-requests/{request_id}/cancel")
    assert cancel.status_code == 200


def test_leave_persistence_after_operations(leave_notification_api):
    """Test that leave requests persist correctly through operations."""
    client, employee, manager, hr, db = leave_notification_api
    # Create and submit
    request_id = _create_draft_and_submit(client)
    # Verify request exists in DB
    req = db.get(LeaveRequest, request_id)
    assert req is not None
    assert req.status == "PENDING_MANAGER_APPROVAL"


def test_notification_tables_exist(leave_notification_api):
    """Test that notification table exists and can be queried."""
    client, employee, manager, hr, db = leave_notification_api
    # The notification table should exist (created via migration)
    # Just verify we can query it
    notif_count = db.query(Notification).count()
    # May be 0 if no notifications created yet, that's OK
    assert notif_count >= 0
