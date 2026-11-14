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
