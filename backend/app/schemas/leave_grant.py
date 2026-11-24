from pydantic import BaseModel, Field, field_validator


class LeaveGrantCreate(BaseModel):
    employee_id: int = Field(gt=0)
    grant_year: int = Field(ge=2000, le=2100)
    days: int = Field(ge=1, le=366)
    reason: str = Field(min_length=1, max_length=500)

    @field_validator("reason")
    @classmethod
    def normalize_reason(cls, value: str) -> str:
        reason = value.strip()
        if not reason:
            raise ValueError("reason boş olamaz")
        return reason
