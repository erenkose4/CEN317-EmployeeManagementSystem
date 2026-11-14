\set ON_ERROR_STOP on
BEGIN READ ONLY;
DO $$ BEGIN
 IF NOT EXISTS(SELECT 1 FROM flyway_schema_history WHERE version='7' AND success) THEN RAISE EXCEPTION 'Migration V7 has not completed'; END IF;
 IF EXISTS(SELECT 1 FROM pg_constraint WHERE connamespace='public'::regnamespace AND NOT convalidated) THEN RAISE EXCEPTION 'Unvalidated constraint found'; END IF;
 IF EXISTS(SELECT 1 FROM pg_index i JOIN pg_class c ON c.oid=i.indexrelid JOIN pg_namespace n ON n.oid=c.relnamespace WHERE n.nspname='public' AND NOT i.indisvalid) THEN RAISE EXCEPTION 'Invalid index found'; END IF;
 IF EXISTS(SELECT 1 FROM v_leave_balance_reconciliation WHERE NOT reconciled) THEN RAISE EXCEPTION 'Leave ledger mismatch'; END IF;
 IF EXISTS(SELECT 1 FROM employees e WHERE NOT EXISTS(SELECT 1 FROM employee_roles er JOIN roles r ON r.id=er.role_id WHERE er.employee_id=e.id AND r.name='EMPLOYEE')) THEN RAISE EXCEPTION 'Missing base role'; END IF;
 IF EXISTS(SELECT 1 FROM departments d JOIN employees e ON e.id=d.manager_id WHERE e.status<>'ACTIVE' OR NOT EXISTS(SELECT 1 FROM employee_roles er JOIN roles r ON r.id=er.role_id WHERE er.employee_id=e.id AND r.name='DEPARTMENT_MANAGER')) THEN RAISE EXCEPTION 'Invalid manager'; END IF;
 IF EXISTS(SELECT 1 FROM employees) AND NOT EXISTS(SELECT 1 FROM employees e JOIN employee_roles er ON er.employee_id=e.id JOIN roles r ON r.id=er.role_id WHERE r.name='SYSTEM_ADMIN' AND e.status='ACTIVE') THEN RAISE EXCEPTION 'No active admin'; END IF;
 IF EXISTS(SELECT 1 FROM review_cycles c JOIN performance_records p USING(period_year,period_type) WHERE c.status='CLOSED' AND p.review_status='DRAFT') THEN RAISE EXCEPTION 'Closed cycle has draft reviews'; END IF;
 IF EXISTS(SELECT 1 FROM pg_roles WHERE rolname='ems_app' AND (rolsuper OR rolcreatedb OR rolcreaterole OR rolreplication OR rolbypassrls)) THEN RAISE EXCEPTION 'Runtime role is privileged'; END IF;
 IF has_schema_privilege('ems_app','public','CREATE') OR has_table_privilege('ems_app','flyway_schema_history','UPDATE') THEN RAISE EXCEPTION 'Runtime role can modify schema or migration history'; END IF;
 IF NOT has_table_privilege('ems_app','employees','SELECT') OR NOT has_table_privilege('ems_app','employees','UPDATE') THEN RAISE EXCEPTION 'Runtime role lacks required access'; END IF;
END $$;
SELECT 'DATABASE CHECK PASSED' AS result;
SELECT version,description,success FROM flyway_schema_history ORDER BY installed_rank;
SELECT 'employees' AS table_name,count(*) AS rows FROM employees
UNION ALL SELECT 'departments',count(*) FROM departments
UNION ALL SELECT 'leave_requests',count(*) FROM leave_requests
UNION ALL SELECT 'performance_records',count(*) FROM performance_records
UNION ALL SELECT 'salary_history',count(*) FROM salary_history
UNION ALL SELECT 'career_history',count(*) FROM career_history
UNION ALL SELECT 'leave_balance_entries',count(*) FROM leave_balance_entries
UNION ALL SELECT 'audit_events',count(*) FROM audit_events
UNION ALL SELECT 'notifications',count(*) FROM notifications;
SELECT count(*) AS reconciled_balances FROM v_leave_balance_reconciliation WHERE reconciled;
COMMIT;
