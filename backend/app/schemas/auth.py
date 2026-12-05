from app.schemas.email import AccountEmail
from pydantic import BaseModel

class LoginRequest(BaseModel):
    email: AccountEmail
    password: str

class Token(BaseModel):
    access_token: str
    token_type: str = "bearer"

class TokenPayload(BaseModel):
    sub: str | None = None
    role: str | None = None
