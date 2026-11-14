-- =============================================================================
-- V3__allow_cancelled_draft.sql
-- DÜZELTME (V1'deki hata): ck_leave_requests_submitted, DRAFT dışındaki her durumda
-- submitted_at zorunlu kılıyordu; bu yüzden hiç gönderilmemiş bir TASLAK iptal edilince
-- (DRAFT -> CANCELLED) satır kaydedilemiyordu. İptal edilmiş taslağın gönderim zamanı olmaz.
-- V1 düzenlenmez (uygulanmış migrasyon değiştirilirse Flyway checksum hatası verir).
-- =============================================================================
ALTER TABLE leave_requests DROP CONSTRAINT ck_leave_requests_submitted;

ALTER TABLE leave_requests ADD CONSTRAINT ck_leave_requests_submitted
    CHECK (status IN ('DRAFT', 'CANCELLED') OR submitted_at IS NOT NULL);
