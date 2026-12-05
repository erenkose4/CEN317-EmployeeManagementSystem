"""Accept existing EMS local accounts as well as ordinary email addresses."""
import re
from typing import Annotated

from pydantic import AfterValidator, EmailStr, TypeAdapter

_LOCAL_PART = re.compile(r"[A-Za-z0-9!#$%&'*+/=?^_`{|}~-]+(?:\.[A-Za-z0-9!#$%&'*+/=?^_`{|}~-]+)*")


def validate_account_email(value: str) -> str:
    value = value.strip()
    local, separator, domain = value.rpartition("@")
    if separator and domain.lower() == "ems.local":
        if len(local) > 64 or not _LOCAL_PART.fullmatch(local):
            raise ValueError("Geçersiz EMS e-posta adresi")
        return local + "@ems.local"
    return str(TypeAdapter(EmailStr).validate_python(value))


AccountEmail = Annotated[str, AfterValidator(validate_account_email)]
