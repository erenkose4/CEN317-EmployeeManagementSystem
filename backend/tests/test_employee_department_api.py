from datetime import date
from decimal import Decimal

import pytest
from fastapi.testclient import TestClient
from sqlalchemy import create_engine
from sqlalchemy import text
from sqlalchemy.orm import sessionmaker
from sqlalchemy.pool import StaticPool

from app.core.security import create_access_token, hash_password
from app.database import Base
from app.deps import get_db
from app.main import app
from app.models import AuditEvent, CareerHistory, Department, Role, SalaryHistory, User


@pytest.fixture
def api():
    engine = create_engine(
        "sqlite://",
        connect_args={"check_same_thread": False},
        poolclass=StaticPool,
    )
    Base.metadata.create_all(bind=engine)
    with engine.begin() as connection:
        connection.execute(
            text(
                "CREATE TABLE leave_requests "
                "(employee_id INTEGER, status VARCHAR(30), end_date DATE)"
            )
        )
    test_session = sessionmaker(autocommit=False, autoflush=False, bind=engine)

    with test_session() as db:
        admin_role = Role(name="SYSTEM_ADMIN", description="Admin")
        hr_role = Role(name="HR", description="HR")
        employee_role = Role(name="EMPLOYEE", description="Employee")
        department_manager_role = Role(
            name="DEPARTMENT_MANAGER",
            description="Manager",
        )
        department = Department(code="ENG", name="Engineering")
        db.add_all(
            [admin_role, hr_role, employee_role, department_manager_role, department]
        )
        db.flush()

        admin = User(
            employee_number="E0001",
            email="admin@example.com",
            password_hash=hash_password("admin-pass"),
            first_name="Admin",
            last_name="User",
            job_title="System Admin",
            department_id=department.id,
            hire_date=date(2024, 1, 1),
            salary=Decimal("1000.00"),
            roles=[admin_role, employee_role],
        )
        hr_user = User(
            employee_number="E0002",
            email="hr@example.com",
            password_hash=hash_password("hr-pass"),
            first_name="HR",
            last_name="User",
            job_title="HR Specialist",
            department_id=department.id,
            hire_date=date(2024, 1, 1),
            salary=Decimal("1000.00"),
            roles=[hr_role, employee_role],
        )
        employee = User(
            employee_number="E0003",
            email="employee@example.com",
            password_hash=hash_password("employee-pass"),
            first_name="Employee",
            last_name="User",
            job_title="Engineer",
            department_id=department.id,
            hire_date=date(2024, 1, 1),
            salary=Decimal("1000.00"),
            roles=[employee_role],
        )
        db.add_all([admin, hr_user, employee])
        db.flush()
        department.manager_id = None
        identities = {
            "admin": admin.id,
            "hr": hr_user.id,
            "employee": employee.id,
        }
        department_id = department.id
        employee_role_id = employee_role.id
        db.commit()

    def override_get_db():
        with test_session() as db:
            yield db

    app.dependency_overrides[get_db] = override_get_db
    tokens = {
        name: create_access_token(
            {"sub": str(employee_id), "auth_version": 0}
        )
        for name, employee_id in identities.items()
    }

    try:
        yield (
            TestClient(app),
            tokens,
            identities,
            department_id,
            employee_role_id,
            test_session,
        )
    finally:
        app.dependency_overrides.pop(get_db, None)
        Base.metadata.drop_all(bind=engine)
        engine.dispose()


def auth(token: str) -> dict[str, str]:
    return {"Authorization": f"Bearer {token}"}


def test_employee_access_is_limited_and_hr_can_list(api):
    client, tokens, identities, _, _, _ = api

    own_profile = client.get(
        f"/employees/{identities['employee']}",
        headers=auth(tokens["employee"]),
    )
    other_profile = client.get(
        f"/employees/{identities['admin']}",
        headers=auth(tokens["employee"]),
    )
    employee_list = client.get("/employees/", headers=auth(tokens["hr"]))

    assert own_profile.status_code == 200
    assert "password_hash" not in own_profile.json()
    assert "salary" not in own_profile.json()
    assert own_profile.json()["roles"][0]["name"] == "EMPLOYEE"
    assert other_profile.status_code == 403
    assert employee_list.status_code == 200
    assert len(employee_list.json()) == 3


def test_admin_can_create_update_and_deactivate_employee(api):
    client, tokens, _, department_id, _, test_session = api
    hr_auth = auth(tokens["hr"])
    admin_auth = auth(tokens["admin"])

    created = client.post(
        "/employees/",
        headers=hr_auth,
        json={
            "employee_number": "E0004",
            "email": "new@example.com",
            "password": "secure-pass",
            "first_name": "New",
            "last_name": "Employee",
            "job_title": "Engineer",
            "department_id": department_id,
            "hire_date": "2025-01-15",
            "salary": "1500.00",
        },
    )

    assert created.status_code == 201
    employee_id = created.json()["id"]
    assert "password_hash" not in created.json()

    updated = client.patch(
        f"/employees/{employee_id}",
        headers=hr_auth,
        json={
            "first_name": "Updated",
            "job_title": "Senior Engineer",
            "reason": "Promotion",
            "expected_version": created.json()["version"],
        },
    )
    stale_update = client.patch(
        f"/employees/{employee_id}",
        headers=hr_auth,
        json={"first_name": "Stale", "expected_version": created.json()["version"]},
    )
    deactivated = client.delete(
        f"/employees/{employee_id}",
        headers=admin_auth,
    )
    employee_list = client.get("/employees/", headers=auth(tokens["hr"]))

    assert updated.status_code == 200
    assert updated.json()["full_name"] == "Updated Employee"
    assert stale_update.status_code == 409
    assert deactivated.status_code == 204
    assert all(item["id"] != employee_id for item in employee_list.json())
    with test_session() as db:
        assert db.query(SalaryHistory).filter_by(employee_id=employee_id).count() == 1
        assert db.query(CareerHistory).filter_by(employee_id=employee_id).count() == 2
        assert (
            db.query(AuditEvent)
            .filter_by(subject_id=employee_id, category="EMPLOYEE")
            .count()
            == 3
        )


def test_department_crud_uses_schema_fields_and_hr_permissions(api):
    client, tokens, _, _, _, test_session = api
    hr_auth = auth(tokens["hr"])

    listed = client.get("/departments/", headers=hr_auth)
    duplicate = client.post(
        "/departments/",
        headers=hr_auth,
        json={"code": "ENG", "name": "Engineering"},
    )
    created = client.post(
        "/departments/",
        headers=hr_auth,
        json={"code": "FIN", "name": "Finance", "description": "Finance team"},
    )

    assert duplicate.status_code == 409
    assert listed.status_code == 200
    assert listed.json()[0].keys() == {"id", "code", "name"}
    assert created.status_code == 201

    department_id = created.json()["id"]
    updated = client.patch(
        f"/departments/{department_id}",
        headers=hr_auth,
        json={"name": "Accounting", "expected_version": created.json()["version"]},
    )
    stale_update = client.patch(
        f"/departments/{department_id}",
        headers=hr_auth,
        json={"name": "Stale", "expected_version": created.json()["version"]},
    )
    deleted = client.delete(
        f"/departments/{department_id}",
        headers=hr_auth,
    )

    assert updated.status_code == 200
    assert updated.json()["name"] == "Accounting"
    assert stale_update.status_code == 409
    assert deleted.status_code == 405
    with test_session() as db:
        assert (
            db.query(AuditEvent)
            .filter_by(subject_id=department_id, category="DEPARTMENT")
            .count()
            == 2
        )


def test_json_login_accepts_spring_bcrypt_hash_and_writes_audit(api):
    client, _, identities, _, _, test_session = api

    response = client.post(
        "/auth/login/json",
        json={"email": "hr@example.com", "password": "hr-pass"},
    )

    assert response.status_code == 200
    assert response.json()["token_type"] == "bearer"
    with test_session() as db:
        assert (
            db.query(AuditEvent)
            .filter_by(actor_id=identities["hr"], action="LOGIN")
            .count()
            == 1
        )


def test_logout_invalidates_token_and_audits_event(api):
    client, tokens, identities, _, _, test_session = api
    employee_auth = auth(tokens["employee"])

    response = client.post("/auth/logout", headers=employee_auth)
    profile = client.get("/auth/me", headers=employee_auth)

    assert response.status_code == 204
    assert profile.status_code == 401
    with test_session() as db:
        assert (
            db.query(AuditEvent)
            .filter_by(actor_id=identities["employee"], action="LOGOUT")
            .count()
            == 1
        )


def test_department_transfer_is_blocked_by_pending_leave(api):
    client, tokens, identities, department_id, _, test_session = api
    hr_auth = auth(tokens["hr"])
    new_department = client.post(
        "/departments/",
        headers=hr_auth,
        json={"code": "OPS", "name": "Operations"},
    )
    assert new_department.status_code == 201
    with test_session() as db:
        db.execute(
            text(
                "INSERT INTO leave_requests (employee_id, status, end_date) "
                "VALUES (:employee_id, :status, :end_date)"
            ),
            {
                "employee_id": identities["employee"],
                "status": "PENDING_MANAGER_APPROVAL",
                "end_date": date(2027, 1, 1),
            },
        )
        db.commit()

    response = client.patch(
        f"/employees/{identities['employee']}",
        headers=hr_auth,
        json={
            "expected_version": 0,
            "department_id": new_department.json()["id"],
            "reason": "Transfer",
        },
    )

    assert department_id != new_department.json()["id"]
    assert response.status_code == 409


def test_orm_maps_existing_schema_without_legacy_users_table():
    assert {
        "employees",
        "roles",
        "employee_roles",
        "departments",
        "salary_history",
        "career_history",
        "audit_events",
    }.issubset(Base.metadata.tables)
    assert "users" not in Base.metadata.tables
