-- Keep old salary/review/leave histories for audit. Admin has no current pay.
ALTER TABLE employees ALTER COLUMN salary DROP NOT NULL;

CREATE FUNCTION ems_is_admin(employee_key bigint) RETURNS boolean
LANGUAGE sql STABLE SET search_path=pg_catalog,public AS $$
    SELECT EXISTS (
        SELECT 1 FROM public.employee_roles er
        JOIN public.roles r ON r.id=er.role_id
        WHERE er.employee_id=employee_key AND r.name='SYSTEM_ADMIN'
    )
$$;

UPDATE employees SET salary=NULL, version=version+1
WHERE ems_is_admin(id);

-- Deferred because employees and their roles are saved in the same transaction.
CREATE FUNCTION ems_check_admin_salary() RETURNS trigger
LANGUAGE plpgsql SET search_path=pg_catalog,public AS $$
DECLARE employee_key bigint; current_amount numeric;
BEGIN
    IF TG_TABLE_NAME='employees' THEN employee_key:=NEW.id;
    ELSIF TG_OP='DELETE' THEN employee_key:=OLD.employee_id;
    ELSE employee_key:=NEW.employee_id;
    END IF;
    SELECT salary INTO current_amount FROM public.employees WHERE id=employee_key;
    IF NOT FOUND THEN RETURN NULL; END IF;
    IF ems_is_admin(employee_key) <> (current_amount IS NULL) THEN
        RAISE EXCEPTION USING ERRCODE='23514',
            MESSAGE='EMS_ADMIN_NO_SALARY: admin salary must be null; employee salary is required';
    END IF;
    RETURN NULL;
END $$;

CREATE CONSTRAINT TRIGGER employees_admin_salary_check
AFTER INSERT OR UPDATE ON employees DEFERRABLE INITIALLY DEFERRED
FOR EACH ROW EXECUTE FUNCTION ems_check_admin_salary();
CREATE CONSTRAINT TRIGGER employee_roles_admin_salary_check
AFTER INSERT OR UPDATE OR DELETE ON employee_roles DEFERRABLE INITIALLY DEFERRED
FOR EACH ROW EXECUTE FUNCTION ems_check_admin_salary();

CREATE FUNCTION ems_guard_admin_subject() RETURNS trigger
LANGUAGE plpgsql SET search_path=pg_catalog,public AS $$
BEGIN
    -- Existing leave requests may still be cancelled to release reserved days.
    IF TG_TABLE_NAME='leave_requests' AND TG_OP='UPDATE' THEN
        IF NEW.status='CANCELLED' THEN RETURN NEW; END IF;
    END IF;
    IF ems_is_admin(NEW.employee_id) THEN
        RAISE EXCEPTION USING ERRCODE='23514',
            MESSAGE='EMS_ADMIN_EXEMPT: admin cannot receive salary, leave or performance reviews';
    END IF;
    RETURN NEW;
END $$;

CREATE TRIGGER salary_history_admin_guard BEFORE INSERT ON salary_history
FOR EACH ROW EXECUTE FUNCTION ems_guard_admin_subject();
CREATE TRIGGER leave_requests_admin_guard BEFORE INSERT OR UPDATE ON leave_requests
FOR EACH ROW EXECUTE FUNCTION ems_guard_admin_subject();
CREATE TRIGGER leave_grants_admin_guard BEFORE INSERT ON leave_grants
FOR EACH ROW EXECUTE FUNCTION ems_guard_admin_subject();
CREATE TRIGGER performance_admin_guard BEFORE INSERT OR UPDATE ON performance_records
FOR EACH ROW EXECUTE FUNCTION ems_guard_admin_subject();

CREATE OR REPLACE VIEW v_current_salaries AS
SELECT e.id AS employee_id,
       (CASE WHEN ems_is_admin(e.id) THEN NULL ELSE coalesce(h.amount,e.salary) END)::numeric(12,2) AS amount,
       CASE WHEN ems_is_admin(e.id) THEN NULL ELSE h.effective_date END AS effective_date,
       e.status
FROM public.employees e
LEFT JOIN LATERAL (
    SELECT s.amount,s.effective_date FROM public.salary_history s
    WHERE s.employee_id=e.id
      AND s.effective_date <= (now() AT TIME ZONE 'Europe/Istanbul')::date
    ORDER BY s.effective_date DESC,s.id DESC LIMIT 1
) h ON true;


-- Historical admin drafts remain readable but no longer block review cycles.
CREATE OR REPLACE FUNCTION ems_guard_cycle() RETURNS trigger
LANGUAGE plpgsql SET search_path=pg_catalog,public AS $$
BEGIN
    IF ROW(NEW.period_year,NEW.period_type,NEW.actor_id) IS DISTINCT FROM ROW(OLD.period_year,OLD.period_type,OLD.actor_id)
       OR (OLD.status='CLOSED' AND NEW IS DISTINCT FROM OLD) THEN
        RAISE EXCEPTION USING ERRCODE='23514',MESSAGE='EMS_REVIEW_CYCLE_IMMUTABLE';
    END IF;
    IF NEW.status='CLOSED' AND EXISTS (
        SELECT 1 FROM public.performance_records
        WHERE period_year=OLD.period_year AND period_type=OLD.period_type
          AND review_status='DRAFT' AND NOT ems_is_admin(employee_id)
    ) THEN
        RAISE EXCEPTION USING ERRCODE='23514',MESSAGE='EMS_REVIEW_CYCLE_HAS_DRAFTS';
    END IF;
    RETURN NEW;
END $$;


-- Preserve the existing separation between schema owner and runtime account.
REVOKE ALL ON FUNCTION ems_is_admin(bigint), ems_check_admin_salary(), ems_guard_admin_subject() FROM PUBLIC;
DO $$ BEGIN
    IF EXISTS (SELECT 1 FROM pg_roles WHERE rolname='ems_runtime') THEN
        GRANT EXECUTE ON FUNCTION ems_is_admin(bigint), ems_check_admin_salary(), ems_guard_admin_subject() TO ems_runtime;
    END IF;
END $$;
