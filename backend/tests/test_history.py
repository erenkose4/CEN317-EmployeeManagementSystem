import os
from datetime import date
from decimal import Decimal

import pytest
from fastapi.testclient import TestClient
from sqlalchemy import create_engine, text
from sqlalchemy.orm import sessionmaker
from sqlalchemy.pool import StaticPool

os.environ.setdefault("DATABASE_URL", "sqlite://")
os.environ.setdefault("SECRET_KEY", "test-only-secret")

from app import salaries
from app.database import Base
from app.deps import get_current_user, get_db
from app.main import app
from app.models import AuditEvent, Department, Role, User
from app.schemas.history import SalaryHistoryItem, CareerHistoryItem


@pytest.fixture
def history_api():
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
    other_employee = User(
        employee_number="E002",
        first_name="Ollie",
        last_name="Other",
        email="other@example.com",
        password_hash="not-used",
        job_title="Operator",
        department_id=other_department.id,
        hire_date=date(2020, 1, 1),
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
        hire_date=date(2020, 1, 1),
        salary=3000,
        roles=[roles["HR"]],
    )
    other_manager = User(
        employee_number="M002",
        first_name="Other",
        last_name="Manager",
        email="other_mgr@example.com",
        password_hash="not-used",
        job_title="Manager",
        department_id=other_department.id,
        hire_date=date(2020, 1, 1),
        salary=2500,
        roles=[roles["DEPARTMENT_MANAGER"]],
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
        salary=5000,
        roles=[roles["SYSTEM_ADMIN"]],
    )
    db.add_all([manager, employee, other_employee, hr, other_manager, admin])
    db.flush()

    # Assign manager to department
    department.manager_id = manager.id

    db.execute(
        text(
            "INSERT INTO salary_history "
            "(employee_id, amount, effective_date, reason, actor_id) "
            "VALUES (:employee_id, :amount, :effective_date, :reason, :actor_id)"
        ),
        {
            "employee_id": employee.id,
            "amount": "1000",
            "effective_date": "2020-01-01",
            "reason": "İşe giriş ücreti",
            "actor_id": manager.id,
        },
    )
    db.execute(
        text(
            "INSERT INTO salary_history "
            "(employee_id, amount, effective_date, reason, actor_id) "
            "VALUES (:employee_id, :amount, :effective_date, :reason, :actor_id)"
        ),
        {
            "employee_id": other_employee.id,
            "amount": "2000",
            "effective_date": "2020-01-01",
            "reason": "İşe giriş ücreti",
            "actor_id": admin.id,
        },
    )
    db.execute(
        text(
            "INSERT INTO salary_history "
            "(employee_id, amount, effective_date, reason, actor_id) "
            "VALUES (:employee_id, :amount, :effective_date, :reason, :actor_id)"
        ),
        {
            "employee_id": other_manager.id,
            "amount": "2500",
            "effective_date": "2020-06-01",
            "reason": "Yeni atama",
            "actor_id": admin.id,
        },
    )
    db.execute(
        text(
            "INSERT INTO career_history "
            "(employee_id, department_id, job_title, effective_date, reason, actor_id) "
            "VALUES (:employee_id, :department_id, :job_title, :effective_date, :reason, :actor_id)"
        ),
        {
            "employee_id": employee.id,
            "department_id": department.id,
            "job_title": "Engineer",
            "effective_date": "2020-01-01",
            "reason": "İşe giriş kaydı",
            "actor_id": manager.id,
        },
    )
    db.execute(
        text(
            "INSERT INTO career_history "
            "(employee_id, department_id, job_title, effective_date, reason, actor_id) "
            "VALUES (:employee_id, :department_id, :job_title, :effective_date, :reason, :actor_id)"
        ),
        {
            "employee_id": other_employee.id,
            "department_id": department.id,
            "job_title": "Engineer",
            "effective_date": "2020-01-01",
            "reason": "İşe giriş kaydı",
            "actor_id": manager.id,
        },
    )
    db.execute(
        text(
            "INSERT INTO career_history "
            "(employee_id, department_id, job_title, effective_date, reason, actor_id) "
            "VALUES (:employee_id, :department_id, :job_title, :effective_date, :reason, :actor_id)"
        ),
        {
            "employee_id": other_manager.id,
            "department_id": other_department.id,
            "job_title": "Senior Developer",
            "effective_date": "2020-06-01",
            "reason": "Yeni atama",
            "actor_id": admin.id,
        },
    )
    db.commit()
    actor = {"user": employee}

    def override_db():
        yield db

    app.dependency_overrides[get_db] = override_db
    app.dependency_overrides[get_current_user] = lambda: actor["user"]
    try:
        with TestClient(app) as client:
            yield client, actor, employee, manager, other_employee, other_manager, hr, admin, db
    finally:
        app.dependency_overrides.clear()
        db.close()
        Base.metadata.drop_all(engine)
        engine.dispose()


def _assert_salary_history(response, expected_total, detail=None):
    assert response.status_code == 200
    data = response.json()
    assert "items" in data
    assert "total" in data
    assert data["total"] == expected_total
    if detail:
        for item in data["items"]:
            assert item["reason"] == detail


def _assert_career_history(response, expected_total, detail=None):
    assert response.status_code == 200
    data = response.json()
    assert "items" in data
    assert "total" in data
    assert data["total"] == expected_total
    if detail:
        for item in data["items"]:
            assert item["reason"] == detail


# ---- Salary History Tests ----

def test_salary_history_hr_can_see_anyone(history_api):
    client, actor, employee, manager, other_employee, other_manager, hr, admin, _db = history_api
    actor["user"] = hr
    response = client.get(f"/history/salary/{employee.id}")
    _assert_salary_history(response, 1)

    actor["user"] = admin
    response = client.get(f"/history/salary/{other_employee.id}")
    _assert_salary_history(response, 1)


def test_hr_can_update_salary_and_employee_can_read_current_amount(history_api, monkeypatch):
    client, actor, employee, _, _, _, hr, _, _ = history_api
    monkeypatch.setattr(salaries, "today", lambda: date(2026, 1, 10))
    actor["user"] = hr
    url = f"/employees/{employee.id}"
    payload = {"expected_version": employee.version, "salary": "1400.50", "reason": " Yıllık zam "}

    response = client.patch(url, json=payload)

    assert response.status_code == 200
    updated_version = response.json()["version"]
    assert updated_version == payload["expected_version"] + 1
    assert "salary" not in response.json()
    history = client.get(f"/history/salary/{employee.id}").json()
    assert Decimal(history["current_salary"]) == Decimal("1400.50")
    new_entry, opening_entry = history["items"]
    assert new_entry["effective_date"] == "2026-01-10"
    assert new_entry["reason"] == "Yıllık zam"
    assert new_entry["actor_id"] == hr.id
    assert Decimal(opening_entry["amount"]) == Decimal("1000")
    assert client.patch(url, json=payload).status_code == 409
    assert client.patch(url, json={**payload, "expected_version": updated_version}).status_code == 200
    assert client.get(f"/history/salary/{employee.id}").json()["total"] == 2

    actor["user"] = employee
    assert Decimal(client.get("/auth/me").json()["salary"]) == Decimal("1400.50")


def test_scheduled_salary_changes_take_effect_on_date(history_api, monkeypatch):
    client, actor, employee, _, _, _, hr, _, _ = history_api
    monkeypatch.setattr(salaries, "today", lambda: date(2026, 1, 10))
    actor["user"] = hr
    url = f"/employees/{employee.id}"
    payload = {"salary_effective_date": "2026-02-01", "reason": "Planlanan zam"}
    for amount in ("1300.25", "1350.50"):
        result = client.patch(url, json={**payload, "expected_version": employee.version, "salary": amount})
        assert result.status_code == 200

    history = client.get(f"/history/salary/{employee.id}").json()
    assert Decimal(history["current_salary"]) == Decimal("1000")
    assert [Decimal(row["amount"]) for row in history["items"]] == [
        Decimal("1350.50"), Decimal("1300.25"), Decimal("1000"),
    ]
    actor["user"] = employee
    assert Decimal(client.get("/auth/me").json()["salary"]) == Decimal("1000")
    monkeypatch.setattr(salaries, "today", lambda: date(2026, 2, 1))
    assert Decimal(client.get("/auth/me").json()["salary"]) == Decimal("1350.50")
    actor["user"] = hr
    assert Decimal(client.get(f"/history/salary/{employee.id}").json()["current_salary"]) == Decimal("1350.50")


def test_hr_and_admin_can_change_employee_salary(history_api):
    client, actor, employee, manager, _, _, hr, admin, _ = history_api
    url = f"/employees/{employee.id}"
    payload = {"expected_version": employee.version, "salary": "1400.00", "reason": "Zam"}
    for user in (employee, manager):
        actor["user"] = user
        assert client.patch(url, json=payload).status_code == 403
    actor["user"] = manager
    assert "salary" not in client.get(url).json()
    actor["user"] = hr
    assert client.get(f"/history/salary/{employee.id}").json()["total"] == 1
    actor["user"] = admin
    assert client.patch(url, json=payload).status_code == 200
    assert client.get(f"/history/salary/{employee.id}").json()["current_salary"] == "1400.00"


@pytest.mark.parametrize("changes", [
    {"salary": None},
    {"salary": "0.00", "reason": "Zam"},
    {"salary": "1400.001", "reason": "Zam"},
    {"salary": "10000000000.00", "reason": "Zam"},
    {"salary": "1400.00", "reason": "  "},
    {"salary": "1400.00", "salary_effective_date": "2019-12-31", "reason": "Zam"},
    {"salary_effective_date": "2026-02-01"},
])
def test_invalid_salary_changes_do_not_create_history(history_api, changes):
    client, actor, employee, _, _, _, hr, _, _ = history_api
    actor["user"] = hr

    response = client.patch(f"/employees/{employee.id}", json={"expected_version": employee.version, **changes})

    assert response.status_code == 422
    assert client.get(f"/history/salary/{employee.id}").json()["total"] == 1


def test_salary_history_employee_no_access(history_api):
    client, actor, employee, manager, other_employee, other_manager, hr, admin, _db = history_api
    actor["user"] = employee
    response = client.get(f"/history/salary/{employee.id}")
    assert response.status_code == 403

    response = client.get(f"/history/salary/{other_employee.id}")
    assert response.status_code == 403


def test_salary_history_manager_no_access(history_api):
    client, actor, employee, manager, other_employee, other_manager, hr, admin, _db = history_api
    actor["user"] = manager
    response = client.get(f"/history/salary/{employee.id}")
    assert response.status_code == 403

    response = client.get(f"/history/salary/{other_employee.id}")
    assert response.status_code == 403


# ---- Career History Tests ----

def test_career_history_employee_own(history_api):
    client, actor, employee, manager, other_employee, other_manager, hr, admin, _db = history_api
    actor["user"] = employee
    response = client.get(f"/history/career/{employee.id}")
    _assert_career_history(response, 1)
    assert any(item["job_title"] == "Engineer" for item in response.json()["items"])


def test_career_history_manager_department(history_api):
    client, actor, employee, manager, other_employee, other_manager, hr, admin, _db = history_api
    actor["user"] = manager
    response = client.get(f"/history/career/{employee.id}")
    _assert_career_history(response, 1)
    assert any(item["job_title"] == "Engineer" for item in response.json()["items"])

    # Manager cannot see employees in other department
    actor["user"] = manager
    response = client.get(f"/history/career/{other_employee.id}")
    assert response.status_code == 403


def test_career_history_manager_not_department_manager(history_api):
    """DEPARTMENT_MANAGER who is not department.manager_id cannot access employees."""
    client, actor, employee, manager, other_employee, other_manager, hr, admin, _db = history_api
    actor["user"] = other_manager
    # other_manager is DEPARTMENT_MANAGER but not assigned as manager_id for OPS department
    # Should not be able to access other_employee (in OPS department)
    response = client.get(f"/history/career/{other_employee.id}")
    assert response.status_code == 403

    # other_manager cannot access employee either (different department)
    response = client.get(f"/history/career/{employee.id}")
    assert response.status_code == 403


def test_career_history_hr_all(history_api):
    client, actor, employee, manager, other_employee, other_manager, hr, admin, _db = history_api
    actor["user"] = hr
    response = client.get(f"/history/career/{employee.id}")
    _assert_career_history(response, 1)

    response = client.get(f"/history/career/{other_employee.id}")
    _assert_career_history(response, 1)


def test_career_history_admin_all(history_api):
    client, actor, employee, manager, other_employee, other_manager, hr, admin, _db = history_api
    actor["user"] = admin
    response = client.get(f"/history/career/{employee.id}")
    _assert_career_history(response, 1)

    response = client.get(f"/history/career/{other_employee.id}")
    _assert_career_history(response, 1)


def test_career_history_employee_no_access(history_api):
    client, actor, employee, manager, other_employee, other_manager, hr, admin, _db = history_api
    actor["user"] = employee
    response = client.get(f"/history/career/{other_employee.id}")
    assert response.status_code == 403


def test_career_history_nonexistent_employee(history_api):
    client, actor, employee, manager, other_employee, other_manager, hr, admin, _db = history_api
    actor["user"] = hr
    response = client.get("/history/career/9999")
    assert response.status_code == 404

    actor["user"] = admin
    response = client.get("/history/salary/9999")
    assert response.status_code == 404


def test_audit_history_is_restricted_to_hr_and_admin(history_api):
    client, actor, employee, manager, _, _, hr, admin, db = history_api
    assert client.get("/history/audit").status_code == 403
    actor["user"] = manager
    assert client.get("/history/audit").status_code == 403
    actor["user"] = hr
    assert client.get("/history/audit").status_code == 200
    actor["user"] = admin
    assert client.get("/history/audit").status_code == 200


def test_audit_history_filters_paginates_and_omits_sensitive_fields(history_api):
    client, actor, employee, manager, _, _, hr, admin, db = history_api
    db.add_all([
        AuditEvent(actor_id=manager.id, category="EMPLOYEE", action="CREATED", subject_id=employee.id,
                   description="Çalışan kaydı oluşturuldu"),
        AuditEvent(actor_id=admin.id, category="AUTH", action="LOGIN", subject_id=admin.id,
                   description="Kullanıcı oturum açtı"),
        AuditEvent(actor_id=manager.id, category="EMPLOYEE", action="UPDATED", subject_id=employee.id,
                   description="Çalışan kaydı güncellendi"),
    ])
    db.commit()
    actor["user"] = hr

    page = client.get("/history/audit?category=employee&subject_id=" + str(employee.id) + "&limit=1&offset=1")
    assert page.status_code == 200
    result = page.json()
    assert result["total"] == 2
    assert result["limit"] == 1 and result["offset"] == 1
    assert result["items"][0]["action"] == "CREATED"
    assert not {"password", "password_hash", "salary", "amount"}.intersection(result["items"][0])

    filtered = client.get("/history/audit?category=AUTH&action=LOGIN&actor_id=" + str(admin.id))
    assert filtered.json()["total"] == 1
    empty = client.get("/history/audit?category=UNKNOWN")
    assert empty.status_code == 200
    assert empty.json()["items"] == [] and empty.json()["total"] == 0


def test_audit_history_validates_filters_and_pagination(history_api):
    client, actor, _, _, _, _, hr, _, _ = history_api
    actor["user"] = hr
    assert client.get("/history/audit?limit=0").status_code == 422
    assert client.get("/history/audit?limit=101").status_code == 422
    assert client.get("/history/audit?actor_id=0").status_code == 422
    assert client.get("/history/audit?from_date=2025-02-01&to_date=2025-01-01").status_code == 422
