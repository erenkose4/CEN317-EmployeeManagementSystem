"""Regression tests for admin exemptions and department-scoped HR salaries."""
from datetime import date, datetime, timezone

import pytest
from sqlalchemy import text

from test_history import history_api  # noqa: F401 (shared fixture; sets test environment)
from app.models import AuditEvent, Department, LeaveRequest, PerformanceRecord, Role, SalaryHistory, User


def test_manager_can_change_only_managed_hr_salary(history_api):
    client, actor, employee, manager, _, other_manager, hr, _, db = history_api
    actor['user'] = other_manager
    payload = {'expected_version': hr.version, 'salary': '3300.00', 'reason': 'Annual review'}
    assert client.patch(f'/employees/{hr.id}', json=payload).status_code == 403
    assert client.get(f'/history/salary/{hr.id}').status_code == 403
    actor['user'] = manager
    assert client.get(f'/history/salary/{hr.id}').status_code == 200
    assert client.patch(f'/employees/{hr.id}', json=payload).status_code == 200
    assert client.get(f'/history/salary/{hr.id}').json()['current_salary'] == '3300.00'
    assert client.patch(f'/employees/{employee.id}', json={
        **payload, 'expected_version': employee.version,
    }).status_code == 403
    assert client.patch(f'/employees/{hr.id}', json={
        'expected_version': hr.version, 'job_title': 'Changed', 'reason': 'Change',
    }).status_code == 403
    department = hr.department
    department.manager_id = None
    db.commit()
    assert client.patch(f'/employees/{hr.id}', json={
        **payload, 'expected_version': hr.version,
    }).status_code == 403


def test_hr_cannot_change_own_or_another_hr_salary(history_api):
    client, actor, _, manager, _, _, hr, _, db = history_api
    actor['user'] = hr
    for extra_manager_role in (False, True):
        if extra_manager_role:
            hr.roles.append(db.query(Role).filter_by(name='DEPARTMENT_MANAGER').one())
            hr.department.manager_id = hr.id
            db.commit()
        assert client.patch(f'/employees/{hr.id}', json={
            'expected_version': hr.version, 'salary': '3500', 'reason': 'Self raise',
        }).status_code == 403
    # A different HR account has no right to change HR pay without managing that department.
    manager.roles = [db.query(Role).filter_by(name='HR').one()]
    db.commit()
    actor['user'] = manager
    assert client.patch(f'/employees/{hr.id}', json={
        'expected_version': hr.version, 'salary': '3600', 'reason': 'Peer raise',
    }).status_code == 403


def test_admin_can_update_hr_pay_and_employee_profile(history_api):
    client, actor, employee, _, _, _, hr, admin, _ = history_api
    actor['user'] = admin
    assert client.patch(f'/employees/{hr.id}', json={
        'expected_version': hr.version, 'salary': '4000.00', 'reason': 'Annual review',
    }).status_code == 200
    response = client.patch(f'/employees/{employee.id}', json={
        'expected_version': employee.version, 'first_name': 'Updated',
    })
    assert response.status_code == 200
    assert response.json()['first_name'] == 'Updated'


def test_admin_accounts_are_hidden_from_non_admin_employee_views(history_api):
    client, actor, employee, manager, other_employee, _, hr, admin, db = history_api
    admin.roles.extend(db.query(Role).filter(Role.name.in_(['EMPLOYEE', 'HR'])).all())
    db.commit()

    actor['user'] = hr
    response = client.get('/employees/')
    assert response.status_code == 200
    visible_ids = {entry['id'] for entry in response.json()}
    assert {employee.id, manager.id, hr.id, other_employee.id} <= visible_ids
    assert admin.id not in visible_ids
    assert client.patch(f'/employees/{admin.id}', json={
        'expected_version': admin.version, 'first_name': 'Changed',
    }).status_code == 403

    actor['user'] = manager
    response = client.get('/employees/department')
    assert response.status_code == 200
    assert {entry['id'] for entry in response.json()} == {employee.id, manager.id, hr.id}

    admin_endpoints = [
        f'/employees/{admin.id}',
        f'/history/career/{admin.id}',
        f'/history/salary/{admin.id}',
        f'/performance/employees/{admin.id}',
        f'/reports/performance?year=2025&period=Q1&employee_id={admin.id}',
    ]
    for user in (employee, manager, hr):
        actor['user'] = user
        for endpoint in admin_endpoints:
            assert client.get(endpoint).status_code == 403

    actor['user'] = admin
    response = client.get('/employees/')
    assert response.status_code == 200
    assert admin.id in {entry['id'] for entry in response.json()}
    for endpoint in admin_endpoints:
        assert client.get(endpoint).status_code == 200


@pytest.mark.parametrize('role', ['EMPLOYEE', 'HR', 'DEPARTMENT_MANAGER', 'SYSTEM_ADMIN'])
def test_admin_can_create_every_employee_role(history_api, role):
    client, actor, employee, _, _, _, _, admin, db = history_api
    actor['user'] = admin
    response = client.post('/employees/', json={
        'employee_number': 'NEW001', 'email': 'new@example.com', 'password': 'Initial123!',
        'first_name': 'New', 'last_name': 'Person', 'job_title': 'Specialist',
        'department_id': employee.department_id, 'hire_date': '2020-01-01',
        'role_names': [role], 'salary': None if role == 'SYSTEM_ADMIN' else '5000.00',
    })
    assert response.status_code == 201, response.text
    created = db.get(User, response.json()['id'])
    assert created.has_role(role)
    assert created.has_role('EMPLOYEE')
    if role == 'SYSTEM_ADMIN':
        assert created.salary is None
        assert created.annual_leave_balance == 0
        assert db.query(SalaryHistory).filter_by(employee_id=created.id).count() == 0


def test_admin_has_no_current_salary_even_with_historical_salary(history_api):
    client, actor, _, _, _, _, hr, admin, db = history_api
    actor['user'] = admin
    assert client.get('/auth/me').json()['salary'] is None
    assert client.get(f'/history/salary/{admin.id}').json()['current_salary'] is None
    for editor in (hr, admin):
        actor['user'] = editor
        response = client.patch(f'/employees/{admin.id}', json={
            'expected_version': admin.version, 'salary': '6000.00', 'reason': 'Forbidden',
        })
        assert response.status_code in (403, 422)
    assert db.query(SalaryHistory).filter_by(employee_id=admin.id).count() == 0


@pytest.mark.parametrize('submit', [False, True])
def test_admin_cannot_request_leave_even_with_hr_and_employee_roles(history_api, submit):
    client, actor, _, _, _, _, _, admin, db = history_api
    admin.roles.extend(db.query(Role).filter(Role.name.in_(['HR', 'EMPLOYEE'])).all())
    db.commit()
    actor['user'] = admin
    response = client.post('/api/me/leave-requests', params={'submit': submit}, json={
        'leave_type': 'SICK', 'start_date': '2099-01-05', 'end_date': '2099-01-05',
    })
    assert response.status_code == 403
    assert db.query(LeaveRequest).filter_by(employee_id=admin.id).count() == 0


def test_admin_can_approve_both_stages_and_get_manager_queue(history_api):
    client, actor, employee, _, _, _, _, admin, db = history_api
    request = LeaveRequest(employee_id=employee.id, department_id=employee.department_id,
        leave_type='SICK', start_date=date(2099, 1, 5), end_date=date(2099, 1, 5),
        total_days=1, status='PENDING_MANAGER_APPROVAL', submitted_at=datetime.now(timezone.utc))
    db.add(request)
    db.commit()
    actor['user'] = admin
    assert client.get('/api/manager/leave-requests').status_code == 200
    first = client.post(f'/api/leave-requests/{request.id}/manager-decision', json={'decision': 'APPROVE'})
    assert first.status_code == 200
    assert first.json()['status'] == 'PENDING_HR_APPROVAL'
    final = client.post(f'/api/leave-requests/{request.id}/hr-decision', json={'decision': 'APPROVE'})
    assert final.status_code == 200
    assert final.json()['status'] == 'APPROVED'
    assert final.json()['hr_reviewer_id'] == admin.id


def test_admin_cannot_receive_new_or_updated_performance_review(history_api):
    client, actor, _, manager, _, _, hr, admin, db = history_api
    payload = dict(employee_id=admin.id, period_year=2099, period_type='Q1',
        quality_score=3, productivity_score=3, teamwork_score=3, communication_score=3,
        initiative_score=3, goals='Next quarter')
    for reviewer in (manager, hr, admin):
        actor['user'] = reviewer
        assert client.post('/performance', json=payload).status_code == 403
    record = PerformanceRecord(**payload, reviewer_id=hr.id, department_id=admin.department_id,
                               review_status='DRAFT')
    db.add(record)
    db.commit()
    actor['user'] = hr
    assert client.patch(f'/performance/records/{record.id}', json={
        'expected_version': record.version, 'quality_score': 5,
    }).status_code == 403
    assert client.post(f'/performance/records/{record.id}/publish').status_code == 403
    actor['user'] = admin
    assert client.get(f'/performance/records/{record.id}').status_code == 200


def test_admin_cannot_be_granted_leave(history_api):
    client, actor, _, _, _, _, _, admin, db = history_api
    db.execute(text('CREATE TABLE leave_grants (id INTEGER PRIMARY KEY, employee_id INTEGER, grant_year INTEGER)'))
    actor['user'] = admin
    response = client.post('/leave-grants/', json={
        'employee_id': admin.id, 'grant_year': 2099, 'days': 14, 'reason': 'Annual grant',
    })
    assert response.status_code == 403


def test_department_assignment_controls_list_and_detail_together(history_api):
    client, actor, employee, manager, other_employee, outsider, hr, admin, db = history_api
    department = manager.department
    url = f'/departments/{department.id}'
    department.manager_id = None
    db.commit()

    def assign(editor, candidate):
        actor['user'] = editor
        response = client.patch(url, json={
            'expected_version': department.version,
            'manager_id': candidate.id if candidate else None,
        })
        return response

    def check_access(expected):
        actor['user'] = manager
        assert client.get(f'/employees/{manager.id}').status_code == 200
        assert client.get('/employees/department').status_code == expected
        assert client.get(f'/employees/{employee.id}').status_code == expected
        assert client.get(f'/employees/{hr.id}').status_code == expected
        assert client.get(f'/employees/{other_employee.id}').status_code == 403
        assert client.get(f'/employees/{admin.id}').status_code == 403
        summary = client.get('/dashboard/summary').json()
        assert ('pending_approvals' in summary) == (expected == 200)

    check_access(403)
    assert assign(admin, outsider).status_code == 400
    assert assign(hr, employee).status_code == 400
    assert assign(admin, manager).status_code == 200
    check_access(200)
    assert assign(hr, None).status_code == 200
    check_access(403)
    for editor in (hr, admin):
        actor['user'] = editor
        assert client.get(f'/employees/{other_employee.id}').status_code == 200


def _new_manager_payload(department_id):
    return {
        'employee_number': 'NEWM01', 'email': 'new.manager@example.com', 'password': 'Initial123!',
        'first_name': 'Nora', 'last_name': 'Manager', 'job_title': 'Team Lead',
        'department_id': department_id, 'hire_date': '2020-01-01',
        'role_names': ['DEPARTMENT_MANAGER'], 'salary': '5000.00',
    }


def test_new_manager_fills_vacant_department_manager_seat(history_api):
    client, actor, _, _, other_employee, _, _, admin, db = history_api
    department = other_employee.department
    assert department.manager_id is None
    actor['user'] = admin
    response = client.post('/employees/', json=_new_manager_payload(department.id))
    assert response.status_code == 201, response.text
    created_id = response.json()['id']
    assert response.json()['department']['manager_id'] == created_id
    assert db.get(Department, department.id).manager_id == created_id
    assert db.query(AuditEvent).filter_by(
        category='DEPARTMENT', subject_id=department.id, description='Departman yöneticisi otomatik atandı',
    ).count() == 1
    actor['user'] = db.get(User, created_id)
    assert client.get('/employees/department').status_code == 200


def test_new_manager_does_not_replace_existing_department_manager(history_api):
    client, actor, employee, manager, _, _, _, admin, db = history_api
    actor['user'] = admin
    response = client.post('/employees/', json=_new_manager_payload(employee.department_id))
    assert response.status_code == 201, response.text
    assert response.json()['department']['manager_id'] == manager.id
    actor['user'] = db.get(User, response.json()['id'])
    assert client.get('/employees/department').status_code == 403


def test_granting_manager_role_fills_vacant_seat_but_unrelated_edits_do_not(history_api):
    client, actor, _, _, other_employee, _, _, admin, db = history_api
    department = other_employee.department
    actor['user'] = admin
    response = client.patch(f'/employees/{other_employee.id}', json={
        'expected_version': other_employee.version, 'role_names': ['EMPLOYEE', 'DEPARTMENT_MANAGER'],
    })
    assert response.status_code == 200, response.text
    assert response.json()['department']['manager_id'] == other_employee.id

    # Clearing the seat in department management is a deliberate decision that later edits keep.
    assert client.patch(f'/departments/{department.id}', json={
        'expected_version': department.version, 'manager_id': None,
    }).status_code == 200
    response = client.patch(f'/employees/{other_employee.id}', json={
        'expected_version': other_employee.version, 'phone': '555 000 00 00',
    })
    assert response.status_code == 200, response.text
    assert db.get(Department, department.id).manager_id is None
