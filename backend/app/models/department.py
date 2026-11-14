from sqlalchemy import BigInteger, Column, DateTime, Integer, String, func, text
from sqlalchemy.orm import relationship
from sqlalchemy.types import TypeEngine

from app.database import Base


PRIMARY_KEY_TYPE: TypeEngine = BigInteger().with_variant(Integer, "sqlite")


class Department(Base):
    __tablename__ = "departments"

    id = Column(PRIMARY_KEY_TYPE, primary_key=True)
    code = Column(String(20), unique=True, nullable=False)
    name = Column(String(100), unique=True, nullable=False)
    description = Column(String(500), nullable=True)
    manager_id = Column(BigInteger, nullable=True)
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
    __mapper_args__ = {
        "version_id_col": version,
        "version_id_generator": lambda current: 0 if current is None else current + 1,
    }

    employees = relationship(
        "User",
        back_populates="department",
        foreign_keys="User.department_id",
    )
