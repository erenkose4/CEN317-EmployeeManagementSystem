-- =============================================================================
-- V1__init_schema.sql  |  Employee Management System (EMS)  |  CEN317
-- Hedef veritabanı : PostgreSQL 15+ (PostgreSQL 16 üzerinde test edildi)
--
-- TASARIM İLKESİ: Uygulama katmanı (Service) kuralları uygular, veritabanı ise
-- "son savunma hattı" olarak aynı kuralları kısıtlarla garanti eder.
-- Enum değerleri Java enum'larıyla BİREBİR aynı olmalıdır (domain/enums).
-- =============================================================================

-- İzin takvimi çakışmasını DB seviyesinde engellemek için (EXCLUDE kısıtı).
-- btree_gist, PG13+ sürümlerinde "trusted extension"dır; DB sahibi kurabilir.
CREATE EXTENSION IF NOT EXISTS btree_gist;

-- -----------------------------------------------------------------------------
-- 1) ROLES  — katı RBAC: yalnızca 4 sabit rol
-- -----------------------------------------------------------------------------
CREATE TABLE roles (
    id          BIGINT       GENERATED ALWAYS AS IDENTITY,
    name        VARCHAR(30)  NOT NULL,
    description VARCHAR(200),
    created_at  TIMESTAMPTZ  NOT NULL DEFAULT now(),
    updated_at  TIMESTAMPTZ  NOT NULL DEFAULT now(),
    version     BIGINT       NOT NULL DEFAULT 0,

    CONSTRAINT pk_roles      PRIMARY KEY (id),
    CONSTRAINT uq_roles_name UNIQUE (name),
    CONSTRAINT ck_roles_name CHECK (name IN ('EMPLOYEE', 'DEPARTMENT_MANAGER', 'HR', 'SYSTEM_ADMIN'))
);

-- -----------------------------------------------------------------------------
-- 2) DEPARTMENTS
--    manager_id -> employees ilişkisi, employees tablosu oluşturulduktan sonra
--    eklenir (iki tablo birbirine referans verdiği için döngüsel bağımlılık).
-- -----------------------------------------------------------------------------
CREATE TABLE departments (
    id          BIGINT       GENERATED ALWAYS AS IDENTITY,
    code        VARCHAR(20)  NOT NULL,
    name        VARCHAR(100) NOT NULL,
    description VARCHAR(500),
    manager_id  BIGINT,
    created_at  TIMESTAMPTZ  NOT NULL DEFAULT now(),
    updated_at  TIMESTAMPTZ  NOT NULL DEFAULT now(),
    version     BIGINT       NOT NULL DEFAULT 0,

    CONSTRAINT pk_departments         PRIMARY KEY (id),
    CONSTRAINT uq_departments_code    UNIQUE (code),
    CONSTRAINT uq_departments_name    UNIQUE (name),
    -- Bir çalışan en fazla BİR departmanın yöneticisi olabilir (NULL'lar çakışmaz).
    CONSTRAINT uq_departments_manager UNIQUE (manager_id),
    CONSTRAINT ck_departments_code    CHECK (code ~ '^[A-Z0-9_]+$')
);

-- -----------------------------------------------------------------------------
-- 3) EMPLOYEES
-- -----------------------------------------------------------------------------
CREATE TABLE employees (
    id                   BIGINT        GENERATED ALWAYS AS IDENTITY,
    employee_number      VARCHAR(20)   NOT NULL,
    first_name           VARCHAR(80)   NOT NULL,
    last_name            VARCHAR(80)   NOT NULL,
    email                VARCHAR(255)  NOT NULL,
    password_hash        VARCHAR(255)  NOT NULL,          -- BCrypt/Argon2 özeti; asla düz parola değil
    job_title            VARCHAR(100)  NOT NULL,
    department_id        BIGINT        NOT NULL,
    hire_date            DATE          NOT NULL,
    termination_date     DATE,
    status               VARCHAR(20)   NOT NULL DEFAULT 'ACTIVE',
    salary               NUMERIC(12,2) NOT NULL,          -- aylık brüt maaş
    annual_leave_balance INTEGER       NOT NULL DEFAULT 14, -- kalan yıllık izin (gün)
    created_at           TIMESTAMPTZ   NOT NULL DEFAULT now(),
    updated_at           TIMESTAMPTZ   NOT NULL DEFAULT now(),
    version              BIGINT        NOT NULL DEFAULT 0,

    CONSTRAINT pk_employees PRIMARY KEY (id),
    CONSTRAINT uq_employees_number UNIQUE (employee_number),
    -- Hedef-tarafı kısıt: departments(manager_id, id) -> employees(id, department_id)
    -- bileşik FK'sinin çalışabilmesi için gerekli (aşağıya bakın).
    CONSTRAINT uq_employees_id_department UNIQUE (id, department_id),
    CONSTRAINT fk_employees_department FOREIGN KEY (department_id)
        REFERENCES departments (id) ON DELETE RESTRICT,

    CONSTRAINT ck_employees_status CHECK (status IN ('ACTIVE', 'SUSPENDED', 'TERMINATED')),
    CONSTRAINT ck_employees_salary CHECK (salary > 0),
    CONSTRAINT ck_employees_leave_balance CHECK (annual_leave_balance >= 0),
    CONSTRAINT ck_employees_email CHECK (email ~ '^[^@[:space:]]+@[^@[:space:]]+\.[^@[:space:]]+$'),
    CONSTRAINT ck_employees_termination_after_hire
        CHECK (termination_date IS NULL OR termination_date >= hire_date),
    -- İşten ayrılma tarihi ile TERMINATED durumu birbirinden bağımsız olamaz.
    CONSTRAINT ck_employees_termination_status
        CHECK ((status = 'TERMINATED') = (termination_date IS NOT NULL))
);

-- E-posta büyük/küçük harfe duyarsız tekil olmalı (Ali@x.com == ali@x.com).
CREATE UNIQUE INDEX uq_employees_email_lower ON employees (lower(email));
CREATE INDEX idx_employees_department ON employees (department_id);
CREATE INDEX idx_employees_status     ON employees (status);

-- Departman yöneticisi, KENDİ departmanının çalışanı olmak zorundadır.
-- (manager_id, id) çifti, employees(id, department_id) çiftiyle eşleşmelidir.
-- manager_id NULL ise (MATCH SIMPLE) kontrol yapılmaz -> departman yöneticisiz olabilir.
-- Yönetici başka departmana taşınmaya çalışılırsa veya silinirse DB reddeder.
ALTER TABLE departments
    ADD CONSTRAINT fk_departments_manager FOREIGN KEY (manager_id, id)
        REFERENCES employees (id, department_id) ON DELETE RESTRICT;

-- -----------------------------------------------------------------------------
-- 4) EMPLOYEE_ROLES  — Çalışan <-> Rol (çoktan çoğa) bağlantı tablosu
-- -----------------------------------------------------------------------------
CREATE TABLE employee_roles (
    employee_id BIGINT NOT NULL,
    role_id     BIGINT NOT NULL,

    CONSTRAINT pk_employee_roles PRIMARY KEY (employee_id, role_id),
    CONSTRAINT fk_employee_roles_employee FOREIGN KEY (employee_id)
        REFERENCES employees (id) ON DELETE CASCADE,
    CONSTRAINT fk_employee_roles_role FOREIGN KEY (role_id)
        REFERENCES roles (id) ON DELETE RESTRICT
);
CREATE INDEX idx_employee_roles_role ON employee_roles (role_id);

-- -----------------------------------------------------------------------------
-- 5) LEAVE_REQUESTS  — izin talepleri (iş akışı durumu status kolonunda)
-- -----------------------------------------------------------------------------
CREATE TABLE leave_requests (
    id                  BIGINT       GENERATED ALWAYS AS IDENTITY,
    employee_id         BIGINT       NOT NULL,             -- talebi açan çalışan
    leave_type          VARCHAR(20)  NOT NULL,
    start_date          DATE         NOT NULL,
    end_date            DATE         NOT NULL,             -- dahil
    total_days          INTEGER      NOT NULL,             -- iş günü; Service hesaplar
    reason              VARCHAR(500),
    status              VARCHAR(30)  NOT NULL DEFAULT 'DRAFT',
    submitted_at        TIMESTAMPTZ,

    manager_reviewer_id BIGINT,                            -- 1. kademe: departman yöneticisi
    manager_reviewed_at TIMESTAMPTZ,
    manager_comment     VARCHAR(500),

    hr_reviewer_id      BIGINT,                            -- 2. kademe: İK
    hr_reviewed_at      TIMESTAMPTZ,
    hr_comment          VARCHAR(500),

    created_at          TIMESTAMPTZ  NOT NULL DEFAULT now(),
    updated_at          TIMESTAMPTZ  NOT NULL DEFAULT now(),
    version             BIGINT       NOT NULL DEFAULT 0,   -- iyimser kilit: eşzamanlı onay koruması

    CONSTRAINT pk_leave_requests PRIMARY KEY (id),
    CONSTRAINT fk_leave_requests_employee FOREIGN KEY (employee_id)
        REFERENCES employees (id) ON DELETE RESTRICT,
    CONSTRAINT fk_leave_requests_manager_reviewer FOREIGN KEY (manager_reviewer_id)
        REFERENCES employees (id) ON DELETE RESTRICT,
    CONSTRAINT fk_leave_requests_hr_reviewer FOREIGN KEY (hr_reviewer_id)
        REFERENCES employees (id) ON DELETE RESTRICT,

    CONSTRAINT ck_leave_requests_type
        CHECK (leave_type IN ('ANNUAL', 'SICK', 'UNPAID', 'EXCUSE')),
    CONSTRAINT ck_leave_requests_status
        CHECK (status IN ('DRAFT', 'PENDING_MANAGER_APPROVAL', 'PENDING_HR_APPROVAL',
                          'APPROVED', 'REJECTED', 'CANCELLED')),
    CONSTRAINT ck_leave_requests_dates CHECK (end_date >= start_date),
    -- İş günü sayısı pozitif olmalı ve takvim günü sayısını aşamaz.
    CONSTRAINT ck_leave_requests_total_days
        CHECK (total_days > 0 AND total_days <= (end_date - start_date + 1)),

    -- Gönderilmiş her talepte gönderim zamanı olmalı (yalnızca DRAFT hariç).
    CONSTRAINT ck_leave_requests_submitted
        CHECK (status = 'DRAFT' OR submitted_at IS NOT NULL),
    -- Değerlendiren kişi ile değerlendirme zamanı birlikte dolu/boş olmalı.
    CONSTRAINT ck_leave_requests_manager_review_pair
        CHECK ((manager_reviewer_id IS NULL) = (manager_reviewed_at IS NULL)),
    CONSTRAINT ck_leave_requests_hr_review_pair
        CHECK ((hr_reviewer_id IS NULL) = (hr_reviewed_at IS NULL)),
    -- Kimse kendi talebini onaylayamaz/reddedemez (görevler ayrılığı).
    CONSTRAINT ck_leave_requests_no_self_review
        CHECK (manager_reviewer_id IS DISTINCT FROM employee_id
           AND hr_reviewer_id      IS DISTINCT FROM employee_id),
    -- ONAYLANDI durumuna İK onayı olmadan geçilemez.
    CONSTRAINT ck_leave_requests_approved_has_hr
        CHECK (status <> 'APPROVED' OR hr_reviewer_id IS NOT NULL),
    -- REDDEDİLDİ durumunda en az bir değerlendiren kişi kayıtlı olmalı.
    CONSTRAINT ck_leave_requests_rejected_has_reviewer
        CHECK (status <> 'REJECTED' OR manager_reviewer_id IS NOT NULL OR hr_reviewer_id IS NOT NULL)
);

-- Aynı çalışanın "takvimi işgal eden" (beklemede/onaylı) talepleri çakışamaz.
-- DRAFT, REJECTED ve CANCELLED talepler takvimi işgal etmez.
-- Bu liste, Java tarafında LeaveStatus.occupiesCalendar() ile aynı tutulmalıdır.
ALTER TABLE leave_requests
    ADD CONSTRAINT ex_leave_requests_no_overlap
    EXCLUDE USING gist (
        employee_id WITH =,
        daterange(start_date, end_date, '[]') WITH &&
    ) WHERE (status IN ('PENDING_MANAGER_APPROVAL', 'PENDING_HR_APPROVAL', 'APPROVED'));

CREATE INDEX idx_leave_requests_employee_start ON leave_requests (employee_id, start_date);
CREATE INDEX idx_leave_requests_status         ON leave_requests (status);

-- -----------------------------------------------------------------------------
-- 6) PERFORMANCE_RECORDS  — dönemlik performans değerlendirmeleri
--    5 yetkinlik puanı (1-5): radar grafiği için doğrudan kullanılabilir.
--    Genel puan saklanmaz (türetilmiş veri); sorgu/@Formula ile hesaplanır.
-- -----------------------------------------------------------------------------
CREATE TABLE performance_records (
    id                  BIGINT        GENERATED ALWAYS AS IDENTITY,
    employee_id         BIGINT        NOT NULL,           -- değerlendirilen
    reviewer_id         BIGINT        NOT NULL,           -- değerlendiren
    period_year         INTEGER       NOT NULL,
    period_type         VARCHAR(10)   NOT NULL,
    quality_score       INTEGER       NOT NULL,
    productivity_score  INTEGER       NOT NULL,
    teamwork_score      INTEGER       NOT NULL,
    communication_score INTEGER       NOT NULL,
    initiative_score    INTEGER       NOT NULL,
    comments            VARCHAR(2000),
    created_at          TIMESTAMPTZ   NOT NULL DEFAULT now(),
    updated_at          TIMESTAMPTZ   NOT NULL DEFAULT now(),
    version             BIGINT        NOT NULL DEFAULT 0,

    CONSTRAINT pk_performance_records PRIMARY KEY (id),
    CONSTRAINT fk_performance_employee FOREIGN KEY (employee_id)
        REFERENCES employees (id) ON DELETE RESTRICT,
    CONSTRAINT fk_performance_reviewer FOREIGN KEY (reviewer_id)
        REFERENCES employees (id) ON DELETE RESTRICT,

    -- Bir çalışan için aynı dönemde tek kayıt.
    CONSTRAINT uq_performance_employee_period UNIQUE (employee_id, period_year, period_type),
    CONSTRAINT ck_performance_year   CHECK (period_year BETWEEN 2000 AND 2100),
    CONSTRAINT ck_performance_period CHECK (period_type IN ('Q1', 'Q2', 'Q3', 'Q4', 'ANNUAL')),
    CONSTRAINT ck_performance_quality       CHECK (quality_score       BETWEEN 1 AND 5),
    CONSTRAINT ck_performance_productivity  CHECK (productivity_score  BETWEEN 1 AND 5),
    CONSTRAINT ck_performance_teamwork      CHECK (teamwork_score      BETWEEN 1 AND 5),
    CONSTRAINT ck_performance_communication CHECK (communication_score BETWEEN 1 AND 5),
    CONSTRAINT ck_performance_initiative    CHECK (initiative_score    BETWEEN 1 AND 5),
    -- Kişi kendi performans kaydını değerlendiremez.
    CONSTRAINT ck_performance_no_self_review CHECK (reviewer_id <> employee_id)
);

CREATE INDEX idx_performance_reviewer ON performance_records (reviewer_id);
-- Dashboard sorguları: "şu dönemde departman ortalamaları"
CREATE INDEX idx_performance_period ON performance_records (period_year, period_type);
