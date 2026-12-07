import csv
from io import BytesIO, StringIO

from openpyxl import load_workbook
from sqlalchemy import text
from test_performance import performance_api
from app.deps import get_db
from app.main import app
from app.models.performance import PerformanceRecord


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


def test_employee_report_and_downloads_use_only_selected_published_records(performance_api):
    client, actor, manager, employee, hr, admin, other_employee = performance_api
    db = _test_db()
    _seed_report_records(db, employee, other_employee, admin)
    db.add(PerformanceRecord(
        employee_id=other_employee.id,
        reviewer_id=admin.id,
        department_id=other_employee.department_id,
        period_year=2025,
        period_type="Q1",
        quality_score=5,
        productivity_score=5,
        teamwork_score=5,
        communication_score=5,
        initiative_score=5,
        review_status="PUBLISHED",
    ))
    employee.first_name = "=Ada"
    db.commit()

    base = "/reports/performance"
    query = f"year=2025&period=Q1&compare_year=2025&compare_period=Q2&employee_id={employee.id}"
    for user in (employee, manager):
        actor["user"] = user
        for path in (base, f"{base}/export.csv", f"{base}/export.xlsx"):
            assert client.get(f"{path}?{query}").status_code == 403

    actor["user"] = hr
    response = client.get(f"{base}?{query}")
    assert response.status_code == 200
    first, second = response.json()["items"]
    assert first["employee_id"] == employee.id
    assert first["employee_number"] == employee.employee_number
    assert first["employee_name"] == employee.full_name
    assert first["record_count"] == 1
    assert first["overall_average"] == 60
    assert second["record_count"] == 0
    assert second["overall_average"] is None
    assert client.get(f"{base}?year=2025&period=Q1&employee_id=0").status_code == 422
    assert client.get(f"{base}?year=2025&period=Q1&employee_id=9999").status_code == 404
    different_department = client.get(f"{base}?{query}&department_id={other_employee.department_id}")
    assert different_department.json()["items"][0]["record_count"] == 0

    csv_response = client.get(f"{base}/export.csv?{query}")
    assert csv_response.status_code == 200
    assert f"performance-report-employee-{employee.id}.csv" in csv_response.headers["content-disposition"]
    csv_rows = list(csv.DictReader(StringIO(csv_response.text.lstrip("\ufeff"))))
    assert [row["employee_id"] for row in csv_rows] == [str(employee.id)] * 2
    assert [row["record_count"] for row in csv_rows] == ["1", "0"]
    assert csv_rows[0]["employee_name"] == "'" + employee.full_name

    xlsx_response = client.get(f"{base}/export.xlsx?{query}")
    assert xlsx_response.status_code == 200
    assert f"performance-report-employee-{employee.id}.xlsx" in xlsx_response.headers["content-disposition"]
    workbook = load_workbook(BytesIO(xlsx_response.content), read_only=True)
    try:
        headers, first_row, second_row = list(workbook.active.rows)
        cells = {heading.value: cell for heading, cell in zip(headers, first_row)}
        assert cells["employee_id"].value == employee.id
        assert cells["employee_name"].value == employee.full_name
        assert cells["employee_name"].data_type == "s"
        assert cells["overall_average"].value == 60
        second_values = {heading.value: cell.value for heading, cell in zip(headers, second_row)}
        assert second_values["record_count"] == 0
    finally:
        workbook.close()
