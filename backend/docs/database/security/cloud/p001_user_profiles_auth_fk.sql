-- =============================================================================
-- EVORA P001 - Privileged post-migration step: evora.user_profiles -> auth.users
-- Run by: postgres (psql), AFTER Flyway V2 created evora.user_profiles and
--         BEFORE evora_app_runtime is allowed to connect.
-- Why not in Flyway: evora_migrator cannot hold REFERENCES on auth.users
--   (postgres has REFERENCES without GRANT OPTION; owner supabase_auth_admin is
--   a reserved role). postgres supplies REFERENCES as current_user and borrows
--   evora_migrator's table ownership via a transaction-scoped INHERIT membership.
-- Lives OUTSIDE db/migration so Flyway never executes it.
-- =============================================================================
\set ON_ERROR_STOP on

BEGIN;
SET LOCAL lock_timeout = '5s';          -- ShareRowExclusiveLock on auth.users: fail fast
SET LOCAL statement_timeout = '120s';
SET LOCAL search_path = pg_catalog;

DO $pre$
BEGIN
  IF current_user <> 'postgres' OR session_user <> 'postgres' THEN
    RAISE EXCEPTION 'ABORT: must run as postgres (got %/%)', session_user, current_user;
  END IF;
  IF (SELECT rolsuper FROM pg_roles WHERE rolname = current_user) THEN
    RAISE EXCEPTION 'ABORT: superuser session - use the local variant instead';
  END IF;
  -- catalog lookups only: postgres has no USAGE on evora before the temporary grant
  IF (SELECT c.oid FROM pg_class c JOIN pg_namespace n ON n.oid = c.relnamespace WHERE n.nspname = 'evora' AND c.relname = 'user_profiles' AND c.relkind = 'r') IS NULL THEN
    RAISE EXCEPTION 'ABORT: evora.user_profiles does not exist (run Flyway V2 first)';
  END IF;
  IF (SELECT relowner FROM pg_class WHERE oid = (SELECT c.oid FROM pg_class c JOIN pg_namespace n ON n.oid = c.relnamespace WHERE n.nspname = 'evora' AND c.relname = 'user_profiles' AND c.relkind = 'r')) <> 'evora_migrator'::regrole THEN
    RAISE EXCEPTION 'ABORT: evora.user_profiles not owned by evora_migrator';
  END IF;
  IF EXISTS (SELECT 1 FROM pg_constraint WHERE conname = 'fk_user_profiles_auth_user'
              AND conrelid = (SELECT c.oid FROM pg_class c JOIN pg_namespace n ON n.oid = c.relnamespace WHERE n.nspname = 'evora' AND c.relname = 'user_profiles' AND c.relkind = 'r')) THEN
    RAISE EXCEPTION 'ABORT: fk_user_profiles_auth_user already exists';
  END IF;
  -- Membership baseline: only the implicit ADMIN-only row may exist
  IF EXISTS (SELECT 1 FROM pg_auth_members
              WHERE roleid = 'evora_migrator'::regrole
                AND NOT (member = 'postgres'::regrole AND admin_option AND NOT inherit_option AND NOT set_option)) THEN
    RAISE EXCEPTION 'ABORT: unexpected membership in evora_migrator';
  END IF;
  IF NOT has_table_privilege('postgres', 'auth.users', 'REFERENCES') THEN
    RAISE EXCEPTION 'ABORT: postgres lacks REFERENCES on auth.users';
  END IF;
  -- Runtime must be quiesced (migration window)
  IF EXISTS (SELECT 1 FROM pg_stat_activity WHERE usename = 'evora_app_runtime') THEN
    RAISE EXCEPTION 'ABORT: evora_app_runtime sessions are active';
  END IF;
END
$pre$;

-- Transaction-scoped: rolled back automatically if anything below fails.
GRANT evora_migrator TO postgres WITH INHERIT TRUE, SET FALSE;

DO $orphans$
DECLARE v_n bigint;
BEGIN
  SELECT count(*) INTO v_n FROM evora.user_profiles p
   WHERE NOT EXISTS (SELECT 1 FROM auth.users u WHERE u.id = p.id);
  IF v_n > 0 THEN
    RAISE EXCEPTION 'ABORT: % orphan user_profiles rows (no matching auth.users id)', v_n;
  END IF;
END
$orphans$;

ALTER TABLE evora.user_profiles
  ADD CONSTRAINT fk_user_profiles_auth_user
  FOREIGN KEY (id) REFERENCES auth.users (id) ON DELETE CASCADE;

REVOKE evora_migrator FROM postgres;    -- GRANTED BY postgres (current_user)

DO $post$
BEGIN
  PERFORM 1 FROM pg_constraint
   WHERE conname = 'fk_user_profiles_auth_user' AND conrelid = (SELECT c.oid FROM pg_class c JOIN pg_namespace n ON n.oid = c.relnamespace WHERE n.nspname = 'evora' AND c.relname = 'user_profiles' AND c.relkind = 'r')
     AND confrelid = 'auth.users'::regclass AND contype = 'f' AND convalidated
     AND confdeltype = 'c' AND confupdtype = 'a';
  IF NOT FOUND THEN RAISE EXCEPTION 'POST: FK missing or not validated'; END IF;
  IF pg_has_role('postgres', 'evora_migrator', 'USAGE') OR pg_has_role('postgres', 'evora_migrator', 'SET') THEN
    RAISE EXCEPTION 'POST: temporary membership not removed';
  END IF;
  IF (SELECT count(*) FROM pg_auth_members WHERE roleid = 'evora_migrator'::regrole) <> 1 THEN
    RAISE EXCEPTION 'POST: membership rows differ from baseline';
  END IF;
  RAISE NOTICE 'P001 post-conditions: OK';
END
$post$;

COMMIT;
