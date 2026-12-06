-- Flyway SQL callback: runs after every successful `migrate`, as the Flyway user
-- (evora_migrator in Supabase and in role-separated local setups). Idempotent.
-- Security runbook: backend/docs/database/security/README.md (section 3).
-- Removes the DML grant evora_app_runtime receives on flyway_schema_history
-- through the schema default privileges. Guarded so it is a no-op where the
-- runtime role does not exist (e.g. throwaway test databases).
DO $$
BEGIN
  IF to_regclass('evora.flyway_schema_history') IS NOT NULL THEN
    EXECUTE 'REVOKE ALL ON TABLE evora.flyway_schema_history FROM PUBLIC';
    IF to_regrole('evora_app_runtime') IS NOT NULL THEN
      EXECUTE 'REVOKE ALL ON TABLE evora.flyway_schema_history FROM evora_app_runtime';
    END IF;
  END IF;
END
$$;
