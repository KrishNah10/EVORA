-- =============================================================================
-- EVORA LOCAL DEVELOPMENT ONLY - minimal Supabase auth.users stub
-- Location: backend/docs/database/security/local/init/ (mounted by backend/compose.yaml)
-- Mounted into /docker-entrypoint-initdb.d (fresh volume) and run once by hand
-- on an existing volume. No roles, no passwords, no EVORA objects: it is
-- deliberately independent of local role/password management.
-- Idempotent. Runs as the container bootstrap superuser (POSTGRES_USER).
-- =============================================================================
\set ON_ERROR_STOP on

DO $guard$
BEGIN
  IF EXISTS (SELECT 1 FROM pg_roles WHERE rolname IN ('supabase_admin', 'supabase_auth_admin')) THEN
    RAISE EXCEPTION 'ABORT: Supabase roles detected - this stub must never run against Supabase';
  END IF;
  IF NOT (SELECT rolsuper FROM pg_roles WHERE rolname = current_user) THEN
    RAISE EXCEPTION 'ABORT: run as the local bootstrap superuser';
  END IF;
END
$guard$;

CREATE SCHEMA IF NOT EXISTS auth;
CREATE TABLE IF NOT EXISTS auth.users (
  id         uuid        PRIMARY KEY,
  email      text,
  created_at timestamptz NOT NULL DEFAULT now()
);
COMMENT ON TABLE auth.users IS 'LOCAL STUB of Supabase auth.users (id only is contractually relied upon).';

-- Same exposure as cloud for EVORA roles: none.
REVOKE ALL ON SCHEMA auth FROM PUBLIC;
REVOKE ALL ON TABLE auth.users FROM PUBLIC;
