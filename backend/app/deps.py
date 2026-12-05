from collections.abc import Generator

from fastapi import Depends, HTTPException, status
from fastapi.security import OAuth2PasswordBearer
from jose import JWTError
from sqlalchemy.orm import Session

from app.core.security import decode_token
from app.database import SessionLocal
from app.models.user import User

oauth2_scheme = OAuth2PasswordBearer(tokenUrl="/auth/login")


def get_db() -> Generator[Session, None, None]:
    db = SessionLocal()
    try:
        yield db
    finally:
        db.close()


def get_current_user(
    token: str = Depends(oauth2_scheme),
    db: Session = Depends(get_db),
) -> User:
    credentials_exception = HTTPException(
        status_code=status.HTTP_401_UNAUTHORIZED,
        detail="Geçersiz veya süresi dolmuş token",
        headers={"WWW-Authenticate": "Bearer"},
    )
    try:
        payload = decode_token(token)
    except JWTError:
        raise credentials_exception

    try:
        employee_id = int(payload.get("sub"))
    except (TypeError, ValueError):
        raise credentials_exception

    user = db.query(User).filter(User.id == employee_id).first()
    if user is None or not user.is_active:
        raise HTTPException(
            status_code=status.HTTP_401_UNAUTHORIZED,
            detail="Kullanıcı bulunamadı veya hesabı etkin değil",
            headers={"WWW-Authenticate": "Bearer"},
        )
    if payload.get("auth_version") != user.auth_version:
        raise credentials_exception
    return user


def require_admin(current_user: User = Depends(get_current_user)) -> User:
    if not current_user.has_role("SYSTEM_ADMIN"):
        raise HTTPException(
            status_code=status.HTTP_403_FORBIDDEN,
            detail="Bu işlem için Sistem Admini yetkisi gereklidir",
        )
    return current_user


def require_hr(current_user: User = Depends(get_current_user)) -> User:
    if not current_user.has_role("HR", "SYSTEM_ADMIN"):
        raise HTTPException(
            status_code=status.HTTP_403_FORBIDDEN,
            detail="Bu işlem için İK yetkisi gereklidir",
        )
    return current_user


def require_hr_or_admin(current_user: User = Depends(get_current_user)) -> User:
    if not current_user.has_role("HR", "SYSTEM_ADMIN"):
        raise HTTPException(
            status_code=status.HTTP_403_FORBIDDEN,
            detail="Bu işlem için İK veya Sistem Admini yetkisi gereklidir",
        )
    return current_user


def require_manager(current_user: User = Depends(get_current_user)) -> User:
    if not current_user.has_role("DEPARTMENT_MANAGER", "HR", "SYSTEM_ADMIN"):
        raise HTTPException(
            status_code=status.HTTP_403_FORBIDDEN,
            detail="Bu işlem için Departman Yöneticisi yetkisi gereklidir",
        )
    return current_user
