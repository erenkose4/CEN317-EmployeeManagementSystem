-- =============================================================================
-- V2__seed_roles.sql  |  Sabit rol referans verileri
-- Roller uygulama tarafından oluşturulmaz/silinmez; yalnızca bu 4 rol vardır.
-- (ck_roles_name kısıtı da başka değer girilmesini engeller.)
-- =============================================================================
INSERT INTO roles (name, description) VALUES
    ('EMPLOYEE',           'Standart çalışan: kendi profili, izin talepleri ve performans kayıtları'),
    ('DEPARTMENT_MANAGER', 'Departman yöneticisi: kendi departmanının izin onayı ve performans verileri'),
    ('HR',                 'İnsan Kaynakları: tüm çalışan, maaş, izin ve performans yönetimi'),
    ('SYSTEM_ADMIN',       'Sistem yöneticisi: hesap ve rol yönetimi (maaş/izin onayı yetkisi yok)');
