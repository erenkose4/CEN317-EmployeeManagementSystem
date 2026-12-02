INSERT INTO salary_history (employee_id, amount, effective_date, reason)
SELECT e.id, e.salary, e.hire_date, 'İşe giriş ücreti'
FROM employees e
WHERE (e.employee_number, e.email) IN (
    ('DEMO001', 'admin@demo.example'),
    ('DEMO002', 'hr@demo.example'),
    ('DEMO003', 'manager@demo.example'),
    ('DEMO004', 'employee@demo.example')
)
AND NOT EXISTS (SELECT 1 FROM salary_history s WHERE s.employee_id = e.id);

CREATE OR REPLACE VIEW v_current_salaries AS
SELECT e.id AS employee_id, coalesce(h.amount, e.salary) AS amount,
       h.effective_date, e.status
FROM public.employees e
LEFT JOIN LATERAL (
    SELECT s.amount, s.effective_date
    FROM public.salary_history s
    WHERE s.employee_id = e.id
      AND s.effective_date <= (now() AT TIME ZONE 'Europe/Istanbul')::date
    ORDER BY s.effective_date DESC, s.id DESC
    LIMIT 1
) h ON true;
