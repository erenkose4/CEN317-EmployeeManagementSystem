from sqlalchemy import BigInteger, Column, DateTime, ForeignKey, Integer, String, text
from sqlalchemy.orm import relationship

from app.database import Base


PRIMARY_KEY_TYPE: type = BigInteger().with_variant(Integer, "sqlite")


class Notification(Base):
    __tablename__ = "notifications"

    id = Column(PRIMARY_KEY_TYPE, primary_key=True)
    employee_id = Column(
        BigInteger,
        ForeignKey("employees.id", ondelete="RESTRICT"),
        nullable=False,
    )
    title = Column(String(200), nullable=False)
    body = Column(String(500), nullable=False)
    read_at = Column(DateTime(timezone=True), nullable=True)
    created_at = Column(
        DateTime(timezone=True), nullable=False, server_default=text("CURRENT_TIMESTAMP")
    )

    employee = relationship("User", foreign_keys=[employee_id])

    __mapper_args__ = {"version_id_col": None}