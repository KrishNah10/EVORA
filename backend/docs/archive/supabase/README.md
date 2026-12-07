# Archived: Supabase cleanup

EVORA no longer uses Supabase. The backend runs on PostgreSQL 17 in Docker, and sign-in moves to a self-hosted OpenID Connect provider (Keycloak).

Before that decision, one change had already been made to the live Supabase project: the "Step 3" provisioning ran. It left behind:

- the roles `evora_migrator` and `evora_app_runtime`;
- an empty schema `evora`, owned by `evora_migrator`.

No Flyway migration ever ran there, and the `auth.users` foreign key (P001) was never attached.

`rollback_r1_provisioning.sql` removes exactly those objects. It is the only script kept from the former `docs/database/security/` folder. The rest of that folder is in Git history at commit `7c4e9a5`.

## Running it (project owner only)

1. Run it only with explicit approval. It changes a live database.
2. Use the Supabase SQL editor, or `psql` connected as `postgres`.
3. The script aborts without changing anything if any of these is true:
   - `evora` contains any object;
   - either role owns or holds anything unexpected;
   - either role has a live session.
4. It never uses `DROP ... CASCADE` or `DROP OWNED`.
5. Success ends with `NOTICE: R1 post-conditions: OK`.

Separately, rotate or remove any Supabase database password that is still stored in a local `backend/.env`. The application no longer reads any `SUPABASE_*` variable.
