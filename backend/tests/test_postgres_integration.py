"""Integration checks for an already migrated, disposable PostgreSQL test database.

Set POSTGRES_INTEGRATION_DATABASE_URL to an ems_app URL for an ems_test_* database.
"""

import os
import uuid
from datetime import date
from decimal import Decimal
from io import BytesIO

import pytest
from fastapi.testclient import TestClient
from openpyxl import load_workbook
from sqlalchemy import create_engine, text
from sqlalchemy.orm import Session

os.environ.setdefault("DATABASE_URL", "sqlite://")
os.environ.setdefault("SECRET_KEY", "test-only-secret")

from app.deps import get_current_user, get_db  # noqa: E402
from app.main import app  # noqa: E402
from app.models import Department, PerformanceRecord, ReviewCycle, Role, User  # noqa: E402
from app.ledger import set_ledger_operation  # noqa: E402

POSTGRES_URL = os.getenv("POSTGRES_INTEGRATION_DATABASE_URL")
pytestmark = pytest.mark.skipif(not POSTGRES_URL, reason="POSTGRES_INTEGRATION_DATABASE_URL is not set")


@pytest.fixture(scope="module")
def pg_engine():
    engine = create_engine(POSTGRES_URL, pool_pre_ping=True)
    try:
        with engine.connect() as connection:
            assert connection.dialect.name == "postgresql"
            migrated_objects = connection.execute(text(
                "SELECT to_regclass('public.leave_balance_entries') IS NOT NULL "
                "AND to_regclass('public.audit_events') IS NOT NULL "
                "AND to_regclass('public.performance_records') IS NOT NULL "
                "AND to_regclass('public.review_cycles') IS NOT NULL"
            )).scalar_one()
            assert migrated_objects
        yield engine
    finally:
        engine.dispose()


@pytest.fixture
def pg_db(pg_engine):
    connection = pg_engine.connect()
    transaction = connection.begin()
    db = Session(bind=connection, join_transaction_mode="create_savepoint", expire_on_commit=False)
    try:
        yield db
    finally:
        db.close()
        transaction.rollback()
        connection.close()


def _seed_users(db):
    suffix = uuid.uuid4().hex[:10].upper()
    roles = {role.name: role for role in db.query(Role).filter(
        Role.name.in_(("EMPLOYEE", "HR", "SYSTEM_ADMIN"))
    ).all()}
    department = Department(code=f"PG{suffix}", name=f"PG Test {suffix}")
    db.add(department)
    db.flush()
    hr_admin = User(
        employee_number=f"PH{suffix}", first_name="PG", last_name="Auditor",
        email=f"pg-hr-{suffix}@example.test", password_hash="test-hash", job_title="HR",
        department_id=department.id, hire_date=date(2020, 1, 1), salary=Decimal("1000"),
        annual_leave_balance=5, roles=[roles["EMPLOYEE"], roles["HR"], roles["SYSTEM_ADMIN"]],
    )
    employee = User(
        employee_number=f"PE{suffix}", first_name="PG", last_name="Employee",
        email=f"pg-employee-{suffix}@example.test", password_hash="test-hash", job_title="Engineer",
        department_id=department.id, hire_date=date(2020, 1, 1), salary=Decimal("1000"),
        annual_leave_balance=5, roles=[roles["EMPLOYEE"]],
    )
    db.add_all((hr_admin, employee))
    db.flush()
    return department, hr_admin, employee


def test_postgres_ledger_records_actor_and_operation_and_rolls_back(pg_db):
    _, actor, employee = _seed_users(pg_db)
    starting_balance = employee.annual_leave_balance
    rollback_scope = pg_db.begin_nested()
    set_ledger_operation(pg_db, actor.id, "PG_INTEGRATION_TEST")
    pg_db.execute(text("UPDATE employees SET annual_leave_balance = annual_leave_balance + 2 WHERE id=:id"),
                  {"id": employee.id})
    entry = pg_db.execute(text(
        "SELECT delta, balance_after, actor_id, operation FROM leave_balance_entries "
        "WHERE employee_id=:id AND entry_type='CHANGE' ORDER BY id DESC LIMIT 1"
    ), {"id": employee.id}).one()
    assert tuple(entry) == (2, starting_balance + 2, actor.id, "PG_INTEGRATION_TEST")

    rollback_scope.rollback()
    pg_db.expire_all()
    assert pg_db.get(User, employee.id).annual_leave_balance == starting_balance
    assert pg_db.execute(text(
        "SELECT count(*) FROM leave_balance_entries WHERE employee_id=:id AND entry_type='CHANGE'"
    ), {"id": employee.id}).scalar_one() == 0


def test_postgres_report_csv_and_xlsx_exports(pg_db):
    department, hr_admin, employee = _seed_users(pg_db)
    pg_db.add(ReviewCycle(period_year=2099, period_type="Q3", due_date=date(2099, 12, 31),
                          status="OPEN", actor_id=hr_admin.id))
    pg_db.flush()
    pg_db.add(PerformanceRecord(
        employee_id=employee.id, reviewer_id=hr_admin.id, department_id=department.id,
        period_year=2099, period_type="Q3", quality_score=5, productivity_score=4,
        teamwork_score=3, communication_score=2, initiative_score=1,
        review_status="PUBLISHED", goals="", comments=None,
    ))
    pg_db.flush()

    def override_db():
        yield pg_db

    app.dependency_overrides[get_db] = override_db
    app.dependency_overrides[get_current_user] = lambda: hr_admin
    try:
        with TestClient(app) as client:
            params = {"year": 2099, "period": "Q3", "department_id": department.id}
            csv_response = client.get("/reports/performance/export.csv", params=params)
            assert csv_response.status_code == 200
            assert "2099,Q3" in csv_response.text
            assert ",1,5.0,4.0,3.0,2.0,1.0,60.0" in csv_response.text

            xlsx_response = client.get("/reports/performance/export.xlsx", params=params)
            assert xlsx_response.status_code == 200
            sheet = load_workbook(BytesIO(xlsx_response.content), read_only=True).active
            rows = list(sheet.values)
            assert rows[1][0:4] == (2099, "Q3", department.id, 1)
            assert rows[1][-1] == 60
    finally:
        app.dependency_overrides.clear()
