-- A real row lock also prevents write-skew under REPEATABLE READ.
CREATE TABLE database_guard (id INTEGER PRIMARY KEY CHECK(id=1),revision BIGINT NOT NULL DEFAULT 0);
INSERT INTO database_guard(id) VALUES(1);
CREATE FUNCTION ems_lock_accounts() RETURNS trigger
 LANGUAGE plpgsql SECURITY DEFINER SET search_path=pg_catalog,public AS $$
BEGIN
 UPDATE public.database_guard SET revision=revision+1 WHERE id=1;
 RETURN NULL;
END $$;
CREATE TRIGGER employees_insert_serialization BEFORE INSERT ON employees FOR EACH STATEMENT EXECUTE FUNCTION ems_lock_accounts();
CREATE TRIGGER employees_status_serialization BEFORE UPDATE OF status ON employees FOR EACH STATEMENT EXECUTE FUNCTION ems_lock_accounts();
CREATE TRIGGER employee_roles_serialization BEFORE INSERT OR UPDATE OR DELETE ON employee_roles FOR EACH STATEMENT EXECUTE FUNCTION ems_lock_accounts();
CREATE TRIGGER departments_manager_serialization BEFORE INSERT OR UPDATE OF manager_id ON departments FOR EACH STATEMENT EXECUTE FUNCTION ems_lock_accounts();

CREATE FUNCTION ems_check_accounts() RETURNS trigger
 LANGUAGE plpgsql SET search_path=pg_catalog,public AS $$
DECLARE employee_key bigint;
BEGIN
 IF TG_TABLE_NAME='employee_roles' THEN
  IF TG_OP='DELETE' THEN employee_key:=OLD.employee_id; ELSE employee_key:=NEW.employee_id; END IF;
 ELSIF TG_TABLE_NAME='employees' THEN employee_key:=NEW.id;
 ELSE employee_key:=NEW.manager_id;
 END IF;
 IF employee_key IS NOT NULL AND EXISTS(SELECT 1 FROM public.employees WHERE id=employee_key)
    AND NOT EXISTS(SELECT 1 FROM public.employee_roles er JOIN public.roles r ON r.id=er.role_id
      WHERE er.employee_id=employee_key AND r.name='EMPLOYEE') THEN
  RAISE EXCEPTION USING ERRCODE='23514',MESSAGE='EMS_EMPLOYEE_BASE_ROLE_REQUIRED';
 END IF;
 IF EXISTS(SELECT 1 FROM public.departments d JOIN public.employees e ON e.id=d.manager_id
   WHERE e.status<>'ACTIVE' OR NOT EXISTS(SELECT 1 FROM public.employee_roles er JOIN public.roles r ON r.id=er.role_id
     WHERE er.employee_id=e.id AND r.name='DEPARTMENT_MANAGER')) THEN
  RAISE EXCEPTION USING ERRCODE='23514',MESSAGE='EMS_MANAGER_MUST_BE_ACTIVE_WITH_ROLE';
 END IF;
 IF EXISTS(SELECT 1 FROM public.employees) AND NOT EXISTS(
  SELECT 1 FROM public.employees e JOIN public.employee_roles er ON er.employee_id=e.id
   JOIN public.roles r ON r.id=er.role_id WHERE e.status='ACTIVE' AND r.name='SYSTEM_ADMIN') THEN
  RAISE EXCEPTION USING ERRCODE='23514',MESSAGE='EMS_LAST_ACTIVE_ADMIN_REQUIRED';
 END IF;
 RETURN NULL;
END $$;
CREATE CONSTRAINT TRIGGER employee_base_and_admin_check AFTER INSERT OR UPDATE ON employees
 DEFERRABLE INITIALLY DEFERRED FOR EACH ROW EXECUTE FUNCTION ems_check_accounts();
CREATE CONSTRAINT TRIGGER employee_roles_integrity_check AFTER INSERT OR UPDATE OR DELETE ON employee_roles
 DEFERRABLE INITIALLY DEFERRED FOR EACH ROW EXECUTE FUNCTION ems_check_accounts();
CREATE CONSTRAINT TRIGGER departments_manager_integrity_check AFTER INSERT OR UPDATE ON departments
 DEFERRABLE INITIALLY DEFERRED FOR EACH ROW EXECUTE FUNCTION ems_check_accounts();

-- Check legacy rows before installing the stricter contract. No automatic role changes.
DO $$ BEGIN
 IF EXISTS(SELECT 1 FROM employees e WHERE NOT EXISTS(SELECT 1 FROM employee_roles er JOIN roles r ON r.id=er.role_id WHERE er.employee_id=e.id AND r.name='EMPLOYEE')) THEN
  RAISE EXCEPTION 'Every legacy employee must have EMPLOYEE role before V7';
 END IF;
 IF EXISTS(SELECT 1 FROM departments d JOIN employees e ON e.id=d.manager_id WHERE e.status<>'ACTIVE' OR NOT EXISTS(SELECT 1 FROM employee_roles er JOIN roles r ON r.id=er.role_id WHERE er.employee_id=e.id AND r.name='DEPARTMENT_MANAGER')) THEN
  RAISE EXCEPTION 'Invalid legacy department manager before V7';
 END IF;
END $$;

REVOKE CREATE ON SCHEMA public FROM PUBLIC;
-- Optional non-owner runtime group is provisioned by scripts/database.sh configure.
-- Migration credentials remain separate from application credentials.
DO $$ DECLARE f record; BEGIN
 FOR f IN SELECT p.oid::regprocedure AS signature FROM pg_proc p JOIN pg_namespace n ON n.oid=p.pronamespace
   WHERE n.nspname='public' AND p.proname LIKE 'ems_%' LOOP
  EXECUTE format('REVOKE ALL ON FUNCTION %s FROM PUBLIC',f.signature);
 END LOOP;
 IF EXISTS(SELECT 1 FROM pg_roles WHERE rolname='ems_runtime') THEN
  GRANT USAGE ON SCHEMA public TO ems_runtime;
  GRANT SELECT ON employees,departments,roles,employee_roles,leave_requests,performance_records,
    salary_history,career_history,audit_events,notifications,company_holidays,leave_grants,review_cycles,
    leave_balance_entries,database_guard,v_leave_balance_reconciliation,v_current_salaries TO ems_runtime;
  GRANT INSERT,UPDATE ON employees,departments,leave_requests,performance_records,review_cycles TO ems_runtime;
  GRANT INSERT,DELETE ON employee_roles TO ems_runtime;
  GRANT INSERT ON salary_history,career_history,audit_events,notifications,company_holidays,leave_grants TO ems_runtime;
  GRANT UPDATE(read_at) ON notifications TO ems_runtime;
  GRANT UPDATE(revision) ON database_guard TO ems_runtime;
  GRANT USAGE,SELECT ON ALL SEQUENCES IN SCHEMA public TO ems_runtime;
  FOR f IN SELECT p.oid::regprocedure AS signature FROM pg_proc p JOIN pg_namespace n ON n.oid=p.pronamespace
    WHERE n.nspname='public' AND p.proname LIKE 'ems_%' LOOP
   EXECUTE format('GRANT EXECUTE ON FUNCTION %s TO ems_runtime',f.signature);
  END LOOP;
 END IF;
END $$;
