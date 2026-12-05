import csv
from io import BytesIO, StringIO
from typing import Literal

from fastapi import APIRouter, Depends, Query
from fastapi.responses import StreamingResponse
from openpyxl import Workbook
from sqlalchemy import func
from sqlalchemy.orm import Session

from app.deps import get_db, require_hr_or_admin
from app.models.performance import PerformanceRecord
from app.models.user import User
from app.models.role import Role

router = APIRouter(prefix="/reports", tags=["reports"])
Period = Literal["Q1", "Q2", "Q3", "Q4", "ANNUAL"]
SCORES = ("quality_score", "productivity_score", "teamwork_score", "communication_score", "initiative_score")
HEADERS = ("year", "period", "department_id", "record_count", *SCORES, "overall_average")


def _report_rows(db: Session, year: int, period: Period, compare_year: int | None,
                 compare_period: Period | None, department_id: int | None) -> list[dict]:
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
        aggregate = query.one()
        count = int(aggregate.record_count or 0)
        values = {score: round(float(getattr(aggregate, score)), 2) if count else None for score in SCORES}
        overall = round(sum(values.values()) * 4, 2) if count else None
        rows.append({"year": selected_year, "period": selected_period,
                     "department_id": department_id, "record_count": count,
                     **values, "overall_average": overall})
    return rows


def _filters(year: int, period: Period, compare_year: int | None,
             compare_period: Period | None, department_id: int | None):
    if compare_period is not None and compare_year is None:
        from fastapi import HTTPException
        raise HTTPException(status_code=422, detail="compare_period requires compare_year")
    if department_id is not None and department_id <= 0:
        from fastapi import HTTPException
        raise HTTPException(status_code=422, detail="department_id must be positive")
    return year, period, compare_year, compare_period, department_id


@router.get("/performance")
def performance_report(
    year: int = Query(ge=2000, le=2100), period: Period = Query(),
    compare_year: int | None = Query(default=None, ge=2000, le=2100),
    compare_period: Period | None = Query(default=None),
    department_id: int | None = Query(default=None, gt=0),
    db: Session = Depends(get_db), current_user: User = Depends(require_hr_or_admin),
):
    args = _filters(year, period, compare_year, compare_period, department_id)
    return {"items": _report_rows(db, *args)}


def _export_rows(db, year, period, compare_year, compare_period, department_id):
    args = _filters(year, period, compare_year, compare_period, department_id)
    return _report_rows(db, *args)


@router.get("/performance/export.csv")
def export_csv(
    year: int = Query(ge=2000, le=2100), period: Period = Query(),
    compare_year: int | None = Query(default=None, ge=2000, le=2100),
    compare_period: Period | None = Query(default=None),
    department_id: int | None = Query(default=None, gt=0),
    db: Session = Depends(get_db), current_user: User = Depends(require_hr_or_admin),
):
    rows = _export_rows(db, year, period, compare_year, compare_period, department_id)
    output = StringIO()
    writer = csv.DictWriter(output, fieldnames=HEADERS)
    writer.writeheader()
    writer.writerows(rows)
    return StreamingResponse(iter(["\ufeff" + output.getvalue()]), media_type="text/csv; charset=utf-8",
                             headers={"Content-Disposition": "attachment; filename=performance-report.csv"})


@router.get("/performance/export.xlsx")
def export_xlsx(
    year: int = Query(ge=2000, le=2100), period: Period = Query(),
    compare_year: int | None = Query(default=None, ge=2000, le=2100),
    compare_period: Period | None = Query(default=None),
    department_id: int | None = Query(default=None, gt=0),
    db: Session = Depends(get_db), current_user: User = Depends(require_hr_or_admin),
):
    rows = _export_rows(db, year, period, compare_year, compare_period, department_id)
    workbook = Workbook()
    sheet = workbook.active
    sheet.title = "Performance Report"
    sheet.append(HEADERS)
    for row in rows:
        sheet.append([row[key] for key in HEADERS])
    content = BytesIO()
    workbook.save(content)
    content.seek(0)
    return StreamingResponse(content, media_type="application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
                             headers={"Content-Disposition": "attachment; filename=performance-report.xlsx"})
