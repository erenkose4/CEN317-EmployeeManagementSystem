from sqlalchemy import text
from sqlalchemy.orm import Session


def record_audit_event(
    db: Session,
    *,
    actor_id: int,
    category: str,
    action: str,
    subject_id: int | None,
    description: str,
) -> None:
    db.execute(
        text(
            "INSERT INTO audit_events "
            "(actor_id, category, action, subject_id, description) "
            "VALUES (:actor_id, :category, :action, :subject_id, :description)"
        ),
        {
            "actor_id": actor_id,
            "category": category,
            "action": action,
            "subject_id": subject_id,
            "description": description,
        },
    )
