"""Seed first-run demo accounts into an empty local EMS database."""

import os
import secrets
import sys
from datetime import date
from pathlib import Path

from dotenv import dotenv_values

ROOT = Path(__file__).resolve().parents[1]
for key, value in dotenv_values(ROOT / ".env").items():
    if value is not None:
        os.environ.setdefault(key, value)
if "SECRET_KEY" not in os.environ and "EMS_SECRET_KEY" in os.environ:
    os.environ["SECRET_KEY"] = os.environ["EMS_SECRET_KEY"]

sys.path.insert(0, str(ROOT / "backend"))

from sqlalchemy import text  # noqa: E402

from app.core.security import hash_password  # noqa: E402
from app.database import SessionLocal  # noqa: E402
from app.models import Department, Role, User  # noqa: E402


def main() -> None:
    db = SessionLocal()
    try:
        database_name = db.execute(text("SELECT current_database()")).scalar_one()
        if database_name != "ems":
            raise RuntimeError(f"Refusing to seed unexpected database: {database_name}")
        employee_count = db.query(User.id).count()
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
            password = secrets.token_urlsafe(18)
            user = User(
                employee_number=f"DEMO{index:03d}",
                first_name=first_name,
                last_name=last_name,
                email=email,
                password_hash=hash_password(password),
                job_title=job_title,
                department_id=department_id,
                hire_date=date(2024, 1, 1),
                salary=50000 + index * 1000,
                annual_leave_balance=14,
                roles=[roles[name] for name in role_names],
            )
            db.add(user)
            users.append(user)
            credentials.append((email, password))

        db.flush()
        engineering.manager_id = users[2].id
        db.commit()

        print("Demo accounts added. Save these generated passwords now:")
        for email, password in credentials:
            print(f"{email}\t{password}")
    except Exception:
        db.rollback()
        raise
    finally:
        db.close()


if __name__ == "__main__":
    main()
