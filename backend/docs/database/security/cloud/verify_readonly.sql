-- =============================================================================
-- EVORA read-only verification (cloud). Safe at any stage: before provisioning,
-- after provisioning, after migrations. Changes nothing (READ ONLY transaction).
-- Run as postgres:  psql ... -X -f verify_readonly.sql
-- Uses catalog lookups only (postgres has no USAGE on evora by design).
-- status: PASS | FAIL | N/A (stage not reached) | INFO
-- =============================================================================
\set ON_ERROR_STOP on
\pset pager off
BEGIN READ ONLY;
SET LOCAL search_path = pg_catalog;

WITH
r AS (SELECT to_regrole('evora_migrator') mig, to_regrole('evora_app_runtime') rt,
             to_regnamespace('evora') ns),
up AS (SELECT c.oid FROM pg_class c JOIN pg_namespace n ON n.oid = c.relnamespace
        WHERE n.nspname = 'evora' AND c.relname = 'user_profiles' AND c.relkind = 'r'),
hist AS (SELECT c.oid FROM pg_class c JOIN pg_namespace n ON n.oid = c.relnamespace
        WHERE n.nspname = 'evora' AND c.relname = 'flyway_schema_history' AND c.relkind = 'r'),
checks(sort, chk, ok, detail) AS (
  -- ---------------- Baseline (always applicable) ----------------
  SELECT 10, 'B1 executing role is non-superuser postgres',
         current_user = 'postgres' AND NOT (SELECT rolsuper FROM pg_roles WHERE rolname = current_user),
         current_user || ' super=' || (SELECT rolsuper FROM pg_roles WHERE rolname = current_user)
  UNION ALL SELECT 11, 'B2 createrole_self_grant empty', current_setting('createrole_self_grant') = '',
         quote_literal(current_setting('createrole_self_grant'))
  UNION ALL SELECT 12, 'B3 postgres REFERENCES on auth.users (no grant option)',
         has_table_privilege('postgres', 'auth.users', 'REFERENCES')
           AND NOT has_table_privilege('postgres', 'auth.users', 'REFERENCES WITH GRANT OPTION'),
         (SELECT relacl::text FROM pg_class WHERE oid = 'auth.users'::regclass)
  UNION ALL SELECT 13, 'B4 auth.users(id uuid) primary key',
         EXISTS (SELECT 1 FROM pg_constraint c JOIN pg_attribute a ON a.attrelid = c.conrelid AND a.attnum = ANY (c.conkey)
                  WHERE c.conrelid = 'auth.users'::regclass AND c.contype = 'p' AND a.attname = 'id' AND a.atttypid = 'uuid'::regtype), ''
  UNION ALL SELECT 14, 'B5 no global (all-schema) default ACLs',
         NOT EXISTS (SELECT 1 FROM pg_default_acl WHERE defaclnamespace = 0
                      AND defaclrole NOT IN (SELECT mig FROM r WHERE mig IS NOT NULL)),
         coalesce((SELECT string_agg(pg_get_userbyid(defaclrole), ',') FROM pg_default_acl WHERE defaclnamespace = 0), '-')
  UNION ALL SELECT 15, 'B6 PUBLIC lacks CREATE on database', NOT has_database_privilege('public', current_database(), 'CREATE'), ''
  UNION ALL SELECT 16, 'B7 ensure_rls trigger function does not target evora',
         NOT EXISTS (SELECT 1 FROM pg_proc WHERE proname = 'rls_auto_enable' AND prosrc ILIKE '%evora%'), ''
  -- ---------------- Roles ----------------
  UNION ALL SELECT 20, 'R1 evora_migrator attributes',
         CASE WHEN (SELECT mig FROM r) IS NULL THEN NULL ELSE EXISTS (SELECT 1 FROM pg_roles WHERE oid = (SELECT mig FROM r)
           AND rolcanlogin AND NOT rolsuper AND NOT rolinherit AND NOT rolcreaterole AND NOT rolcreatedb
           AND NOT rolreplication AND NOT rolbypassrls AND rolconnlimit = 3) END,
         coalesce((SELECT format('login=%s inh=%s conn=%s', rolcanlogin, rolinherit, rolconnlimit) FROM pg_roles WHERE oid = (SELECT mig FROM r)), 'absent')
  UNION ALL SELECT 21, 'R2 evora_app_runtime attributes',
         CASE WHEN (SELECT rt FROM r) IS NULL THEN NULL ELSE EXISTS (SELECT 1 FROM pg_roles WHERE oid = (SELECT rt FROM r)
           AND rolcanlogin AND NOT rolsuper AND NOT rolinherit AND NOT rolcreaterole AND NOT rolcreatedb
           AND NOT rolreplication AND NOT rolbypassrls AND rolconnlimit = 10) END,
         coalesce((SELECT format('login=%s inh=%s conn=%s', rolcanlogin, rolinherit, rolconnlimit) FROM pg_roles WHERE oid = (SELECT rt FROM r)), 'absent')
  UNION ALL SELECT 22, 'R3 EVORA roles are members of nothing',
         CASE WHEN (SELECT mig FROM r) IS NULL THEN NULL ELSE NOT EXISTS (SELECT 1 FROM pg_auth_members
           WHERE member IN ((SELECT mig FROM r), (SELECT rt FROM r))) END, ''
  UNION ALL SELECT 23, 'R4 only implicit ADMIN-only (no INHERIT/SET) members of EVORA roles',
         CASE WHEN (SELECT mig FROM r) IS NULL THEN NULL ELSE NOT EXISTS (SELECT 1 FROM pg_auth_members
           WHERE roleid IN ((SELECT mig FROM r), (SELECT rt FROM r))
             AND NOT (member = 'postgres'::regrole AND admin_option AND NOT inherit_option AND NOT set_option)) END,
         coalesce((SELECT string_agg(format('%s<-%s(a=%s,i=%s,s=%s)', pg_get_userbyid(roleid), pg_get_userbyid(member), admin_option, inherit_option, set_option), '; ')
                     FROM pg_auth_members WHERE roleid IN ((SELECT mig FROM r), (SELECT rt FROM r))), '-')
  UNION ALL SELECT 24, 'R5 role settings exact',
         CASE WHEN (SELECT mig FROM r) IS NULL THEN NULL ELSE
           (SELECT setconfig FROM pg_db_role_setting WHERE setrole = (SELECT rt FROM r) AND setdatabase = 0)::text[] @>
             ARRAY['search_path=evora','statement_timeout=30s','lock_timeout=10s','idle_in_transaction_session_timeout=60s']
           AND (SELECT setconfig FROM pg_db_role_setting WHERE setrole = (SELECT mig FROM r) AND setdatabase = 0)::text[] @>
             ARRAY['search_path=evora','lock_timeout=10s','statement_timeout=15min']
           AND NOT EXISTS (SELECT 1 FROM pg_db_role_setting WHERE setrole IN ((SELECT mig FROM r), (SELECT rt FROM r)) AND setdatabase <> 0) END,
         coalesce((SELECT string_agg(pg_get_userbyid(setrole) || '=' || setconfig::text, '; ') FROM pg_db_role_setting
                    WHERE setrole IN ((SELECT mig FROM r), (SELECT rt FROM r))), '-')
  UNION ALL SELECT 25, 'R6 runtime password never expires (rotation-managed)',
         CASE WHEN (SELECT rt FROM r) IS NULL THEN NULL ELSE (SELECT rolvaliduntil = 'infinity' FROM pg_roles WHERE oid = (SELECT rt FROM r)) END,
         coalesce((SELECT rolvaliduntil::text FROM pg_roles WHERE oid = (SELECT rt FROM r)), 'absent')
  UNION ALL SELECT 26, 'R7 migrator login window CLOSED (valid until in the past)',
         CASE WHEN (SELECT mig FROM r) IS NULL THEN NULL ELSE (SELECT coalesce(rolvaliduntil < now(), false) FROM pg_roles WHERE oid = (SELECT mig FROM r)) END,
         coalesce((SELECT coalesce(rolvaliduntil::text, 'NULL (=never expires!)') FROM pg_roles WHERE oid = (SELECT mig FROM r)), 'absent')
  UNION ALL SELECT 27, 'R8 database: CONNECT yes, CREATE no (outside windows)',
         CASE WHEN (SELECT mig FROM r) IS NULL THEN NULL ELSE
           has_database_privilege((SELECT rt FROM r), current_database(), 'CONNECT') AND has_database_privilege((SELECT mig FROM r), current_database(), 'CONNECT')
           AND NOT has_database_privilege((SELECT rt FROM r), current_database(), 'CREATE')
           AND NOT has_database_privilege((SELECT mig FROM r), current_database(), 'CREATE') END,
         (SELECT datacl::text FROM pg_database WHERE datname = current_database())
  UNION ALL SELECT 28, 'R9 no auth schema access for EVORA roles',
         CASE WHEN (SELECT mig FROM r) IS NULL THEN NULL ELSE NOT has_schema_privilege((SELECT mig FROM r), 'auth', 'USAGE')
           AND NOT has_schema_privilege((SELECT rt FROM r), 'auth', 'USAGE') END, ''
  UNION ALL SELECT 29, 'R10 EVORA roles have no dependencies in other databases',
         CASE WHEN (SELECT mig FROM r) IS NULL THEN NULL ELSE NOT EXISTS (SELECT 1 FROM pg_shdepend WHERE refobjid IN ((SELECT mig FROM r), (SELECT rt FROM r))
           AND dbid NOT IN (0, (SELECT oid FROM pg_database WHERE datname = current_database()))) END, ''
  -- ---------------- Schema & objects ----------------
  UNION ALL SELECT 30, 'S1 schema evora owner + exact ACL',
         CASE WHEN (SELECT ns FROM r) IS NULL THEN NULL ELSE EXISTS (SELECT 1 FROM pg_namespace WHERE oid = (SELECT ns FROM r)
           AND nspowner = (SELECT mig FROM r) AND array_length(nspacl, 1) = 2
           AND nspacl::text[] @> ARRAY['evora_migrator=UC/evora_migrator', 'evora_app_runtime=U/evora_migrator']) END,
         coalesce((SELECT pg_get_userbyid(nspowner) || ' ' || coalesce(nspacl::text, 'NULL') FROM pg_namespace WHERE oid = (SELECT ns FROM r)), 'absent')
  UNION ALL SELECT 31, 'S2 Data API roles cannot reach evora',
         CASE WHEN (SELECT ns FROM r) IS NULL THEN NULL ELSE NOT (has_schema_privilege('anon', 'evora', 'USAGE')
           OR has_schema_privilege('authenticated', 'evora', 'USAGE') OR has_schema_privilege('service_role', 'evora', 'USAGE')) END, ''
  UNION ALL SELECT 32, 'S3 default ACLs: exactly the 3 intended entries',
         CASE WHEN (SELECT mig FROM r) IS NULL THEN NULL ELSE
           (SELECT count(*) FROM pg_default_acl WHERE defaclrole IN ((SELECT mig FROM r), (SELECT rt FROM r))) = 3
           AND EXISTS (SELECT 1 FROM pg_default_acl WHERE defaclrole = (SELECT mig FROM r) AND defaclnamespace = (SELECT ns FROM r) AND defaclobjtype = 'r' AND defaclacl::text[] = ARRAY['evora_app_runtime=arwd/evora_migrator'])
           AND EXISTS (SELECT 1 FROM pg_default_acl WHERE defaclrole = (SELECT mig FROM r) AND defaclnamespace = (SELECT ns FROM r) AND defaclobjtype = 'S' AND defaclacl::text[] = ARRAY['evora_app_runtime=rU/evora_migrator'])
           AND EXISTS (SELECT 1 FROM pg_default_acl WHERE defaclrole = (SELECT mig FROM r) AND defaclnamespace = 0 AND defaclobjtype = 'f' AND defaclacl::text[] = ARRAY['evora_migrator=X/evora_migrator']) END,
         coalesce((SELECT string_agg(pg_get_userbyid(defaclrole) || ':' || defaclobjtype::text || ':' || defaclacl::text, '; ') FROM pg_default_acl
                    WHERE defaclrole IN ((SELECT mig FROM r), (SELECT rt FROM r))), '-')
  UNION ALL SELECT 33, 'S4 every evora object owned by evora_migrator',
         CASE WHEN (SELECT ns FROM r) IS NULL THEN NULL ELSE NOT EXISTS (
           SELECT 1 FROM pg_class WHERE relnamespace = (SELECT ns FROM r) AND relowner <> (SELECT mig FROM r)
           UNION ALL SELECT 1 FROM pg_proc WHERE pronamespace = (SELECT ns FROM r) AND proowner <> (SELECT mig FROM r)
           UNION ALL SELECT 1 FROM pg_type WHERE typnamespace = (SELECT ns FROM r) AND typowner <> (SELECT mig FROM r)) END, ''
  UNION ALL SELECT 34, 'S5 runtime has NO privilege on flyway_schema_history',
         CASE WHEN NOT EXISTS (SELECT 1 FROM hist) THEN NULL ELSE NOT (
           has_table_privilege((SELECT rt FROM r), (SELECT oid FROM hist), 'SELECT') OR has_table_privilege((SELECT rt FROM r), (SELECT oid FROM hist), 'INSERT')
           OR has_table_privilege((SELECT rt FROM r), (SELECT oid FROM hist), 'UPDATE') OR has_table_privilege((SELECT rt FROM r), (SELECT oid FROM hist), 'DELETE')
           OR has_table_privilege((SELECT rt FROM r), (SELECT oid FROM hist), 'TRUNCATE')) END,
         coalesce((SELECT relacl::text FROM pg_class WHERE oid = (SELECT oid FROM hist)), 'no history table yet')
  UNION ALL SELECT 35, 'S6 app tables: runtime has exactly SELECT/INSERT/UPDATE/DELETE',
         CASE WHEN NOT EXISTS (SELECT 1 FROM pg_class WHERE relnamespace = (SELECT ns FROM r) AND relkind IN ('r','p') AND relname <> 'flyway_schema_history') THEN NULL
         ELSE NOT EXISTS (SELECT 1 FROM pg_class c WHERE c.relnamespace = (SELECT ns FROM r) AND c.relkind IN ('r','p') AND c.relname <> 'flyway_schema_history'
           AND NOT (has_table_privilege((SELECT rt FROM r), c.oid, 'SELECT') AND has_table_privilege((SELECT rt FROM r), c.oid, 'INSERT')
                AND has_table_privilege((SELECT rt FROM r), c.oid, 'UPDATE') AND has_table_privilege((SELECT rt FROM r), c.oid, 'DELETE')
                AND NOT has_table_privilege((SELECT rt FROM r), c.oid, 'TRUNCATE') AND NOT has_table_privilege((SELECT rt FROM r), c.oid, 'REFERENCES')
                AND NOT has_table_privilege((SELECT rt FROM r), c.oid, 'TRIGGER') AND NOT has_table_privilege((SELECT rt FROM r), c.oid, 'MAINTAIN'))) END,
         coalesce((SELECT string_agg(relname, ',' ORDER BY relname) FROM pg_class WHERE relnamespace = (SELECT ns FROM r) AND relkind IN ('r','p')
                    AND relname <> 'flyway_schema_history'), '-')
  UNION ALL SELECT 36, 'S7 no evora function executable by PUBLIC',
         CASE WHEN (SELECT ns FROM r) IS NULL THEN NULL ELSE NOT EXISTS (SELECT 1 FROM pg_proc WHERE pronamespace = (SELECT ns FROM r)
           AND has_function_privilege('public', oid, 'EXECUTE')) END, ''
  UNION ALL SELECT 37, 'S8 auth.users FK present and validated (after V2)',
         CASE WHEN NOT EXISTS (SELECT 1 FROM up) THEN NULL ELSE EXISTS (SELECT 1 FROM pg_constraint
           WHERE conrelid = (SELECT oid FROM up) AND conname = 'fk_user_profiles_auth_user' AND contype = 'f'
             AND confrelid = 'auth.users'::regclass AND convalidated AND confdeltype = 'c') END, ''
  UNION ALL SELECT 38, 'S9 no RLS on evora tables (Spring-enforced model; RLS deferred)',
         CASE WHEN (SELECT ns FROM r) IS NULL THEN NULL ELSE NOT EXISTS (SELECT 1 FROM pg_class WHERE relnamespace = (SELECT ns FROM r) AND relrowsecurity) END,
         coalesce((SELECT string_agg(relname, ',') FROM pg_class WHERE relnamespace = (SELECT ns FROM r) AND relrowsecurity), '-')
  UNION ALL SELECT 39, 'S10 runtime owns nothing',
         CASE WHEN (SELECT rt FROM r) IS NULL THEN NULL ELSE NOT EXISTS (SELECT 1 FROM pg_shdepend WHERE refobjid = (SELECT rt FROM r) AND deptype = 'o') END, ''
)
SELECT chk AS check,
       CASE WHEN ok IS NULL THEN 'N/A' WHEN ok THEN 'PASS' ELSE 'FAIL' END AS status,
       left(detail, 160) AS detail
  FROM checks ORDER BY sort;

-- INFO: live sessions of EVORA roles (migrator should be 0 outside windows)
SELECT 'INFO sessions' AS info, usename, application_name, state, backend_start
  FROM pg_stat_activity WHERE usename IN ('evora_migrator', 'evora_app_runtime');
ROLLBACK;
