import csv
from io import BytesIO, StringIO

from fastapi import APIRouter, Depends, HTTPException, Query
from fastapi.responses import StreamingResponse
from openpyxl import Workbook
from sqlalchemy import func
from sqlalchemy.orm import Session

from app.deps import get_db, require_hr_or_admin
from app.models.performance import PerformanceRecord
from app.models.role import Role
from app.models.user import User
from app.permissions import require_employee_visibility
from app.schemas.performance import PeriodType

router = APIRouter(prefix="/reports", tags=["reports"])
SCORES = ("quality_score", "productivity_score", "teamwork_score", "communication_score", "initiative_score")
HEADERS = ("year", "period", "department_id", "record_count", *SCORES, "overall_average")
EMPLOYEE_HEADERS = ("employee_id", "employee_number", "employee_name")


def _report_rows(
    year: int = Query(ge=2000, le=2100),
    period: PeriodType = Query(),
    compare_year: int | None = Query(default=None, ge=2000, le=2100),
    compare_period: PeriodType | None = Query(default=None),
    department_id: int | None = Query(default=None, gt=0),
    employee_id: int | None = Query(default=None, gt=0),
    db: Session = Depends(get_db),
    current_user: User = Depends(require_hr_or_admin),
) -> list[dict]:
    if compare_period is not None and compare_year is None:
        raise HTTPException(status_code=422, detail="compare_period requires compare_year")

    employee_fields = {}
    if employee_id is not None:
        employee = db.get(User, employee_id)
        if employee is None:
            raise HTTPException(status_code=404, detail="Çalışan bulunamadı")
        require_employee_visibility(current_user, employee)
        employee_fields = {
            "employee_id": employee.id,
            "employee_number": employee.employee_number,
            "employee_name": employee.full_name,
        }

    selections = [(year, period)]
    if compare_year is not None:
        selections.append((compare_year, compare_period or period))
    rows = []
    for selected_year, selected_period in selections:
        query = db.query(
            func.count(PerformanceRecord.id).label("record_count"),
            *[func.avg(getattr(PerformanceRecord, score)).label(score) for score in SCORES],
        ).filter(
            PerformanceRecord.period_year == selected_year,
            PerformanceRecord.period_type == selected_period,
            PerformanceRecord.review_status == "PUBLISHED",
            PerformanceRecord.employee.has(~User.roles.any(Role.name == "SYSTEM_ADMIN")),
        )
        if department_id is not None:
            query = query.filter(PerformanceRecord.department_id == department_id)
        if employee_id is not None:
            query = query.filter(PerformanceRecord.employee_id == employee_id)
        aggregate = query.one()
        count = int(aggregate.record_count or 0)
        values = {score: round(float(getattr(aggregate, score)), 2) if count else None for score in SCORES}
        overall = round(sum(values.values()) * 4, 2) if count else None
        rows.append({
            "year": selected_year,
            "period": selected_period,
            "department_id": department_id,
            "record_count": count,
            **values,
            "overall_average": overall,
            **employee_fields,
        })
    return rows


@router.get("/performance")
def performance_report(rows: list[dict] = Depends(_report_rows)):
    return {"items": rows}


def _export_details(rows: list[dict]) -> tuple[tuple[str, ...], str]:
    employee_id = rows[0].get("employee_id")
    if employee_id is None:
        return HEADERS, "performance-report"
    return (*HEADERS, *EMPLOYEE_HEADERS), f"performance-report-employee-{employee_id}"


def _csv_value(value):
    if isinstance(value, str) and (
        value.startswith(("\t", "\r", "\n")) or value.lstrip().startswith(("=", "+", "-", "@"))
    ):
        return "'" + value
    return value


@router.get("/performance/export.csv")
def export_csv(rows: list[dict] = Depends(_report_rows)):
    headers, filename = _export_details(rows)
    output = StringIO()
    writer = csv.DictWriter(output, fieldnames=headers)
    writer.writeheader()
    writer.writerows({key: _csv_value(value) for key, value in row.items()} for row in rows)
    return StreamingResponse(
        iter(["\ufeff" + output.getvalue()]),
        media_type="text/csv; charset=utf-8",
        headers={"Content-Disposition": f"attachment; filename={filename}.csv"},
    )


@router.get("/performance/export.xlsx")
def export_xlsx(rows: list[dict] = Depends(_report_rows)):
    headers, filename = _export_details(rows)
    workbook = Workbook()
    sheet = workbook.active
    sheet.title = "Performance Report"
    sheet.append(headers)
    for row in rows:
        sheet.append([row[key] for key in headers])
        for cell in sheet[sheet.max_row]:
            if isinstance(cell.value, str):
                cell.data_type = "s"
    content = BytesIO()
    workbook.save(content)
    content.seek(0)
    return StreamingResponse(
        content,
        media_type="application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
        headers={"Content-Disposition": f"attachment; filename={filename}.xlsx"},
    )
