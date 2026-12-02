from fastapi import APIRouter, Depends, HTTPException, status
from fastapi.security import OAuth2PasswordRequestForm
from sqlalchemy import func
from sqlalchemy.orm import Session

from app import salaries
from app.audit import record_audit_event
from app.deps import get_db, get_current_user
from app.models.user import User
from app.schemas.auth import LoginRequest, Token
from app.schemas.user import CurrentUserOut, UserOut
from app.core.security import verify_password, create_access_token

router = APIRouter(prefix="/auth", tags=["auth"])


def authenticate(email: str, password: str, db: Session) -> User:
    user = db.query(User).filter(func.lower(User.email) == email.lower()).first()
    if user is None or not verify_password(password, user.password_hash):
        raise HTTPException(
            status_code=status.HTTP_401_UNAUTHORIZED,
            detail="E-posta veya şifre hatalı",
            headers={"WWW-Authenticate": "Bearer"},
        )
    if not user.is_active:
        raise HTTPException(
            status_code=status.HTTP_400_BAD_REQUEST,
            detail="Kullanıcı hesabı etkin değil",
        )
    return user


def issue_token(user: User) -> Token:
    token = create_access_token(
        {"sub": str(user.id), "roles": user.role_names, "auth_version": user.auth_version}
    )
    return Token(access_token=token)


# Swagger UI'ın doğrudan Authorize ekranından giriş yapabilmesi için:
@router.post("/login", response_model=Token)
def login(
    form_data: OAuth2PasswordRequestForm = Depends(),
    db: Session = Depends(get_db)
):
    """Kullanıcı e-posta ve şifresiyle giriş yapar, JWT token döner."""
    user = authenticate(form_data.username, form_data.password, db)
    record_audit_event(
        db,
        actor_id=user.id,
        category="AUTH",
        action="LOGIN",
        subject_id=user.id,
        description="Kullanıcı oturum açtı",
    )
    db.commit()
    return issue_token(user)

# Frontend veya mobil uygulamaların JSON gönderebilmesi için alternatif endpoint:
@router.post("/login/json", response_model=Token)
def login_json(credentials: LoginRequest, db: Session = Depends(get_db)):
    """Frontend JSON formatında giriş için."""
    user = authenticate(credentials.email, credentials.password, db)
    record_audit_event(
        db,
        actor_id=user.id,
        category="AUTH",
        action="LOGIN",
        subject_id=user.id,
        description="Kullanıcı oturum açtı",
    )
    db.commit()
    return issue_token(user)

@router.get("/me", response_model=CurrentUserOut)
def get_me(db: Session = Depends(get_db), current_user: User = Depends(get_current_user)):
    """Giriş yapmış kullanıcının profil bilgilerini döner."""
    profile = UserOut.model_validate(current_user).model_dump()
    return CurrentUserOut(**profile, salary=salaries.amount_on(db, current_user, salaries.today()))


@router.post("/logout", status_code=status.HTTP_204_NO_CONTENT)
def logout(
    db: Session = Depends(get_db),
    current_user: User = Depends(get_current_user),
):
    current_user.auth_version += 1
    record_audit_event(
        db,
        actor_id=current_user.id,
        category="AUTH",
        action="LOGOUT",
        subject_id=current_user.id,
        description="Kullanıcı oturumu kapattı",
    )
    db.commit()
