import os
from datetime import datetime, timezone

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
from app.models import Department, Notification, Role, User
from app.schemas.notification import NotificationOut, NotificationUnreadOut


@pytest.fixture
def notification_api():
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
        hire_date=datetime(2020, 1, 1).date(),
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
        hire_date=datetime(2020, 1, 1).date(),
        salary=1000,
        roles=[roles["EMPLOYEE"]],
    )
    other_employee = User(
        employee_number="E002",
        first_name="Ollie",
        last_name="Other",
        email="other@example.com",
        password_hash="not-used",
        job_title="Operator",
        department_id=other_department.id,
        hire_date=datetime(2020, 1, 1).date(),
        salary=2000,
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
        hire_date=datetime(2020, 1, 1).date(),
        salary=3000,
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
        hire_date=datetime(2020, 1, 1).date(),
        salary=5000,
        roles=[roles["SYSTEM_ADMIN"]],
    )
    db.add_all([manager, employee, other_employee, hr, admin])
    db.flush()

    # Create notifications for employee (E001)
    notif1 = Notification(
        employee_id=employee.id, title="Yeni görev ataması", body="Yeni projeye atanmışsınız"
    )
    notif2 = Notification(
        employee_id=employee.id,
        title="Bildirim okunmadı",
        body="Sistem bildirimi",
    )
    notif3 = Notification(
        employee_id=other_employee.id,
        title="Departman değişikliği",
        body="Yeni departmana taşınmışsınız",
    )
    db.add_all([notif1, notif2, notif3])
    db.commit()
    actor = {"user": employee}

    def override_db():
        yield db

    app.dependency_overrides[get_db] = override_db
    app.dependency_overrides[get_current_user] = lambda: actor["user"]
    try:
        with TestClient(app) as client:
            yield client, actor, employee, manager, other_employee, hr, admin, db
    finally:
        app.dependency_overrides.clear()
        db.close()
        Base.metadata.drop_all(engine)
        engine.dispose()


def test_get_notifications_with_unread_first(notification_api):
    client, _, employee, _, _, _, _, db = notification_api
    db.get(Notification, 1).read_at = datetime(2025, 1, 1, tzinfo=timezone.utc)
    newer_read = Notification(
        employee_id=employee.id,
        title="Okunan son bildirim",
        body="Sistem bildirimi",
        read_at=datetime(2025, 1, 2, tzinfo=timezone.utc),
    )
    db.add(newer_read)
    db.commit()

    response = client.get("/notifications/me")
    assert response.status_code == 200
    assert [item["id"] for item in response.json()] == [2, newer_read.id, 1]


def test_mark_notification_read_owner(notification_api):
    client, actor, employee, manager, other_employee, hr, admin, _db = notification_api
    actor["user"] = employee
    # Mark first notification as read
    notif_id = 1  # First created notification
    response = client.patch(f"/notifications/{notif_id}/read")
    assert response.status_code == 200
    data = response.json()
    assert data["read_at"] is not None


def test_mark_notification_read_other_user_404(notification_api):
    client, actor, employee, manager, other_employee, hr, admin, _db = notification_api
    actor["user"] = other_employee
    # Try to mark employee's notification as read
    response = client.patch("/notifications/1/read")
    assert response.status_code == 404


def test_mark_notification_read_nonexistent_404(notification_api):
    client, actor, employee, manager, other_employee, hr, admin, _db = notification_api
    actor["user"] = employee
    response = client.patch("/notifications/9999/read")
    assert response.status_code == 404
