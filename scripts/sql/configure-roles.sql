-- Creates the limited runtime roles. Used by scripts/database.sh configure and scripts/render_database.sh.
-- Requires the EMS_APP_DB_PASSWORD environment variable for psql.
\getenv app_password EMS_APP_DB_PASSWORD
SELECT 'CREATE ROLE ems_runtime NOLOGIN NOSUPERUSER NOCREATEDB NOCREATEROLE NOREPLICATION NOBYPASSRLS'
 WHERE NOT EXISTS(SELECT 1 FROM pg_roles WHERE rolname='ems_runtime') \gexec
SELECT format('CREATE ROLE ems_app LOGIN INHERIT NOSUPERUSER NOCREATEDB NOCREATEROLE NOREPLICATION NOBYPASSRLS PASSWORD %L', :'app_password')
 WHERE NOT EXISTS(SELECT 1 FROM pg_roles WHERE rolname='ems_app') \gexec
DO $$ BEGIN
 IF EXISTS(SELECT 1 FROM pg_roles WHERE rolname IN('ems_app','ems_runtime') AND (rolsuper OR rolcreatedb OR rolcreaterole OR rolreplication OR rolbypassrls)) THEN
  RAISE EXCEPTION 'Existing runtime role is privileged; manual review is required';
 END IF;
END $$;
GRANT ems_runtime TO ems_app;
SELECT format('GRANT CONNECT ON DATABASE %I TO ems_runtime',current_database()) \gexec
GRANT USAGE ON SCHEMA public TO ems_runtime;
