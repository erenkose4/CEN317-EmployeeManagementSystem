from datetime import datetime
from typing import Literal

from pydantic import BaseModel, Field


class NotificationCreate(BaseModel):
    title: str = Field(max_length=200)
    body: str = Field(max_length=500)


class NotificationOut(BaseModel):
    id: int
    employee_id: int
    title: str
    body: str
    read_at: datetime | None
    created_at: datetime

    model_config = {"from_attributes": True}


class NotificationReadInput(BaseModel):
    status: Literal["read"] = Field(default="read")


class NotificationUnreadOut(BaseModel):
    id: int
    title: str
    body: str
    created_at: datetime

    model_config = {"from_attributes": True}