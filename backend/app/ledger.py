from sqlalchemy import text
from sqlalchemy.orm import Session


def set_ledger_operation(db: Session, actor_id: int, operation: str) -> None:
    if db.bind is not None and db.bind.dialect.name == "postgresql":
        db.execute(
            text(
                "SELECT set_config('ems.actor_id', :actor_id, true), "
                "set_config('ems.operation', :operation, true)"
            ),
            {"actor_id": str(actor_id), "operation": operation},
        )
