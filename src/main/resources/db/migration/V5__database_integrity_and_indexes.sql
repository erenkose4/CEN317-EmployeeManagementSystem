-- Additive migration: no original table/column is removed and no existing value is rewritten.
ALTER TABLE employees ADD CONSTRAINT ck_employees_required_text
    CHECK (length(btrim(employee_number))>0 AND length(btrim(first_name))>0
       AND length(btrim(last_name))>0 AND length(btrim(job_title))>0 AND length(btrim(password_hash))>0);
ALTER TABLE employees ADD CONSTRAINT ck_employees_versions CHECK(version>=0 AND auth_version>=0);
ALTER TABLE departments ADD CONSTRAINT ck_departments_required_name CHECK(length(btrim(name))>0);
ALTER TABLE salary_history ADD CONSTRAINT ck_salary_reason CHECK(length(btrim(reason))>0);
ALTER TABLE career_history ADD CONSTRAINT ck_career_required_text CHECK(length(btrim(job_title))>0 AND length(btrim(reason))>0);
ALTER TABLE leave_grants ADD CONSTRAINT ck_leave_grants_reason CHECK(length(btrim(reason))>0);
ALTER TABLE company_holidays ADD CONSTRAINT ck_holiday_name CHECK(length(btrim(name))>0);
ALTER TABLE audit_events ADD CONSTRAINT ck_audit_required_text
    CHECK(length(btrim(category))>0 AND length(btrim(action))>0 AND length(btrim(description))>0);
ALTER TABLE notifications ADD CONSTRAINT ck_notification_title CHECK(length(btrim(title))>0);

-- Historical records already existed before explicit review cycles were introduced.
-- Create CLOSED reference cycles, without claiming that their original due dates are known.
INSERT INTO review_cycles(period_year,period_type,due_date,status,actor_id)
 SELECT p.period_year,p.period_type,(max(p.updated_at) AT TIME ZONE 'Europe/Istanbul')::date,
        'CLOSED',min(p.reviewer_id)
 FROM performance_records p
 GROUP BY p.period_year,p.period_type
 ON CONFLICT(period_year,period_type) DO NOTHING;
ALTER TABLE performance_records ADD CONSTRAINT fk_performance_cycle
 FOREIGN KEY(period_year,period_type) REFERENCES review_cycles(period_year,period_type) ON DELETE RESTRICT;

CREATE INDEX idx_employees_department_status_id ON employees(department_id,status,id DESC);
CREATE INDEX idx_employees_status_id ON employees(status,id DESC);
CREATE INDEX idx_leave_employee_id_desc ON leave_requests(employee_id,id DESC);
CREATE INDEX idx_leave_snapshot_department_dates ON leave_requests(department_id,start_date,end_date);
CREATE INDEX idx_leave_pending_queue ON leave_requests(status,id DESC)
 WHERE status IN ('PENDING_MANAGER_APPROVAL','PENDING_HR_APPROVAL');
CREATE INDEX idx_leave_manager_reviewer ON leave_requests(manager_reviewer_id) WHERE manager_reviewer_id IS NOT NULL;
CREATE INDEX idx_leave_hr_reviewer ON leave_requests(hr_reviewer_id) WHERE hr_reviewer_id IS NOT NULL;
CREATE INDEX idx_performance_employee_period ON performance_records(employee_id,period_year DESC,period_type,id DESC);
CREATE INDEX idx_performance_published_department ON performance_records(department_id,period_year,period_type)
 WHERE review_status='PUBLISHED';
CREATE INDEX idx_salary_effective_latest ON salary_history(employee_id,effective_date DESC,id DESC) INCLUDE(amount);
CREATE INDEX idx_salary_actor ON salary_history(actor_id) WHERE actor_id IS NOT NULL;
CREATE INDEX idx_career_department ON career_history(department_id);
CREATE INDEX idx_career_actor ON career_history(actor_id) WHERE actor_id IS NOT NULL;
CREATE INDEX idx_audit_actor_id ON audit_events(actor_id,id DESC);
CREATE INDEX idx_audit_subject_id ON audit_events(subject_id,id DESC) WHERE subject_id IS NOT NULL;
CREATE INDEX idx_audit_category_id ON audit_events(category,id DESC);
CREATE INDEX idx_notifications_unread ON notifications(employee_id,id DESC) WHERE read_at IS NULL;
CREATE INDEX idx_leave_grants_actor ON leave_grants(actor_id);
CREATE INDEX idx_review_cycles_actor ON review_cycles(actor_id);
CREATE INDEX idx_holidays_actor ON company_holidays(actor_id);
