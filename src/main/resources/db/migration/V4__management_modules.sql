-- Existing records remain intact. New histories begin with a labelled opening snapshot.
ALTER TABLE employees ADD COLUMN auth_version BIGINT NOT NULL DEFAULT 0;
ALTER TABLE employees ADD COLUMN phone VARCHAR(30) NOT NULL DEFAULT '';
ALTER TABLE employees ADD COLUMN bio VARCHAR(500) NOT NULL DEFAULT '';
ALTER TABLE performance_records ADD COLUMN review_status VARCHAR(15) NOT NULL DEFAULT 'PUBLISHED'
    CHECK(review_status IN ('DRAFT','PUBLISHED'));
ALTER TABLE performance_records ADD COLUMN goals VARCHAR(2000) NOT NULL DEFAULT '';
ALTER TABLE performance_records ADD COLUMN department_id BIGINT REFERENCES departments(id);
UPDATE performance_records p SET department_id=e.department_id FROM employees e WHERE e.id=p.employee_id;
ALTER TABLE performance_records ALTER COLUMN department_id SET NOT NULL;
ALTER TABLE leave_requests ADD COLUMN department_id BIGINT REFERENCES departments(id);
UPDATE leave_requests l SET department_id=e.department_id FROM employees e WHERE e.id=l.employee_id;
ALTER TABLE leave_requests ALTER COLUMN department_id SET NOT NULL;

CREATE TABLE career_history (
 id BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
 employee_id BIGINT NOT NULL REFERENCES employees(id), department_id BIGINT NOT NULL REFERENCES departments(id),
 job_title VARCHAR(100) NOT NULL, effective_date DATE NOT NULL, reason VARCHAR(500) NOT NULL,
 actor_id BIGINT REFERENCES employees(id), created_at TIMESTAMPTZ NOT NULL DEFAULT now()
);
INSERT INTO career_history(employee_id,department_id,job_title,effective_date,reason)
 SELECT id,department_id,job_title,CURRENT_DATE,'Sistem geçişi açılış kaydı; geçmiş hareketler bilinmiyor' FROM employees;
CREATE INDEX idx_career_employee ON career_history(employee_id,effective_date DESC,id DESC);

CREATE TABLE salary_history (
 id BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
 employee_id BIGINT NOT NULL REFERENCES employees(id), amount NUMERIC(12,2) NOT NULL CHECK(amount>0),
 effective_date DATE NOT NULL, reason VARCHAR(500) NOT NULL, actor_id BIGINT REFERENCES employees(id),
 created_at TIMESTAMPTZ NOT NULL DEFAULT now()
);
INSERT INTO salary_history(employee_id,amount,effective_date,reason)
 SELECT id,salary,CURRENT_DATE,'Sistem geçişi açılış ücreti; önceki ücretler bilinmiyor' FROM employees;
CREATE INDEX idx_salary_employee ON salary_history(employee_id,effective_date DESC);

CREATE TABLE audit_events (
 id BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY, actor_id BIGINT REFERENCES employees(id),
 category VARCHAR(30) NOT NULL, action VARCHAR(80) NOT NULL, subject_id BIGINT,
 description VARCHAR(500) NOT NULL, created_at TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE INDEX idx_audit_time ON audit_events(created_at DESC);
CREATE TABLE notifications (
 id BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY, employee_id BIGINT NOT NULL REFERENCES employees(id),
 title VARCHAR(200) NOT NULL, body VARCHAR(500) NOT NULL, read_at TIMESTAMPTZ,
 created_at TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE INDEX idx_notifications_owner ON notifications(employee_id,id DESC);

CREATE TABLE company_holidays (
 day DATE PRIMARY KEY, name VARCHAR(150) NOT NULL, actor_id BIGINT NOT NULL REFERENCES employees(id),
 created_at TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE TABLE leave_grants (
 id BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY, employee_id BIGINT NOT NULL REFERENCES employees(id),
 grant_year INTEGER NOT NULL CHECK(grant_year BETWEEN 2000 AND 2100), days INTEGER NOT NULL CHECK(days BETWEEN 1 AND 366),
 reason VARCHAR(500) NOT NULL, actor_id BIGINT NOT NULL REFERENCES employees(id), created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
 UNIQUE(employee_id,grant_year)
);

CREATE TABLE review_cycles (
 id BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
 period_year INTEGER NOT NULL CHECK(period_year BETWEEN 2000 AND 2100),
 period_type VARCHAR(10) NOT NULL CHECK(period_type IN ('Q1','Q2','Q3','Q4','ANNUAL')),
 due_date DATE NOT NULL, status VARCHAR(10) NOT NULL DEFAULT 'OPEN' CHECK(status IN ('OPEN','CLOSED')),
 actor_id BIGINT NOT NULL REFERENCES employees(id), created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
 UNIQUE(period_year,period_type)
);
