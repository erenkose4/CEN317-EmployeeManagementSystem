from pydantic import BaseModel, Field


class DepartmentCreate(BaseModel):
    code: str = Field(min_length=1, max_length=20, pattern=r"^[A-Z0-9_]+$")
    name: str = Field(min_length=1, max_length=100)
    description: str | None = Field(default=None, max_length=500)
    manager_id: int | None = Field(default=None, gt=0)


class DepartmentUpdate(BaseModel):
    expected_version: int = Field(ge=0)
    code: str | None = Field(default=None, min_length=1, max_length=20, pattern=r"^[A-Z0-9_]+$")
    name: str | None = Field(default=None, min_length=1, max_length=100)
    description: str | None = Field(default=None, max_length=500)
    manager_id: int | None = Field(default=None, gt=0)
