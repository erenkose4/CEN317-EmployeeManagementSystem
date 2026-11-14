import bcrypt
from datetime import datetime, timedelta, timezone
from jose import jwt, JWTError
from app.core.config import settings

def hash_password(password: str) -> str:
    """Girilen düz metin parolayı bcrypt ile hashler."""
    pwd_bytes = password.encode("utf-8")
    salt = bcrypt.gensalt()
    return "{bcrypt}" + bcrypt.hashpw(pwd_bytes, salt).decode("utf-8")

def verify_password(plain_password: str, hashed_password: str) -> bool:
    """Girilen parola ile hashlenmiş parolayı karşılaştırır."""
    if hashed_password.startswith("{bcrypt}"):
        hashed_password = hashed_password[len("{bcrypt}"):]
    elif hashed_password.startswith("{"):
        raise ValueError("Desteklenmeyen parola özeti algoritması")
    return bcrypt.checkpw(
        plain_password.encode("utf-8"),
        hashed_password.encode("utf-8")
    )

def create_access_token(data: dict) -> str:
    """Kullanıcı bilgisi ve süre içeren JWT access token üretir."""
    to_encode = data.copy()
    expire = datetime.now(timezone.utc) + timedelta(minutes=settings.ACCESS_TOKEN_EXPIRE_MINUTES)
    to_encode.update({"exp": expire})
    return jwt.encode(to_encode, settings.SECRET_KEY, algorithm=settings.ALGORITHM)

def decode_token(token: str) -> dict:
    """JWT token'ı çözümler ve içeriği döner, geçersizse JWTError fırlatır."""
    return jwt.decode(token, settings.SECRET_KEY, algorithms=[settings.ALGORITHM])
