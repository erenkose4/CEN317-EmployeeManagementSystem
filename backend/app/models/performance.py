from sqlalchemy import (
    BigInteger,
    CheckConstraint,
    Column,
    Date,
    DateTime,
    ForeignKey,
    Integer,
    String,
    UniqueConstraint,
    func,
    text,
)
from sqlalchemy.orm import relationship
from sqlalchemy.types import TypeEngine

from app.database import Base


PRIMARY_KEY_TYPE: TypeEngine = BigInteger().with_variant(Integer, "sqlite")


class ReviewCycle(Base):
    __tablename__ = "review_cycles"
    __table_args__ = (
        UniqueConstraint("period_year", "period_type", name="uq_review_cycle_period"),
        CheckConstraint("period_year BETWEEN 2000 AND 2100", name="ck_review_cycle_year"),
        CheckConstraint(
            "period_type IN ('Q1', 'Q2', 'Q3', 'Q4', 'ANNUAL')",
            name="ck_review_cycle_type",
        ),
        CheckConstraint("status IN ('OPEN', 'CLOSED')", name="ck_review_cycle_status"),
    )

    id = Column(PRIMARY_KEY_TYPE, primary_key=True)
    period_year = Column(Integer, nullable=False)
    period_type = Column(String(10), nullable=False)
    due_date = Column(Date, nullable=False)
    status = Column(String(10), nullable=False, server_default="OPEN")
    actor_id = Column(BigInteger, ForeignKey("employees.id"), nullable=False)
    created_at = Column(
        DateTime(timezone=True), nullable=False, server_default=text("CURRENT_TIMESTAMP")
    )


class PerformanceRecord(Base):
    __tablename__ = "performance_records"
    __table_args__ = (
        UniqueConstraint(
            "employee_id",
            "period_year",
            "period_type",
            name="uq_performance_employee_period",
        ),
        CheckConstraint("period_year BETWEEN 2000 AND 2100", name="ck_performance_year"),
        CheckConstraint(
            "period_type IN ('Q1', 'Q2', 'Q3', 'Q4', 'ANNUAL')",
            name="ck_performance_period",
        ),
        CheckConstraint("quality_score BETWEEN 1 AND 5", name="ck_performance_quality"),
        CheckConstraint(
            "productivity_score BETWEEN 1 AND 5",
            name="ck_performance_productivity",
        ),
        CheckConstraint("teamwork_score BETWEEN 1 AND 5", name="ck_performance_teamwork"),
        CheckConstraint(
            "communication_score BETWEEN 1 AND 5",
            name="ck_performance_communication",
        ),
        CheckConstraint(
            "initiative_score BETWEEN 1 AND 5",
            name="ck_performance_initiative",
        ),
        CheckConstraint("reviewer_id <> employee_id", name="ck_performance_no_self_review"),
        CheckConstraint(
            "review_status IN ('DRAFT', 'PUBLISHED')",
            name="ck_performance_review_status",
        ),
    )

    id = Column(PRIMARY_KEY_TYPE, primary_key=True)
    employee_id = Column(BigInteger, ForeignKey("employees.id", ondelete="RESTRICT"), nullable=False)
    reviewer_id = Column(BigInteger, ForeignKey("employees.id", ondelete="RESTRICT"), nullable=False)
    period_year = Column(Integer, nullable=False)
    period_type = Column(String(10), nullable=False)
    quality_score = Column(Integer, nullable=False)
    productivity_score = Column(Integer, nullable=False)
    teamwork_score = Column(Integer, nullable=False)
    communication_score = Column(Integer, nullable=False)
    initiative_score = Column(Integer, nullable=False)
    comments = Column(String(2000))
    created_at = Column(
        DateTime(timezone=True), nullable=False, server_default=text("CURRENT_TIMESTAMP")
    )
    updated_at = Column(
        DateTime(timezone=True),
        nullable=False,
        server_default=text("CURRENT_TIMESTAMP"),
        onupdate=func.now(),
    )
    version = Column(BigInteger, nullable=False, server_default="0")
    review_status = Column(String(15), nullable=False, server_default="PUBLISHED")
    goals = Column(String(2000), nullable=False, server_default="")
    department_id = Column(
        BigInteger,
        ForeignKey("departments.id", ondelete="RESTRICT"),
        nullable=False,
    )

    employee = relationship("User", foreign_keys=[employee_id])
    reviewer = relationship("User", foreign_keys=[reviewer_id])

    __mapper_args__ = {
        "version_id_col": version,
        "version_id_generator": lambda current: 0 if current is None else current + 1,
    }
