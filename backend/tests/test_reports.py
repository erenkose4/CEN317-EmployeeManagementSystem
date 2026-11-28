from io import BytesIO

from openpyxl import load_workbook
from sqlalchemy import text
from test_performance import performance_api
from app.deps import get_db
from app.main import app


def _test_db():
    return next(app.dependency_overrides[get_db]())


def _seed_report_records(db, employee, other_employee, reviewer):
    db.execute(text(
        "INSERT INTO performance_records "
        "(employee_id, reviewer_id, department_id, period_year, period_type, quality_score, "
        "productivity_score, teamwork_score, communication_score, initiative_score, review_status) "
        "VALUES (:employee, :reviewer, :department, 2025, 'Q1', 5, 4, 3, 2, 1, 'PUBLISHED'), "
        "(:other_employee, :reviewer, :other_department, 2024, 'Q4', 4, 4, 4, 4, 4, 'PUBLISHED'), "
        "(:employee, :reviewer, :department, 2025, 'Q2', 1, 1, 1, 1, 1, 'DRAFT')"
    ), {
        "employee": employee.id, "reviewer": reviewer.id, "department": employee.department_id,
        "other_employee": other_employee.id, "other_department": other_employee.department_id,
    })
    db.commit()


def test_report_authorization_and_input_validation(performance_api):
    client, actor, manager, employee, _hr, _admin, other_employee = performance_api
    url = "/reports/performance?year=2025&period=Q1"
    assert client.get(url).status_code == 403
    actor["user"] = manager
    assert client.get(url).status_code == 403
    actor["user"] = _hr
    assert client.get("/reports/performance?year=1999&period=Q1").status_code == 422
    assert client.get("/reports/performance?year=2025&period=Q5").status_code == 422
    assert client.get(url + "&compare_period=Q2").status_code == 422
    assert client.get(url + "&department_id=0").status_code == 422


def test_report_filters_comparison_and_empty_results(performance_api):
    client, actor, _manager, employee, hr, admin, other_employee = performance_api
    _seed_report_records(_test_db(), employee, other_employee, admin)
    actor["user"] = hr
    response = client.get("/reports/performance?year=2025&period=Q1&compare_year=2024&compare_period=Q4&department_id=" + str(employee.department_id))
    assert response.status_code == 200
    rows = response.json()["items"]
    assert len(rows) == 2
    assert rows[0]["record_count"] == 1
    assert rows[0]["overall_average"] == 60
    assert rows[1]["record_count"] == 0
    assert rows[1]["overall_average"] is None
    assert client.get("/reports/performance?year=2025&period=Q1&department_id=999").json()["items"][0]["record_count"] == 0
    actor["user"] = admin
    assert client.get("/reports/performance?year=2025&period=Q2").json()["items"][0]["record_count"] == 0


def test_csv_and_xlsx_exports_use_report_filters(performance_api):
    client, actor, _manager, employee, hr, admin, other_employee = performance_api
    _seed_report_records(_test_db(), employee, other_employee, admin)
    actor["user"] = hr
    query = "year=2025&period=Q1&compare_year=2024&department_id=" + str(employee.department_id)
    csv_response = client.get("/reports/performance/export.csv?" + query)
    assert csv_response.status_code == 200
    assert "text/csv" in csv_response.headers["content-type"]
    assert "2025,Q1" in csv_response.text
    assert "2024,Q1" in csv_response.text
    xlsx_response = client.get("/reports/performance/export.xlsx?" + query)
    assert xlsx_response.status_code == 200
    assert xlsx_response.headers["content-type"].startswith("application/vnd.openxmlformats-officedocument")
    sheet = load_workbook(BytesIO(xlsx_response.content), read_only=True).active
    values = list(sheet.values)
    assert values[0][0:2] == ("year", "period")
    assert values[1][0:2] == (2025, "Q1")
    assert values[2][0:2] == (2024, "Q1")
