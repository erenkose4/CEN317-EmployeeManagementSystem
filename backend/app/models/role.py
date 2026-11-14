from sqlalchemy import BigInteger, Column, DateTime, Integer, String, text
from sqlalchemy.orm import relationship
from sqlalchemy.types import TypeEngine

from app.database import Base


PRIMARY_KEY_TYPE: TypeEngine = BigInteger().with_variant(
    Integer,
    "sqlite",
)


class Role(Base):
    __tablename__ = "roles"

    id = Column(PRIMARY_KEY_TYPE, primary_key=True)
    name = Column(String(30), unique=True, nullable=False)
    description = Column(String(200), nullable=True)
    created_at = Column(
        DateTime(timezone=True), nullable=False, server_default=text("CURRENT_TIMESTAMP")
    )
    updated_at = Column(
        DateTime(timezone=True), nullable=False, server_default=text("CURRENT_TIMESTAMP")
    )
    version = Column(BigInteger, nullable=False, server_default="0")

    employees = relationship(
        "User",
        secondary="employee_roles",
        back_populates="roles",
        lazy="selectin",
    )
