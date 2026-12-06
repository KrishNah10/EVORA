-- =============================================================================
-- EVORA Rollback R1 - reverse Step 3 provisioning (roles + EMPTY schema)
-- Run by: postgres. Valid ONLY before any Flyway migration has run.
-- Safety: aborts if evora contains ANY object (including flyway_schema_history),
--         if either role owns/has anything unexpected, or has live sessions.
--         Uses DROP SCHEMA ... RESTRICT and never DROP OWNED / CASCADE,
--         so no table or row can be deleted by this script.
-- =============================================================================
\set ON_ERROR_STOP on

BEGIN;
SET LOCAL lock_timeout = '5s';
SET LOCAL statement_timeout = '60s';
SET LOCAL search_path = pg_catalog;

DO $pre$
DECLARE
  v_mig oid := to_regrole('evora_migrator');
  v_rt  oid := to_regrole('evora_app_runtime');
  v_n   int;
BEGIN
  IF current_user <> 'postgres' OR session_user <> 'postgres' THEN
    RAISE EXCEPTION 'ABORT: must run as postgres';
  END IF;
  IF v_mig IS NULL OR v_rt IS NULL THEN
    RAISE EXCEPTION 'ABORT: EVORA roles not found - nothing to roll back';
  END IF;
  IF EXISTS (SELECT 1 FROM pg_roles WHERE oid IN (v_mig, v_rt) AND (rolsuper OR rolcreaterole OR rolbypassrls OR rolreplication)) THEN
    RAISE EXCEPTION 'ABORT: EVORA role attributes were altered - investigate manually';
  END IF;

  -- Live sessions
  IF EXISTS (SELECT 1 FROM pg_stat_activity WHERE usesysid IN (v_mig, v_rt)) THEN
    RAISE EXCEPTION 'ABORT: active sessions for EVORA roles';
  END IF;

  -- Memberships both directions
  IF EXISTS (SELECT 1 FROM pg_auth_members WHERE member IN (v_mig, v_rt)) THEN
    RAISE EXCEPTION 'ABORT: EVORA roles are members of other roles';
  END IF;
  IF EXISTS (SELECT 1 FROM pg_auth_members WHERE roleid IN (v_mig, v_rt)
              AND NOT (member = 'postgres'::regrole AND admin_option AND NOT inherit_option AND NOT set_option)) THEN
    RAISE EXCEPTION 'ABORT: unexpected members of EVORA roles';
  END IF;

  -- Schema must be empty: no relations, functions, types, sequences, anything
  IF to_regnamespace('evora') IS NOT NULL THEN
    SELECT count(*) INTO v_n FROM pg_depend
     WHERE refclassid = 'pg_namespace'::regclass AND refobjid = 'evora'::regnamespace
       AND classid <> 'pg_default_acl'::regclass;
    IF v_n > 0 THEN
      RAISE EXCEPTION 'ABORT: schema evora contains % object(s) (migrations ran?) - R1 not applicable', v_n;
    END IF;
    IF (SELECT nspowner FROM pg_namespace WHERE nspname = 'evora') <> v_mig THEN
      RAISE EXCEPTION 'ABORT: schema evora not owned by evora_migrator';
    END IF;
  END IF;

  -- Shared dependencies in OTHER databases would make DROP ROLE fail half-way
  IF EXISTS (SELECT 1 FROM pg_shdepend
              WHERE refobjid IN (v_mig, v_rt) AND dbid NOT IN (0, (SELECT oid FROM pg_database WHERE datname = current_database()))) THEN
    RAISE EXCEPTION 'ABORT: EVORA roles have dependencies in other databases';
  END IF;

  -- Ownership in this DB: migrator may own only schema evora + default ACLs; runtime nothing
  IF EXISTS (SELECT 1 FROM pg_shdepend WHERE refobjid = v_rt AND deptype = 'o') THEN
    RAISE EXCEPTION 'ABORT: evora_app_runtime owns objects or default ACLs - investigate manually';
  END IF;
  IF EXISTS (SELECT 1 FROM pg_shdepend WHERE refobjid = v_mig AND deptype = 'o'
              AND classid NOT IN ('pg_namespace'::regclass, 'pg_default_acl'::regclass)) THEN
    RAISE EXCEPTION 'ABORT: evora_migrator owns unexpected objects';
  END IF;

  -- ACL references outside schema evora / database postgres
  IF EXISTS (SELECT 1 FROM pg_shdepend
              WHERE refobjid IN (v_mig, v_rt) AND deptype = 'a'
                AND NOT (classid = 'pg_namespace'::regclass AND objid = to_regnamespace('evora'))
                AND NOT (classid = 'pg_database'::regclass)
                AND NOT (classid = 'pg_default_acl'::regclass)) THEN
    RAISE EXCEPTION 'ABORT: EVORA roles hold privileges on unexpected objects';
  END IF;
END
$pre$;

-- Temporary inheritance: needed for DROP SCHEMA (ownership) and
-- ALTER DEFAULT PRIVILEGES FOR ROLE evora_migrator (requires privileges of role).
GRANT evora_migrator TO postgres WITH INHERIT TRUE, SET FALSE;

-- Remove default ACL entries (restoring the built-in default deletes the row)
ALTER DEFAULT PRIVILEGES FOR ROLE evora_migrator IN SCHEMA evora
  REVOKE ALL ON TABLES FROM evora_app_runtime;
ALTER DEFAULT PRIVILEGES FOR ROLE evora_migrator IN SCHEMA evora
  REVOKE ALL ON SEQUENCES FROM evora_app_runtime;
ALTER DEFAULT PRIVILEGES FOR ROLE evora_migrator
  GRANT EXECUTE ON FUNCTIONS TO PUBLIC;

DROP SCHEMA evora RESTRICT;

REVOKE evora_migrator FROM postgres;
REVOKE ALL ON DATABASE postgres FROM evora_migrator, evora_app_runtime;  -- CONNECT + any leftover window CREATE

DROP ROLE evora_app_runtime;
DROP ROLE evora_migrator;

DO $post$
BEGIN
  IF EXISTS (SELECT 1 FROM pg_roles WHERE rolname IN ('evora_migrator', 'evora_app_runtime'))
     OR to_regnamespace('evora') IS NOT NULL THEN
    RAISE EXCEPTION 'POST: roles or schema still present';
  END IF;
  IF EXISTS (SELECT 1 FROM pg_default_acl d LEFT JOIN pg_roles r ON r.oid = d.defaclrole WHERE r.oid IS NULL) THEN
    RAISE EXCEPTION 'POST: orphaned default ACL rows';
  END IF;
  RAISE NOTICE 'R1 post-conditions: OK';
END
$post$;

COMMIT;
