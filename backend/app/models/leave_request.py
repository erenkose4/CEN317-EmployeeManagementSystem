from sqlalchemy import BigInteger, Column, Date, DateTime, ForeignKey, Integer, String, text
from sqlalchemy.orm import relationship
from sqlalchemy.types import TypeEngine

from app.database import Base


PRIMARY_KEY_TYPE: TypeEngine = BigInteger().with_variant(Integer, "sqlite")


class LeaveRequest(Base):
    __tablename__ = "leave_requests"

    id = Column(PRIMARY_KEY_TYPE, primary_key=True)
    employee_id = Column(BigInteger, ForeignKey("employees.id", ondelete="RESTRICT"), nullable=False)
    leave_type = Column(String(20), nullable=False)
    start_date = Column(Date, nullable=False)
    end_date = Column(Date, nullable=False)
    total_days = Column(Integer, nullable=False)
    reason = Column(String(500))
    status = Column(String(30), nullable=False, server_default="DRAFT")
    submitted_at = Column(DateTime(timezone=True))
    manager_reviewer_id = Column(BigInteger, ForeignKey("employees.id", ondelete="RESTRICT"))
    manager_reviewed_at = Column(DateTime(timezone=True))
    manager_comment = Column(String(500))
    hr_reviewer_id = Column(BigInteger, ForeignKey("employees.id", ondelete="RESTRICT"))
    hr_reviewed_at = Column(DateTime(timezone=True))
    hr_comment = Column(String(500))
    department_id = Column(BigInteger, ForeignKey("departments.id", ondelete="RESTRICT"), nullable=False)
    created_at = Column(DateTime(timezone=True), nullable=False, server_default=text("CURRENT_TIMESTAMP"))
    updated_at = Column(DateTime(timezone=True), nullable=False, server_default=text("CURRENT_TIMESTAMP"))
    version = Column(BigInteger, nullable=False, server_default="0")

    employee = relationship("User", foreign_keys=[employee_id])
    manager_reviewer = relationship("User", foreign_keys=[manager_reviewer_id])
    hr_reviewer = relationship("User", foreign_keys=[hr_reviewer_id])

    __mapper_args__ = {"version_id_col": version}
