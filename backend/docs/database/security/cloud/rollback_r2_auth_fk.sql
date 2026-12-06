-- =============================================================================
-- EVORA Rollback R2 - remove fk_user_profiles_auth_user (reverses P001)
-- Run by: postgres. Drops a constraint only: NO rows are deleted or modified.
-- Effect: auth.users deletions stop cascading into evora until P001 is re-run.
-- =============================================================================
\set ON_ERROR_STOP on

BEGIN;
SET LOCAL lock_timeout = '5s';
SET LOCAL statement_timeout = '60s';
SET LOCAL search_path = pg_catalog;

DO $pre$
BEGIN
  IF current_user <> 'postgres' OR session_user <> 'postgres' THEN
    RAISE EXCEPTION 'ABORT: must run as postgres';
  END IF;
  IF NOT EXISTS (SELECT 1 FROM pg_constraint WHERE conname = 'fk_user_profiles_auth_user'
                  AND conrelid = (SELECT c.oid FROM pg_class c JOIN pg_namespace n ON n.oid = c.relnamespace WHERE n.nspname = 'evora' AND c.relname = 'user_profiles' AND c.relkind = 'r')) THEN
    RAISE EXCEPTION 'ABORT: fk_user_profiles_auth_user not present - nothing to roll back';
  END IF;
  IF EXISTS (SELECT 1 FROM pg_auth_members
              WHERE roleid = 'evora_migrator'::regrole
                AND NOT (member = 'postgres'::regrole AND admin_option AND NOT inherit_option AND NOT set_option)) THEN
    RAISE EXCEPTION 'ABORT: unexpected membership in evora_migrator';
  END IF;
  -- Nothing else may depend on this constraint
  IF EXISTS (SELECT 1 FROM pg_depend d JOIN pg_constraint c ON c.oid = d.refobjid
              WHERE d.refclassid = 'pg_constraint'::regclass AND c.conname = 'fk_user_profiles_auth_user'
                AND d.deptype = 'n') THEN
    RAISE EXCEPTION 'ABORT: objects depend on fk_user_profiles_auth_user';
  END IF;
END
$pre$;

GRANT evora_migrator TO postgres WITH INHERIT TRUE, SET FALSE;
ALTER TABLE evora.user_profiles DROP CONSTRAINT fk_user_profiles_auth_user RESTRICT;
REVOKE evora_migrator FROM postgres;

DO $post$
BEGIN
  IF EXISTS (SELECT 1 FROM pg_constraint WHERE conname = 'fk_user_profiles_auth_user') THEN
    RAISE EXCEPTION 'POST: constraint still present';
  END IF;
  IF pg_has_role('postgres', 'evora_migrator', 'USAGE') OR pg_has_role('postgres', 'evora_migrator', 'SET') THEN
    RAISE EXCEPTION 'POST: temporary membership not removed';
  END IF;
  RAISE NOTICE 'R2 post-conditions: OK';
END
$post$;

COMMIT;
