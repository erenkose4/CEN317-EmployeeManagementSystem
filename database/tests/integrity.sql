\set ON_ERROR_STOP on
-- Never exercise write tests against an operator-selected/current database.
DO $$ BEGIN IF current_database() NOT LIKE 'ems_test_%' THEN RAISE EXCEPTION 'Tests require a disposable ems_test_ database'; END IF; END $$;
BEGIN;
CREATE FUNCTION pg_temp.expect_rejected(statement text,code text,label text) RETURNS void LANGUAGE plpgsql AS $$
DECLARE actual text;
BEGIN
 BEGIN
  EXECUTE statement;
 EXCEPTION WHEN OTHERS THEN
  GET STACKED DIAGNOSTICS actual=RETURNED_SQLSTATE;
  IF actual=code THEN RAISE NOTICE 'PASS: %',label; RETURN; END IF;
  RAISE EXCEPTION 'Unexpected SQLSTATE % instead of % for %',actual,code,label;
 END;
 RAISE EXCEPTION 'Statement was accepted unexpectedly: %',label;
END $$;

-- Base references exist in both empty-install/seeding and migration-upgrade test copies.
INSERT INTO departments(code,name) VALUES('DB_TEST','Database regression test') RETURNING id AS dep \gset
INSERT INTO employees(employee_number,first_name,last_name,email,password_hash,job_title,department_id,hire_date,salary)
 VALUES('DB-REGRESSION','Veri','Test','db-regression@ems.local','test-hash','Test Engineer',:dep,current_date,50000) RETURNING id AS emp \gset
INSERT INTO employee_roles SELECT :emp,id FROM roles WHERE name='EMPLOYEE';
INSERT INTO employee_roles SELECT :emp,id FROM roles WHERE name='DEPARTMENT_MANAGER';
SET CONSTRAINTS ALL IMMEDIATE;
SELECT pg_temp.expect_rejected(format('update employees set salary=-1 where id=%s',:emp),'23514','salary must be positive');
SELECT pg_temp.expect_rejected(format('update employees set annual_leave_balance=-1 where id=%s',:emp),'23514','balance cannot be negative');
SELECT pg_temp.expect_rejected(format('update employees set first_name=%L where id=%s',' ',:emp),'23514','blank first name rejected');
SELECT pg_temp.expect_rejected(format('delete from employees where id=%s',:emp),'23514','employee hard delete blocked');
SELECT pg_temp.expect_rejected(format('delete from employee_roles where employee_id=%s and role_id=(select id from roles where name=%L)',:emp,'EMPLOYEE'),'23514','base role cannot be removed');
SELECT pg_temp.expect_rejected(format('insert into employees(employee_number,first_name,last_name,email,password_hash,job_title,department_id,hire_date,salary) values(%L,%L,%L,%L,%L,%L,%s,current_date,1000)','DB-DUP','A','B','DB-REGRESSION@ems.local','hash','Job',:dep),'23505','email uniqueness ignores case');

-- Ledger follows both debits and refunds atomically, and rejects tampering.
UPDATE employees SET annual_leave_balance=annual_leave_balance-3 WHERE id=:emp;
UPDATE employees SET annual_leave_balance=annual_leave_balance+3 WHERE id=:emp;
DO $$ BEGIN IF EXISTS(SELECT 1 FROM v_leave_balance_reconciliation WHERE NOT reconciled) THEN RAISE EXCEPTION 'Ledger mismatch'; END IF; END $$;
SELECT pg_temp.expect_rejected(format('delete from leave_balance_entries where employee_id=%s',:emp),'23514','ledger is append only');
INSERT INTO salary_history(employee_id,amount,effective_date,reason) VALUES(:emp,50000,current_date,'Initial test salary');
SELECT pg_temp.expect_rejected(format('update salary_history set amount=1 where employee_id=%s',:emp),'23514','salary history is append only');
INSERT INTO audit_events(actor_id,category,action,subject_id,description) VALUES(:emp,'TEST','DB_TEST',:emp,'Test event');
SELECT pg_temp.expect_rejected(format('delete from audit_events where actor_id=%s',:emp),'23514','audit cannot be deleted');
SELECT pg_temp.expect_rejected('truncate table salary_history','23514','history truncate rejected');

-- Workflow transitions are also guarded when SQL bypasses the API.
INSERT INTO leave_requests(employee_id,department_id,leave_type,start_date,end_date,total_days)
 VALUES(:emp,:dep,'ANNUAL','2090-01-02','2090-01-03',2) RETURNING id AS leave_id \gset
SELECT pg_temp.expect_rejected(format('update leave_requests set status=%L where id=%s','REJECTED',:leave_id),'23514','draft cannot jump directly to rejected');
UPDATE leave_requests SET status='PENDING_HR_APPROVAL',submitted_at=now() WHERE id=:leave_id;
SELECT pg_temp.expect_rejected(format('update leave_requests set total_days=1 where id=%s',:leave_id),'23514','submitted leave days immutable');
SELECT pg_temp.expect_rejected(format('insert into leave_requests(employee_id,department_id,leave_type,start_date,end_date,total_days,status,submitted_at) values(%s,%s,%L,%L,%L,2,%L,now())',:emp,:dep,'ANNUAL','2090-01-02','2090-01-03','PENDING_HR_APPROVAL'),'23P01','overlapping requests rejected');
UPDATE leave_requests SET status='CANCELLED' WHERE id=:leave_id;
SELECT pg_temp.expect_rejected(format('update leave_requests set status=%L where id=%s','DRAFT',:leave_id),'23514','cancelled request cannot reopen');

-- Cross-table manager rules and final-administrator protection.
UPDATE departments SET manager_id=:emp WHERE id=:dep;
SELECT pg_temp.expect_rejected(format('update employees set status=%L where id=%s','SUSPENDED',:emp),'23514','manager must remain active');
SELECT pg_temp.expect_rejected(format('delete from employee_roles where employee_id=%s and role_id=(select id from roles where name=%L)',:emp,'DEPARTMENT_MANAGER'),'23514','manager role cannot be removed while assigned');
UPDATE departments SET manager_id=NULL WHERE id=:dep;
SELECT pg_temp.expect_rejected('update employees set status=''SUSPENDED'' where id in(select er.employee_id from employee_roles er join roles r on r.id=er.role_id where r.name=''SYSTEM_ADMIN'')','23514','last administrator cannot be disabled');

-- Drafts require an open period, published content cannot be edited or deleted.
INSERT INTO review_cycles(period_year,period_type,due_date,status,actor_id) VALUES(2099,'Q4','2099-12-31','OPEN',:emp) RETURNING id AS cycle_id \gset
SELECT id AS reviewer FROM employees WHERE id<>:emp ORDER BY id LIMIT 1 \gset
INSERT INTO performance_records(employee_id,reviewer_id,department_id,period_year,period_type,quality_score,productivity_score,teamwork_score,communication_score,initiative_score,review_status)
 VALUES(:emp,:reviewer,:dep,2099,'Q4',4,4,4,4,4,'DRAFT') RETURNING id AS perf_id \gset
SELECT pg_temp.expect_rejected(format('update review_cycles set status=%L where id=%s','CLOSED',:cycle_id),'23514','period cannot close with drafts');
UPDATE performance_records SET review_status='PUBLISHED' WHERE id=:perf_id;
SELECT pg_temp.expect_rejected(format('update performance_records set quality_score=1 where id=%s',:perf_id),'23514','published review immutable');
SELECT pg_temp.expect_rejected(format('delete from performance_records where id=%s',:perf_id),'23514','published review cannot be deleted');
UPDATE review_cycles SET status='CLOSED' WHERE id=:cycle_id;
SELECT pg_temp.expect_rejected(format('update review_cycles set status=%L where id=%s','OPEN',:cycle_id),'23514','closed cycle cannot reopen');

-- Runtime credentials cannot alter schema/migrations/history or act as the owner.
SET LOCAL ROLE ems_app;
SELECT pg_temp.expect_rejected('create table public.unauthorized_table(id int)','42501','runtime cannot create tables');
SELECT pg_temp.expect_rejected('update public.flyway_schema_history set success=false','42501','runtime cannot alter migration history');
SELECT pg_temp.expect_rejected('delete from public.salary_history','42501','runtime cannot delete salary history');
SELECT pg_temp.expect_rejected('update public.notifications set body=''tampered''','42501','runtime can only update notification read state');
RESET ROLE;
ROLLBACK;
SELECT 'ALL DATABASE REGRESSION CHECKS PASSED; test changes rolled back' AS result;
