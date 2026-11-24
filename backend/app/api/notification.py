from datetime import datetime, timezone

from fastapi import APIRouter, Depends, HTTPException, status
from sqlalchemy import select
from sqlalchemy.orm import Session

from app.deps import get_current_user, get_db
from app.models.department import Department
from app.models.history import SalaryHistory
from app.models.notification import Notification
from app.models.user import User
from app.schemas.notification import NotificationOut, NotificationReadInput, NotificationUnreadOut

router = APIRouter(prefix="/notifications", tags=["notifications"])


@router.get("/me", response_model=list[NotificationOut], summary="Get current user's notifications")
def get_my_notifications(
    db: Session = Depends(get_db),
    current_user: User = Depends(get_current_user),
):
    """Get current user's notifications ordered by unread first, then read (newest first)."""
    notifications = (
        db.query(Notification)
        .filter(Notification.employee_id == current_user.id)
        .order_by(Notification.read_at.asc(), Notification.id.desc())
        .all()
    )
    return notifications


@router.patch(
    "/{notification_id}/read",
    response_model=NotificationOut,
    summary="Mark notification as read",
)
def mark_notification_read(
    notification_id: int,
    db: Session = Depends(get_db),
    current_user: User = Depends(get_current_user),
):
    """Mark a notification as read. Only the notification owner can do this."""
    stmt = select(Notification).filter(Notification.id == notification_id)
    notification = db.scalar(stmt)

    if notification is None:
        raise HTTPException(
            status_code=status.HTTP_404_NOT_FOUND,
            detail="Bildirim bulunamadı",
        )

    if notification.employee_id != current_user.id:
        raise HTTPException(
            status_code=status.HTTP_404_NOT_FOUND,
            detail="Bildirim bulunamadı",
        )

    notification.read_at = datetime.now(timezone.utc)

    db.add(notification)
    db.commit()
    db.refresh(notification)

    return notification