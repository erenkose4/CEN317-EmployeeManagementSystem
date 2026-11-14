from sqlalchemy import BigInteger, Column, Date, DateTime, ForeignKey, Integer, Numeric, String, text
from sqlalchemy.types import TypeEngine

from app.database import Base


PRIMARY_KEY_TYPE: TypeEngine = BigInteger().with_variant(Integer, "sqlite")


class SalaryHistory(Base):
    __tablename__ = "salary_history"

    id = Column(PRIMARY_KEY_TYPE, primary_key=True)
    employee_id = Column(
        BigInteger,
        ForeignKey("employees.id", ondelete="RESTRICT"),
        nullable=False,
    )
    amount = Column(Numeric(12, 2), nullable=False)
    effective_date = Column(Date, nullable=False)
    reason = Column(String(500), nullable=False)
    actor_id = Column(BigInteger, ForeignKey("employees.id"), nullable=True)
    created_at = Column(
        DateTime(timezone=True), nullable=False, server_default=text("CURRENT_TIMESTAMP")
    )


class CareerHistory(Base):
    __tablename__ = "career_history"

    id = Column(PRIMARY_KEY_TYPE, primary_key=True)
    employee_id = Column(
        BigInteger,
        ForeignKey("employees.id", ondelete="RESTRICT"),
        nullable=False,
    )
    department_id = Column(
        BigInteger,
        ForeignKey("departments.id", ondelete="RESTRICT"),
        nullable=False,
    )
    job_title = Column(String(100), nullable=False)
    effective_date = Column(Date, nullable=False)
    reason = Column(String(500), nullable=False)
    actor_id = Column(BigInteger, ForeignKey("employees.id"), nullable=True)
    created_at = Column(
        DateTime(timezone=True), nullable=False, server_default=text("CURRENT_TIMESTAMP")
    )


class AuditEvent(Base):
    __tablename__ = "audit_events"

    id = Column(PRIMARY_KEY_TYPE, primary_key=True)
    actor_id = Column(BigInteger, ForeignKey("employees.id"), nullable=True)
    category = Column(String(30), nullable=False)
    action = Column(String(80), nullable=False)
    subject_id = Column(BigInteger, nullable=True)
    description = Column(String(500), nullable=False)
    created_at = Column(
        DateTime(timezone=True), nullable=False, server_default=text("CURRENT_TIMESTAMP")
    )
