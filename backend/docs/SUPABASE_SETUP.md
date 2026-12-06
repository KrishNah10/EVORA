# EVORA — Supabase Cloud Project & Connection Setup

**Document Status:** Phase 2, Step 2 — Supabase Infrastructure Configuration  
**Backend Profile:** `supabase` ([application-supabase.yml](../src/main/resources/application-supabase.yml))  
**Related Architecture:** [DATABASE_DESIGN.md](./DATABASE_DESIGN.md)

---

## 1. Observed Supabase Organization & Project Status

Inspection of the connected Supabase account via MCP (`Evora` organization) verified the dedicated Mumbai EVORA project:

| Attribute | Observed Value |
|---|---|
| **Organization ID** | `ksyhwdhbsvpbnzzpngrb` |
| **Project Name** | `Evora Project` *(Supabase display name: `Evora  Project`)* |
| **Project Reference / ID** | `bpikdjmpzifmdlhqyjai` |
| **Status** | `ACTIVE_HEALTHY` |
| **Region** | `ap-south-1` *(South Asia — Mumbai)* |
| **PostgreSQL Version** | `17.12` (`PostgreSQL 17.12 on x86_64-pc-linux-gnu`) |
| **Project URL** | `https://bpikdjmpzifmdlhqyjai.supabase.co` |
| **Selected Connection Method** | Session Pooler (`*.pooler.supabase.com`, port `5432`) |
| **Database Name / Port** | `postgres` / `5432` |
| **Current Schemas** | `auth`, `extensions`, `graphql`, `graphql_public`, `public`, `realtime`, `storage`, `vault` (`evora` has not been migrated yet; `public` has 0 tables) |
| **JWKS URL** | `https://bpikdjmpzifmdlhqyjai.supabase.co/auth/v1/.well-known/jwks.json` |
| **JWT Issuer (`iss`)** | `https://bpikdjmpzifmdlhqyjai.supabase.co/auth/v1` |

---

## 2. Connection Architecture

**Selected Connection Method:** **Session Pooler**

1. **Session Pooler (Selected — IPv4-compatible, Port `5432`):**
   - **Hostname:** Obtained from **Supabase Dashboard → Connect → Direct Connection string → Session pooler** (the regional `*.pooler.supabase.com` hostname for `ap-south-1`).
   - **Port:** `5432`
   - **Database:** `postgres`
   - **Username format:** `evora_app_runtime.<project-ref>` (for EVORA Mumbai: `evora_app_runtime.bpikdjmpzifmdlhqyjai`, subject to the actual role and pooler configuration). Note: `postgres.<project-ref>` (`postgres.bpikdjmpzifmdlhqyjai`) is an administrator-level credential used **only for initial connectivity verification** and must not be used as the permanent application runtime credential.
   - **SSL:** Required (`?sslmode=require` on the JDBC URL).
   - Supports long-lived sessions, Hibernate/HikariCP runtime traffic, and session-level advisory locks when Flyway migrations are later explicitly approved.
2. **Transaction Pooler (Port `6543`) — Must NOT Be Used:**
   - Transaction-mode pooling breaks PostgreSQL session-level advisory locks and prepared-statement expectations required for this setup and future Flyway migrations. Do not configure port `6543`.

---

## 3. Required Environment Variables

All cloud connection values are supplied exclusively via environment variables or the gitignored `backend/.env` file (copied from [backend/.env.example](../.env.example)):

| Variable | Description | Example Format |
|---|---|---|
| `SUPABASE_DATABASE_URL` | Session Pooler JDBC URL with SSL enabled | `jdbc:postgresql://<session-pooler-host>:5432/postgres?sslmode=require` |
| `SUPABASE_DATABASE_USERNAME` | Session Pooler runtime PostgreSQL username (`evora_app_runtime.<project-ref>`, subject to actual role/pooler config; `postgres.<project-ref>` is temporary for initial connectivity verification only) | `evora_app_runtime.bpikdjmpzifmdlhqyjai` |
| `SUPABASE_DATABASE_PASSWORD` | Database password (never commit, document, or share) | *(stored only in local `.env` or secret manager)* |
| `SUPABASE_PROJECT_URL` | Supabase API base URL | `https://bpikdjmpzifmdlhqyjai.supabase.co` |
| `SUPABASE_JWKS_URL` | Public JWKS endpoint for future JWT verification | `https://bpikdjmpzifmdlhqyjai.supabase.co/auth/v1/.well-known/jwks.json` |
| `SUPABASE_FLYWAY_ENABLED` | Safety guard preventing accidental cloud DDL. Keep `false`: cloud migrations run through the `migrate` profile, never at runtime startup | `false` |
| `MIGRATION_DATABASE_URL` | `migrate` profile only: Session Pooler JDBC URL for the one-off Flyway job | `jdbc:postgresql://<session-pooler-host>:5432/postgres?sslmode=require` |
| `MIGRATION_DATABASE_USERNAME` | `migrate` profile only: migration login, usable only inside an open migration window | `evora_migrator.bpikdjmpzifmdlhqyjai` |
| `MIGRATION_DATABASE_PASSWORD` | `migrate` profile only: set for the duration of the job, then remove | *(never stored in Git)* |

> **Never** use the Supabase `service_role` API key as a JDBC database password, and **never** expose database passwords or `service_role` keys to the React Native client.

---

## 4. SSL Requirements

- Cloud PostgreSQL connections **must** enforce TLS using `?sslmode=require` in `SUPABASE_DATABASE_URL` (or `sslmode=verify-full` with the Supabase CA certificate in production).
- [application-supabase.yml](../src/main/resources/application-supabase.yml) also sets `spring.datasource.hikari.data-source-properties.sslmode: require` so SSL is enforced at the Hikari datasource layer.

---

## 5. Standardized Windows Startup & `.env` Loading (`supabase` Profile)

Spring Boot 4.2.0 does not auto-load arbitrary `.env` files by convention. Both [application-dev.yml](../src/main/resources/application-dev.yml) and [application-supabase.yml](../src/main/resources/application-supabase.yml) explicitly import `backend/.env` using:

```yaml
spring:
  config:
    import: optional:file:.env[.properties]
```

Because `.env` resolves relative to the JVM working directory (and `spring-boot:run` defaults `workingDirectory` to `${project.basedir}`), **always start the backend from the `EVORA/backend` directory**:

- **File encoding & syntax:** Save `backend/.env` as **UTF-8 without BOM** (or ASCII). Because Spring Boot parses it as `[.properties]`, do **not** wrap values in quotes (`"..."` / `'...'`) and avoid unescaped backslashes (`\`).
- **No CLI secrets:** Never pass passwords or connection strings on the command line (`-D...` or `--spring.datasource.password=...`), as command-line arguments are visible in process lists and shell history.
- **Profile isolation:** Activate only `supabase` (do not combine `dev,supabase`). Local `dev` (Docker PostgreSQL 17) and default `local` (no database) profiles remain unaffected.

To run against Supabase from Windows 11 PowerShell once `backend/.env` is populated with your Mumbai Session Pooler credentials (starting from `EVORA\backend`):

```powershell
Set-Location <path-to-repo>\EVORA\backend

$env:JAVA_HOME = "C:\Program Files\Android\Android Studio\jbr"
$env:Path = "$env:JAVA_HOME\bin;$env:Path"

.\mvnw.cmd spring-boot:run "-Dspring-boot.run.profiles=supabase"
```

If running a packaged JAR instead of `mvnw.cmd`, run from the same `EVORA\backend` working directory so `file:.env[.properties]` resolves `backend\.env`:

```powershell
Set-Location <path-to-repo>\EVORA\backend
java -jar target\backend-0.0.1-SNAPSHOT.jar --spring.profiles.active=supabase
```

---

## 6. Security Precautions

Follow the security architecture defined in [DATABASE_DESIGN.md](./DATABASE_DESIGN.md):

- **`evora` is a private schema:** Do not add `evora` to Supabase Data API **Exposed schemas**; keep `anon` and `authenticated` roles revoked from `evora`.
- **`auth.users` ownership:** Supabase Auth owns `auth.users`. Flyway must only manage `evora` (`spring.flyway.schemas: evora`, `create-schemas: false` on cloud until explicitly approved).
- **Provisioning runbook:** The exact, tested SQL for creating the roles and schema, the migration-window procedure, the auth FK step, rollbacks and the read-only audit is in [database/security/README.md](./database/security/README.md).
- **Temporary admin vs. least-privilege roles (mandatory before rollout):** `postgres.<project-ref>` (`postgres.bpikdjmpzifmdlhqyjai`) is an administrator-level credential used **only for initial connectivity verification** and must **never** be used as the permanent application runtime credential. Before domain migrations and application rollout, provision:
  - `evora_migrator` for controlled Flyway migrations (`CREATE`/`ALTER`/`DROP` on `evora` only).
  - `evora_app_runtime` for application DML operations only (`SELECT`/`INSERT`/`UPDATE`/`DELETE` on `evora.*`, no DDL privileges), using Session Pooler username `evora_app_runtime.<project-ref>` (`evora_app_runtime.bpikdjmpzifmdlhqyjai`, subject to actual role and pooler configuration).
- **No implicit RLS identity on JDBC:** Spring Boot's HikariCP pool connects as a fixed DB role and does not automatically populate `auth.uid()`; ownership enforcement happens in Spring Security + service/repository queries (with composite FKs in PostgreSQL).

---

## 7. Intentionally Deferred Operations

Status at the end of Phase 2 (2026-12-06):

1. **Implemented and tested locally; not executed on Supabase Cloud (owner approval required):** creating `evora_migrator`, `evora_app_runtime` and the `evora` schema (`cloud/step3_provision.sql`), and running Flyway `V1`–`V5` plus the P001 auth FK. A full rehearsal on the Supabase image `supabase/postgres:17.12.0.005` passed (`verify_readonly.sql`: 27 PASS, 0 FAIL).
2. **Implemented:** JPA domain entities and repositories for all nine tables (`V2`–`V5`).
3. **Phase 3 (not started):** Spring Security JWT validation and `evora.user_profiles` auto-provisioning.

---

## 8. Connection Troubleshooting

- **`UnknownHostException` or timeout on database host:** Verify `SUPABASE_DATABASE_URL` uses the exact **Session Pooler** hostname (`*.pooler.supabase.com`) from **Supabase Dashboard → Connect → Direct Connection string → Session pooler** on port `5432` (not the IPv6-only `db.<project-ref>.supabase.co` direct host).
- **`Tenant or user not found` / `password authentication failed`:** Confirm `SUPABASE_DATABASE_USERNAME` matches `evora_app_runtime.bpikdjmpzifmdlhqyjai` (or temporary `postgres.bpikdjmpzifmdlhqyjai` during initial pre-role verification only) and `SUPABASE_DATABASE_PASSWORD` in `backend/.env` matches the corresponding database password in Supabase (do **not** wrap values in quotes or use unescaped backslashes in `.properties` syntax).
- **`FATAL: SSL connection is required`:** Verify `?sslmode=require` is present on `SUPABASE_DATABASE_URL`.
- **Errors or Flyway lock failures on port `6543`:** Port `6543` is the **Transaction Pooler** and must not be used for this setup; use the **Session Pooler** on port `5432`.
