-- EVORA LOCAL DEVELOPMENT ONLY - same constraint as cloud P001, run as local superuser
-- after Flyway V2. Identical name and definition keeps local/cloud schemas aligned.
\set ON_ERROR_STOP on
BEGIN;
DO $g$ BEGIN
  IF EXISTS (SELECT 1 FROM pg_roles WHERE rolname = 'supabase_admin') THEN RAISE EXCEPTION 'ABORT: Supabase detected'; END IF;
  IF NOT (SELECT rolsuper FROM pg_roles WHERE rolname = current_user) THEN RAISE EXCEPTION 'ABORT: superuser required'; END IF;
END $g$;
DO $fk$ BEGIN
  IF NOT EXISTS (SELECT 1 FROM pg_constraint WHERE conname = 'fk_user_profiles_auth_user'
                  AND conrelid = 'evora.user_profiles'::regclass) THEN
    ALTER TABLE evora.user_profiles
      ADD CONSTRAINT fk_user_profiles_auth_user
      FOREIGN KEY (id) REFERENCES auth.users (id) ON DELETE CASCADE;
  END IF;
END $fk$;
COMMIT;
