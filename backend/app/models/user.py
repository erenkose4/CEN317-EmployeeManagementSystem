from sqlalchemy import (
    BigInteger,
    Column,
    Date,
    DateTime,
    ForeignKey,
    Index,
    Integer,
    Numeric,
    String,
    Table,
    func,
    text,
)
from sqlalchemy.orm import relationship
from sqlalchemy.types import TypeEngine

from app.database import Base


PRIMARY_KEY_TYPE: TypeEngine = BigInteger().with_variant(Integer, "sqlite")

employee_roles = Table(
    "employee_roles",
    Base.metadata,
    Column(
        "employee_id",
        BigInteger,
        ForeignKey("employees.id", ondelete="CASCADE"),
        primary_key=True,
    ),
    Column(
        "role_id",
        BigInteger,
        ForeignKey("roles.id", ondelete="RESTRICT"),
        primary_key=True,
    ),
)


class User(Base):
    __tablename__ = "employees"
    __table_args__ = (
        Index("uq_employees_email_lower", func.lower(text("email")), unique=True),
    )

    id = Column(PRIMARY_KEY_TYPE, primary_key=True)
    employee_number = Column(String(20), nullable=False, unique=True)
    first_name = Column(String(80), nullable=False)
    last_name = Column(String(80), nullable=False)
    email = Column(String(255), nullable=False)
    password_hash = Column(String(255), nullable=False)
    job_title = Column(String(100), nullable=False)
    department_id = Column(
        BigInteger,
        ForeignKey("departments.id", ondelete="RESTRICT"),
        nullable=False,
    )
    hire_date = Column(Date, nullable=False)
    termination_date = Column(Date, nullable=True)
    status = Column(String(20), nullable=False, server_default="ACTIVE")
    salary = Column(Numeric(12, 2), nullable=False)
    annual_leave_balance = Column(Integer, nullable=False, server_default="14")
    auth_version = Column(BigInteger, nullable=False, server_default="0")
    phone = Column(String(30), nullable=False, server_default="")
    bio = Column(String(500), nullable=False, server_default="")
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

    department = relationship(
        "Department",
        back_populates="employees",
        foreign_keys=[department_id],
    )
    roles = relationship(
        "Role",
        secondary=employee_roles,
        back_populates="employees",
        lazy="selectin",
    )

    @property
    def full_name(self) -> str:
        return f"{self.first_name} {self.last_name}"

    @property
    def is_active(self) -> bool:
        return self.status == "ACTIVE"

    @is_active.setter
    def is_active(self, value: bool) -> None:
        self.status = "ACTIVE" if value else "SUSPENDED"

    @property
    def role_names(self) -> list[str]:
        return [role.name for role in self.roles]

    def has_role(self, *role_names: str) -> bool:
        return any(role.name in role_names for role in self.roles)
