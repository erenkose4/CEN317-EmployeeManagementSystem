CREATE TABLE leave_balance_entries (
 id BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
 employee_id BIGINT NOT NULL REFERENCES employees(id) ON DELETE RESTRICT,
 delta INTEGER NOT NULL,
 balance_after INTEGER NOT NULL CHECK(balance_after>=0),
 entry_type VARCHAR(12) NOT NULL CHECK(entry_type IN ('OPENING','CHANGE')),
 operation VARCHAR(80) NOT NULL,
 actor_id BIGINT REFERENCES employees(id) ON DELETE RESTRICT,
 database_user VARCHAR(63) NOT NULL DEFAULT session_user,
 created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
 CONSTRAINT ck_balance_opening CHECK(entry_type<>'OPENING' OR delta=balance_after),
 CONSTRAINT ck_balance_change CHECK(entry_type<>'CHANGE' OR delta<>0)
);
CREATE UNIQUE INDEX uq_balance_opening ON leave_balance_entries(employee_id) WHERE entry_type='OPENING';
CREATE INDEX idx_balance_employee_id ON leave_balance_entries(employee_id,id DESC);
CREATE INDEX idx_balance_actor ON leave_balance_entries(actor_id) WHERE actor_id IS NOT NULL;
INSERT INTO leave_balance_entries(employee_id,delta,balance_after,entry_type,operation)
 SELECT id,annual_leave_balance,annual_leave_balance,'OPENING','MIGRATION_OPENING' FROM employees;

CREATE FUNCTION ems_protect_history() RETURNS trigger
 LANGUAGE plpgsql SET search_path=pg_catalog,public AS $$
BEGIN
 RAISE EXCEPTION USING ERRCODE='23514',MESSAGE='EMS_HISTORY_IMMUTABLE: historical records cannot be updated, deleted or truncated';
END $$;
DO $$ DECLARE t text; BEGIN
 FOREACH t IN ARRAY ARRAY['salary_history','career_history','audit_events','leave_grants','leave_balance_entries'] LOOP
  EXECUTE format('CREATE TRIGGER protect_%I BEFORE UPDATE OR DELETE ON %I FOR EACH ROW EXECUTE FUNCTION ems_protect_history()',t,t);
  EXECUTE format('CREATE TRIGGER no_truncate_%I BEFORE TRUNCATE ON %I FOR EACH STATEMENT EXECUTE FUNCTION ems_protect_history()',t,t);
 END LOOP;
END $$;
CREATE TRIGGER employees_no_hard_delete BEFORE DELETE ON employees
 FOR EACH ROW EXECUTE FUNCTION ems_protect_history();
CREATE TRIGGER employees_no_truncate BEFORE TRUNCATE ON employees
 FOR EACH STATEMENT EXECUTE FUNCTION ems_protect_history();

CREATE FUNCTION ems_record_leave_balance() RETURNS trigger
 LANGUAGE plpgsql SECURITY DEFINER SET search_path=pg_catalog,public AS $$
DECLARE actor_text text; actor bigint; operation_text text;
BEGIN
 IF TG_OP='INSERT' THEN
  INSERT INTO public.leave_balance_entries(employee_id,delta,balance_after,entry_type,operation)
   VALUES(NEW.id,NEW.annual_leave_balance,NEW.annual_leave_balance,'OPENING','EMPLOYEE_CREATED');
 ELSIF NEW.annual_leave_balance IS DISTINCT FROM OLD.annual_leave_balance THEN
  actor_text:=nullif(current_setting('ems.actor_id',true),'');
  IF actor_text IS NOT NULL AND actor_text ~ '^[0-9]+$' THEN actor:=actor_text::bigint; END IF;
  operation_text:=coalesce(nullif(current_setting('ems.operation',true),''),'DATABASE_CHANGE');
  INSERT INTO public.leave_balance_entries(employee_id,delta,balance_after,entry_type,operation,actor_id)
   VALUES(NEW.id,NEW.annual_leave_balance-OLD.annual_leave_balance,NEW.annual_leave_balance,'CHANGE',left(operation_text,80),actor);
 END IF;
 RETURN NEW;
END $$;
CREATE TRIGGER employees_balance_ledger AFTER INSERT OR UPDATE OF annual_leave_balance ON employees
 FOR EACH ROW EXECUTE FUNCTION ems_record_leave_balance();

CREATE FUNCTION ems_guard_employee_update() RETURNS trigger
 LANGUAGE plpgsql SET search_path=pg_catalog,public AS $$
BEGIN
 IF OLD.status='TERMINATED' AND NEW.status<>'TERMINATED' THEN
  RAISE EXCEPTION USING ERRCODE='23514',MESSAGE='EMS_TERMINATED_ACCOUNT: a terminated employee cannot be reactivated';
 END IF;
 IF NEW.password_hash IS DISTINCT FROM OLD.password_hash OR NEW.status IS DISTINCT FROM OLD.status THEN
  IF NEW.auth_version<=OLD.auth_version THEN NEW.auth_version:=OLD.auth_version+1; END IF;
 END IF;
 IF NEW.auth_version<OLD.auth_version THEN
  RAISE EXCEPTION USING ERRCODE='23514',MESSAGE='EMS_AUTH_VERSION: authentication version cannot decrease';
 END IF;
 RETURN NEW;
END $$;
CREATE TRIGGER employees_update_guard BEFORE UPDATE ON employees
 FOR EACH ROW EXECUTE FUNCTION ems_guard_employee_update();

CREATE FUNCTION ems_guard_leave_transition() RETURNS trigger
 LANGUAGE plpgsql SET search_path=pg_catalog,public AS $$
BEGIN
 IF NEW.employee_id<>OLD.employee_id THEN
  RAISE EXCEPTION USING ERRCODE='23514',MESSAGE='EMS_LEAVE_OWNER_IMMUTABLE';
 END IF;
 IF OLD.status<>'DRAFT' AND ROW(NEW.leave_type,NEW.start_date,NEW.end_date,NEW.total_days,NEW.department_id,NEW.reason)
      IS DISTINCT FROM ROW(OLD.leave_type,OLD.start_date,OLD.end_date,OLD.total_days,OLD.department_id,OLD.reason) THEN
  RAISE EXCEPTION USING ERRCODE='23514',MESSAGE='EMS_SUBMITTED_LEAVE_IMMUTABLE';
 END IF;
 IF NEW.status<>OLD.status AND NOT (
    (OLD.status='DRAFT' AND NEW.status IN ('PENDING_MANAGER_APPROVAL','PENDING_HR_APPROVAL','CANCELLED')) OR
    (OLD.status='PENDING_MANAGER_APPROVAL' AND NEW.status IN ('PENDING_HR_APPROVAL','REJECTED','CANCELLED')) OR
    (OLD.status='PENDING_HR_APPROVAL' AND NEW.status IN ('APPROVED','REJECTED','CANCELLED')) OR
    (OLD.status='APPROVED' AND NEW.status='CANCELLED' AND OLD.start_date>(now() AT TIME ZONE 'Europe/Istanbul')::date)
 ) THEN
  RAISE EXCEPTION USING ERRCODE='23514',MESSAGE='EMS_INVALID_LEAVE_TRANSITION';
 END IF;
 RETURN NEW;
END $$;
CREATE TRIGGER leave_workflow_guard BEFORE UPDATE ON leave_requests
 FOR EACH ROW EXECUTE FUNCTION ems_guard_leave_transition();

CREATE FUNCTION ems_guard_performance() RETURNS trigger
 LANGUAGE plpgsql SET search_path=pg_catalog,public AS $$
DECLARE cycle_state text; deadline date;
BEGIN
 IF TG_OP='UPDATE' THEN
  IF OLD.review_status='PUBLISHED' THEN
   IF (to_jsonb(NEW)-'version'-'updated_at') IS DISTINCT FROM (to_jsonb(OLD)-'version'-'updated_at') THEN
    RAISE EXCEPTION USING ERRCODE='23514',MESSAGE='EMS_PUBLISHED_REVIEW_IMMUTABLE';
   END IF;
   RETURN NEW;
  END IF;
  IF ROW(NEW.employee_id,NEW.period_year,NEW.period_type,NEW.department_id)
     IS DISTINCT FROM ROW(OLD.employee_id,OLD.period_year,OLD.period_type,OLD.department_id) THEN
   RAISE EXCEPTION USING ERRCODE='23514',MESSAGE='EMS_REVIEW_PERIOD_IMMUTABLE';
  END IF;
 END IF;
 SELECT status,due_date INTO cycle_state,deadline FROM public.review_cycles
  WHERE period_year=NEW.period_year AND period_type=NEW.period_type FOR SHARE;
 IF cycle_state IS DISTINCT FROM 'OPEN' OR deadline<(now() AT TIME ZONE 'Europe/Istanbul')::date THEN
  RAISE EXCEPTION USING ERRCODE='23514',MESSAGE='EMS_REVIEW_CYCLE_CLOSED';
 END IF;
 RETURN NEW;
END $$;
CREATE TRIGGER performance_workflow_guard BEFORE INSERT OR UPDATE ON performance_records
 FOR EACH ROW EXECUTE FUNCTION ems_guard_performance();
CREATE TRIGGER performance_no_delete BEFORE DELETE ON performance_records
 FOR EACH ROW EXECUTE FUNCTION ems_protect_history();

CREATE FUNCTION ems_guard_cycle() RETURNS trigger
 LANGUAGE plpgsql SET search_path=pg_catalog,public AS $$
BEGIN
 IF ROW(NEW.period_year,NEW.period_type,NEW.actor_id) IS DISTINCT FROM ROW(OLD.period_year,OLD.period_type,OLD.actor_id)
    OR (OLD.status='CLOSED' AND NEW IS DISTINCT FROM OLD) THEN
  RAISE EXCEPTION USING ERRCODE='23514',MESSAGE='EMS_REVIEW_CYCLE_IMMUTABLE';
 END IF;
 IF NEW.status='CLOSED' AND EXISTS(SELECT 1 FROM public.performance_records
      WHERE period_year=OLD.period_year AND period_type=OLD.period_type AND review_status='DRAFT') THEN
  RAISE EXCEPTION USING ERRCODE='23514',MESSAGE='EMS_REVIEW_CYCLE_HAS_DRAFTS';
 END IF;
 RETURN NEW;
END $$;
CREATE TRIGGER review_cycles_guard BEFORE UPDATE ON review_cycles
 FOR EACH ROW EXECUTE FUNCTION ems_guard_cycle();
CREATE TRIGGER review_cycles_no_delete BEFORE DELETE ON review_cycles
 FOR EACH ROW EXECUTE FUNCTION ems_protect_history();

CREATE VIEW v_leave_balance_reconciliation AS
 SELECT e.id AS employee_id,e.annual_leave_balance AS available_days,
        coalesce(sum(l.delta),0)::bigint AS ledger_days,
        e.annual_leave_balance=coalesce(sum(l.delta),0) AS reconciled
 FROM public.employees e LEFT JOIN public.leave_balance_entries l ON l.employee_id=e.id
 GROUP BY e.id,e.annual_leave_balance;
CREATE VIEW v_current_salaries AS
 SELECT e.id AS employee_id,coalesce(h.amount,e.salary) AS amount,
        h.effective_date,e.status
 FROM public.employees e LEFT JOIN LATERAL (
  SELECT amount,effective_date FROM public.salary_history s
   WHERE s.employee_id=e.id AND s.effective_date<=(now() AT TIME ZONE 'Europe/Istanbul')::date
   ORDER BY s.effective_date DESC,s.id DESC LIMIT 1
 ) h ON true;
