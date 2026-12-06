-- =============================================================================
-- EVORA Phase 2 Step 3 - Final role & schema provisioning (Supabase Cloud)
-- Run ONLY with explicit project-owner approval.
-- Client : psql (NOT the Supabase SQL editor: passwords are set with \password)
-- Login  : postgres.<project-ref> via Session Pooler :5432 (sslmode=require)
-- Effect : creates evora_migrator, evora_app_runtime, schema evora (empty),
--          schema/default privileges. Single transaction: all-or-nothing.
-- =============================================================================
\set ON_ERROR_STOP on
\set QUIET on

BEGIN;
SET LOCAL lock_timeout = '5s';
SET LOCAL statement_timeout = '60s';
SET LOCAL search_path = pg_catalog;

-- -----------------------------------------------------------------------------
-- 0. Pre-flight baseline gate: abort on ANY deviation from the expected state.
-- -----------------------------------------------------------------------------
DO $pre$
DECLARE
  v_bad text;
BEGIN
  -- Executing identity
  IF current_user <> 'postgres' OR session_user <> 'postgres' THEN
    RAISE EXCEPTION 'ABORT: must run as session/current user postgres (got %/%)', session_user, current_user;
  END IF;
  IF current_database() <> 'postgres' THEN
    RAISE EXCEPTION 'ABORT: wrong database %', current_database();
  END IF;
  IF current_setting('server_version_num')::int < 170000 THEN
    RAISE EXCEPTION 'ABORT: PostgreSQL 17+ required (got %)', current_setting('server_version');
  END IF;

  -- postgres role must be the non-superuser CREATEROLE role observed on 2026-12-06
  PERFORM 1 FROM pg_roles WHERE rolname = 'postgres'
     AND NOT rolsuper AND rolcreaterole AND rolinherit;
  IF NOT FOUND THEN
    RAISE EXCEPTION 'ABORT: postgres role attributes differ from baseline (expect NOSUPERUSER CREATEROLE INHERIT)';
  END IF;

  -- createrole_self_grant changes the implicit membership postgres receives
  IF current_setting('createrole_self_grant') <> '' THEN
    RAISE EXCEPTION 'ABORT: createrole_self_grant=% (expected empty)', current_setting('createrole_self_grant');
  END IF;

  -- Prerequisites for the later auth.users FK procedure
  IF NOT has_schema_privilege('postgres', 'auth', 'USAGE')
     OR NOT has_table_privilege('postgres', 'auth.users', 'REFERENCES') THEN
    RAISE EXCEPTION 'ABORT: postgres lacks USAGE on auth or REFERENCES on auth.users';
  END IF;
  PERFORM 1 FROM pg_constraint c JOIN pg_attribute a
      ON a.attrelid = c.conrelid AND a.attnum = ANY (c.conkey)
   WHERE c.conrelid = 'auth.users'::regclass AND c.contype = 'p'
     AND array_length(c.conkey, 1) = 1 AND a.attname = 'id' AND a.atttypid = 'uuid'::regtype;
  IF NOT FOUND THEN
    RAISE EXCEPTION 'ABORT: auth.users(id uuid) primary key not found';
  END IF;

  -- Clean slate: no EVORA roles, no evora schema, nothing referencing those names
  SELECT string_agg(rolname, ', ') INTO v_bad FROM pg_roles WHERE rolname ILIKE 'evora%';
  IF v_bad IS NOT NULL THEN
    RAISE EXCEPTION 'ABORT: EVORA role(s) already exist: % - run verify_readonly.sql instead', v_bad;
  END IF;
  IF to_regnamespace('evora') IS NOT NULL THEN
    RAISE EXCEPTION 'ABORT: schema evora already exists';
  END IF;

  -- Database-level baseline: PUBLIC has CONNECT+TEMP, never CREATE
  IF has_database_privilege('public', current_database(), 'CREATE') THEN
    RAISE EXCEPTION 'ABORT: PUBLIC has CREATE on database (unexpected baseline)';
  END IF;

  -- No global (all-schema) default ACLs that would leak grants onto evora objects
  SELECT string_agg(pg_get_userbyid(defaclrole) || ':' || defaclobjtype::text, ', ') INTO v_bad
    FROM pg_default_acl WHERE defaclnamespace = 0;
  IF v_bad IS NOT NULL THEN
    RAISE EXCEPTION 'ABORT: unexpected global default ACLs: %', v_bad;
  END IF;
END
$pre$;

-- -----------------------------------------------------------------------------
-- 1. Roles. No passwords here (set afterwards with \password, hashed client-side,
--    so plaintext never reaches server logs). NOINHERIT + zero memberships.
-- -----------------------------------------------------------------------------
CREATE ROLE evora_migrator WITH
  LOGIN NOSUPERUSER NOCREATEDB NOCREATEROLE NOINHERIT NOREPLICATION NOBYPASSRLS
  CONNECTION LIMIT 3                         -- Flyway 12 uses up to 3 (main, migration, callback event)
  VALID UNTIL '2000-01-01 00:00:00+00';      -- closed: opened only per migration window
CREATE ROLE evora_app_runtime WITH
  LOGIN NOSUPERUSER NOCREATEDB NOCREATEROLE NOINHERIT NOREPLICATION NOBYPASSRLS
  CONNECTION LIMIT 10
  VALID UNTIL 'infinity';                    -- expiry = hard outage via pooler; rotate instead

COMMENT ON ROLE evora_migrator    IS 'EVORA Flyway DDL owner of schema evora. Login window-gated via VALID UNTIL.';
COMMENT ON ROLE evora_app_runtime IS 'EVORA Spring Boot runtime. DML-only on evora.*. No DDL, no auth.* access.';

ALTER ROLE evora_migrator    SET search_path = evora;
ALTER ROLE evora_migrator    SET lock_timeout = '10s';
ALTER ROLE evora_migrator    SET statement_timeout = '15min';
ALTER ROLE evora_app_runtime SET search_path = evora;
ALTER ROLE evora_app_runtime SET statement_timeout = '30s';
ALTER ROLE evora_app_runtime SET lock_timeout = '10s';
ALTER ROLE evora_app_runtime SET idle_in_transaction_session_timeout = '60s';

-- Explicit CONNECT (PUBLIC already has it; explicit grant survives future
-- REVOKE CONNECT ... FROM PUBLIC hardening).
GRANT CONNECT ON DATABASE postgres TO evora_migrator, evora_app_runtime;

-- -----------------------------------------------------------------------------
-- 2. Schema + privileges. Temporary membership: SET TRUE / INHERIT FALSE.
--    (CREATE SCHEMA ... AUTHORIZATION needs SET; default privileges are set
--    under SET ROLE so no inheritance is ever needed here.)
-- -----------------------------------------------------------------------------
GRANT evora_migrator TO postgres WITH INHERIT FALSE, SET TRUE;

CREATE SCHEMA evora AUTHORIZATION evora_migrator;

SET LOCAL ROLE evora_migrator;           -- ownership-dependent statements only here
  COMMENT ON SCHEMA evora IS 'EVORA private domain schema. Not exposed via Data API.';
  REVOKE ALL ON SCHEMA evora FROM PUBLIC;
  GRANT USAGE ON SCHEMA evora TO evora_app_runtime;
  ALTER DEFAULT PRIVILEGES IN SCHEMA evora
    GRANT SELECT, INSERT, UPDATE, DELETE ON TABLES TO evora_app_runtime;
  ALTER DEFAULT PRIVILEGES IN SCHEMA evora
    GRANT USAGE, SELECT ON SEQUENCES TO evora_app_runtime;
  ALTER DEFAULT PRIVILEGES
    REVOKE EXECUTE ON FUNCTIONS FROM PUBLIC;
RESET ROLE;

REVOKE evora_migrator FROM postgres;   -- removes only the grantor=postgres row

-- -----------------------------------------------------------------------------
-- 3. Post-condition gate (still inside the transaction): exact expected state.
-- -----------------------------------------------------------------------------
DO $post$
DECLARE
  v_mig oid := 'evora_migrator'::regrole;
  v_rt  oid := 'evora_app_runtime'::regrole;
  v_n   int;
BEGIN
  -- Attributes
  PERFORM 1 FROM pg_roles WHERE oid = v_mig AND rolcanlogin AND NOT rolsuper AND NOT rolinherit
     AND NOT rolcreaterole AND NOT rolcreatedb AND NOT rolreplication AND NOT rolbypassrls
     AND rolconnlimit = 3 AND rolvaliduntil < now();
  IF NOT FOUND THEN RAISE EXCEPTION 'POST: evora_migrator attributes wrong'; END IF;
  PERFORM 1 FROM pg_roles WHERE oid = v_rt AND rolcanlogin AND NOT rolsuper AND NOT rolinherit
     AND NOT rolcreaterole AND NOT rolcreatedb AND NOT rolreplication AND NOT rolbypassrls
     AND rolconnlimit = 10 AND rolvaliduntil = 'infinity';
  IF NOT FOUND THEN RAISE EXCEPTION 'POST: evora_app_runtime attributes wrong'; END IF;

  -- Memberships, both directions: EVORA roles are members of nothing; the only
  -- members of EVORA roles are postgres' implicit ADMIN-only (INHERIT/SET FALSE) rows.
  SELECT count(*) INTO v_n FROM pg_auth_members WHERE member IN (v_mig, v_rt);
  IF v_n <> 0 THEN RAISE EXCEPTION 'POST: EVORA roles must not be members of any role (%)', v_n; END IF;
  SELECT count(*) INTO v_n FROM pg_auth_members
   WHERE roleid IN (v_mig, v_rt)
     AND NOT (member = 'postgres'::regrole AND admin_option AND NOT inherit_option AND NOT set_option);
  IF v_n <> 0 THEN RAISE EXCEPTION 'POST: unexpected members of EVORA roles (%)', v_n; END IF;
  SELECT count(*) INTO v_n FROM pg_auth_members WHERE roleid IN (v_mig, v_rt);
  IF v_n <> 2 THEN RAISE EXCEPTION 'POST: expected exactly 2 implicit admin rows, got %', v_n; END IF;

  -- Schema ownership / ACL / emptiness
  PERFORM 1 FROM pg_namespace WHERE nspname = 'evora' AND nspowner = v_mig
     AND nspacl::text[] @> ARRAY['evora_migrator=UC/evora_migrator','evora_app_runtime=U/evora_migrator']
     AND array_length(nspacl, 1) = 2;
  IF NOT FOUND THEN RAISE EXCEPTION 'POST: schema evora owner/ACL wrong'; END IF;
  SELECT count(*) INTO v_n FROM pg_class WHERE relnamespace = 'evora'::regnamespace;
  IF v_n <> 0 THEN RAISE EXCEPTION 'POST: schema evora not empty'; END IF;

  -- Default privileges: exactly the three intended entries, all owned by evora_migrator
  SELECT count(*) INTO v_n FROM pg_default_acl WHERE defaclrole IN (v_mig, v_rt);
  IF v_n <> 3 THEN RAISE EXCEPTION 'POST: expected 3 default ACL entries, got %', v_n; END IF;
  SELECT count(*) INTO v_n FROM pg_default_acl WHERE defaclrole = v_rt;
  IF v_n <> 0 THEN RAISE EXCEPTION 'POST: runtime must own no default ACLs'; END IF;

  -- Effective privileges
  IF has_schema_privilege(v_rt, 'evora', 'CREATE')
     OR has_database_privilege(v_rt, current_database(), 'CREATE')
     OR has_schema_privilege(v_rt, 'public', 'CREATE')
     OR has_schema_privilege(v_rt, 'auth', 'USAGE')
     OR has_schema_privilege(v_mig, 'auth', 'USAGE')
     OR has_database_privilege(v_mig, current_database(), 'CREATE') THEN
    RAISE EXCEPTION 'POST: effective privilege check failed';
  END IF;
  IF NOT has_schema_privilege(v_rt, 'evora', 'USAGE')
     OR NOT has_database_privilege(v_rt, current_database(), 'CONNECT')
     OR NOT has_database_privilege(v_mig, current_database(), 'CONNECT') THEN
    RAISE EXCEPTION 'POST: required privilege missing';
  END IF;
  IF has_schema_privilege('anon', 'evora', 'USAGE') OR has_schema_privilege('authenticated', 'evora', 'USAGE')
     OR has_schema_privilege('service_role', 'evora', 'USAGE') THEN
    RAISE EXCEPTION 'POST: Data API roles can reach evora';
  END IF;

  -- postgres keeps no inherited/SET access to migrator after cleanup
  IF pg_has_role('postgres', v_mig, 'USAGE') OR pg_has_role('postgres', v_mig, 'SET') THEN
    RAISE EXCEPTION 'POST: postgres still inherits/can SET evora_migrator';
  END IF;

  -- Owned objects: migrator owns only schema evora (+ its default ACLs); runtime owns nothing
  SELECT count(*) INTO v_n FROM pg_shdepend
   WHERE refobjid = v_rt AND deptype = 'o';
  IF v_n <> 0 THEN RAISE EXCEPTION 'POST: runtime owns objects (%)', v_n; END IF;
  SELECT count(*) INTO v_n FROM pg_shdepend
   WHERE refobjid = v_mig AND deptype = 'o'
     AND classid NOT IN ('pg_namespace'::regclass, 'pg_default_acl'::regclass);
  IF v_n <> 0 THEN RAISE EXCEPTION 'POST: migrator owns unexpected objects (%)', v_n; END IF;

  RAISE NOTICE 'Step 3 provisioning post-conditions: OK';
END
$post$;

COMMIT;

-- -----------------------------------------------------------------------------
-- 4. Passwords (outside the transaction; psql hashes SCRAM client-side).
--    Generate >= 32 random chars each; store only in the secret manager.
--    evora_migrator stays unusable until a migration window opens it.
-- -----------------------------------------------------------------------------
\unset QUIET
\echo 'Set evora_app_runtime password:'
\password evora_app_runtime
\echo 'Set evora_migrator password:'
\password evora_migrator
