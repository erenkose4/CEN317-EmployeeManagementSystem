"""Create or reset demo accounts in the local EMS database."""

import os
import sys
from datetime import date
from pathlib import Path

from dotenv import dotenv_values
from sqlalchemy import func, text

ROOT = Path(__file__).resolve().parents[1]
for key, value in dotenv_values(ROOT / ".env").items():
    if value is not None:
        os.environ.setdefault(key, value)
if "SECRET_KEY" not in os.environ and "EMS_SECRET_KEY" in os.environ:
    os.environ["SECRET_KEY"] = os.environ["EMS_SECRET_KEY"]

sys.path.insert(0, str(ROOT / "backend"))

from app.core.security import hash_password  # noqa: E402
from app.database import SessionLocal  # noqa: E402
from app.models import Department, Role, SalaryHistory, User  # noqa: E402

DEMO_PASSWORD = "Demo123!"
DEMO_EMAILS = {
    "admin@demo.example",
    "hr@demo.example",
    "manager@demo.example",
    "employee@demo.example",
}


def main() -> None:
    db = SessionLocal()
    try:
        database_name = db.execute(text("SELECT current_database()")).scalar_one()
        # Render may name the database e.g. ems_4qj0; render_database.sh passes that name explicitly.
        if database_name != os.environ.get("EMS_SEED_DATABASE", "ems"):
            raise RuntimeError(f"Refusing to seed unexpected database: {database_name}")

        employee_count = db.query(User.id).count()
        demo_users = (
            db.query(User)
            .filter(func.lower(User.email).in_(DEMO_EMAILS))
            .all()
        )
        if demo_users:
            users_by_email = {user.email.lower(): user for user in demo_users}
            if set(users_by_email) != DEMO_EMAILS:
                raise RuntimeError(
                    "Refusing to reset demo passwords: all four demo accounts must exist"
                )
            for user in demo_users:
                user.password_hash = hash_password(DEMO_PASSWORD)
                user.auth_version += 1
            db.commit()
            print("Demo account passwords set:")
            for email in sorted(DEMO_EMAILS):
                print(f"{email}\t{DEMO_PASSWORD}")
            return

        if employee_count:
            raise RuntimeError(
                f"Refusing to add demo users: {employee_count} employee account(s) already exist"
            )

        roles = {role.name: role for role in db.query(Role).all()}
        required_roles = {"EMPLOYEE", "HR", "DEPARTMENT_MANAGER", "SYSTEM_ADMIN"}
        if not required_roles.issubset(roles):
            raise RuntimeError("Required roles are missing; apply database migrations first")

        engineering = Department(code="DEMO_ENG", name="Demo Engineering")
        people = Department(code="DEMO_HR", name="Demo People Operations")
        db.add_all((engineering, people))
        db.flush()

        definitions = [
            ("admin@demo.example", "Demo", "Admin", "System Administrator", engineering.id,
             {"EMPLOYEE", "SYSTEM_ADMIN"}),
            ("hr@demo.example", "Hana", "HR", "HR Specialist", people.id, {"EMPLOYEE", "HR"}),
            ("manager@demo.example", "Mert", "Manager", "Engineering Manager", engineering.id,
             {"EMPLOYEE", "DEPARTMENT_MANAGER"}),
            ("employee@demo.example", "Eda", "Employee", "Software Engineer", engineering.id,
             {"EMPLOYEE"}),
        ]
        credentials = []
        users = []
        for index, (email, first_name, last_name, job_title, department_id, role_names) in enumerate(definitions, 1):
            user = User(
                employee_number=f"DEMO{index:03d}",
                first_name=first_name,
                last_name=last_name,
                email=email,
                password_hash=hash_password(DEMO_PASSWORD),
                job_title=job_title,
                department_id=department_id,
                hire_date=date(2024, 1, 1),
                salary=None if "SYSTEM_ADMIN" in role_names else 50000 + index * 1000,
                annual_leave_balance=0 if "SYSTEM_ADMIN" in role_names else 14,
                roles=[roles[name] for name in role_names],
            )
            db.add(user)
            users.append(user)
            credentials.append((email, DEMO_PASSWORD))

        db.flush()
        engineering.manager_id = users[2].id
        db.add_all([
            SalaryHistory(
                employee_id=user.id,
                amount=user.salary,
                effective_date=user.hire_date,
                reason="İşe giriş ücreti",
            )
            for user in users if not user.has_role("SYSTEM_ADMIN")
        ])
        db.commit()

        print("Demo accounts added:")
        for email, password in credentials:
            print(f"{email}\t{password}")
    except Exception:
        db.rollback()
        raise
    finally:
        db.close()


if __name__ == "__main__":
    main()
