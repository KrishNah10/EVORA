-- =============================================================================
-- EVORA LOCAL DEVELOPMENT ONLY - EVORA roles, schema and privileges
-- Location: backend/docs/database/security/local/init/ (mounted by backend/compose.yaml)
-- Fresh volume : runs automatically from /docker-entrypoint-initdb.d.
-- Existing vol.: run once by hand as POSTGRES_USER (evora_app):
--   docker exec -i evora-postgres-dev psql -U evora_app -d evora_dev -v ON_ERROR_STOP=1 < 02-local-roles.sql
-- Idempotent; never drops or deletes anything. Transfers ownership of the
-- existing evora schema/Flyway history from evora_app to evora_migrator.
-- Passwords are NOT set here (see local password step), so this file holds no
-- secrets and is independent of POSTGRES_PASSWORD rotation.
-- =============================================================================
\set ON_ERROR_STOP on

BEGIN;

DO $guard$
BEGIN
  IF EXISTS (SELECT 1 FROM pg_roles WHERE rolname IN ('supabase_admin', 'supabase_auth_admin')) THEN
    RAISE EXCEPTION 'ABORT: Supabase roles detected - local script';
  END IF;
  IF NOT (SELECT rolsuper FROM pg_roles WHERE rolname = current_user) THEN
    RAISE EXCEPTION 'ABORT: run as the local bootstrap superuser';
  END IF;
  -- Existing EVORA roles must be safe (never silently "fix" an elevated role)
  IF EXISTS (SELECT 1 FROM pg_roles WHERE rolname IN ('evora_migrator', 'evora_app_runtime')
              AND (rolsuper OR rolcreaterole OR rolcreatedb OR rolreplication OR rolbypassrls)) THEN
    RAISE EXCEPTION 'ABORT: existing EVORA role has elevated attributes';
  END IF;
  IF EXISTS (SELECT 1 FROM pg_auth_members am JOIN pg_roles r ON r.oid IN (am.member, am.roleid)
              WHERE r.rolname IN ('evora_migrator', 'evora_app_runtime')) THEN
    RAISE EXCEPTION 'ABORT: EVORA roles have role memberships (expected none locally)';
  END IF;
END
$guard$;

DO $roles$
BEGIN
  IF to_regrole('evora_migrator') IS NULL THEN
    CREATE ROLE evora_migrator WITH LOGIN NOSUPERUSER NOCREATEDB NOCREATEROLE NOINHERIT
      NOREPLICATION NOBYPASSRLS CONNECTION LIMIT 3;
  END IF;
  IF to_regrole('evora_app_runtime') IS NULL THEN
    CREATE ROLE evora_app_runtime WITH LOGIN NOSUPERUSER NOCREATEDB NOCREATEROLE NOINHERIT
      NOREPLICATION NOBYPASSRLS CONNECTION LIMIT 10;
  END IF;
END
$roles$;

ALTER ROLE evora_migrator    SET search_path = evora;
ALTER ROLE evora_app_runtime SET search_path = evora;
ALTER ROLE evora_app_runtime SET statement_timeout = '30s';
ALTER ROLE evora_app_runtime SET idle_in_transaction_session_timeout = '60s';

DO $db$
BEGIN
  EXECUTE format('GRANT CONNECT ON DATABASE %I TO evora_migrator, evora_app_runtime', current_database());
  -- LOCAL-ONLY deviation: no migration windows locally, so V1's
  -- CREATE SCHEMA IF NOT EXISTS permission check is satisfied permanently.
  EXECUTE format('GRANT CREATE ON DATABASE %I TO evora_migrator', current_database());
END
$db$;

-- Schema: create (fresh volume) or adopt (existing volume, owned by evora_app)
CREATE SCHEMA IF NOT EXISTS evora AUTHORIZATION evora_migrator;
ALTER SCHEMA evora OWNER TO evora_migrator;

-- Adopt every existing evora relation (today: flyway_schema_history + its indexes follow)
DO $adopt$
DECLARE r record;
BEGIN
  FOR r IN SELECT c.relname, c.relkind FROM pg_class c
            WHERE c.relnamespace = 'evora'::regnamespace AND c.relkind IN ('r', 'p', 'v', 'm', 'S', 'f')
              AND c.relowner <> 'evora_migrator'::regrole
  LOOP
    EXECUTE format('ALTER %s evora.%I OWNER TO evora_migrator',
                   CASE r.relkind WHEN 'S' THEN 'SEQUENCE' WHEN 'v' THEN 'VIEW'
                                  WHEN 'm' THEN 'MATERIALIZED VIEW' WHEN 'f' THEN 'FOREIGN TABLE'
                                  ELSE 'TABLE' END, r.relname);
  END LOOP;
END
$adopt$;

SET LOCAL ROLE evora_migrator;
  REVOKE ALL ON SCHEMA evora FROM PUBLIC;
  GRANT USAGE ON SCHEMA evora TO evora_app_runtime;
  ALTER DEFAULT PRIVILEGES IN SCHEMA evora GRANT SELECT, INSERT, UPDATE, DELETE ON TABLES TO evora_app_runtime;
  ALTER DEFAULT PRIVILEGES IN SCHEMA evora GRANT USAGE, SELECT ON SEQUENCES TO evora_app_runtime;
  ALTER DEFAULT PRIVILEGES REVOKE EXECUTE ON FUNCTIONS FROM PUBLIC;
  DO $hist$ BEGIN
    IF to_regclass('evora.flyway_schema_history') IS NOT NULL THEN
      REVOKE ALL ON TABLE evora.flyway_schema_history FROM PUBLIC, evora_app_runtime;
    END IF;
  END $hist$;
RESET ROLE;

COMMIT;
