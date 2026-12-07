# EVORA — Account deletion (decision D2)

**Status:** implemented and verified (2026-12-07).
* API and database: Flyway V6, `DELETE /api/v1/me`.
* Keycloak: realm `evora` enables the `delete_account` action.
* Client screens that drive the flow are Phase 4 work.

## 1. Policy (approved)

| Rule | Implementation |
|---|---|
| Immediate deletion after explicit confirmation | `DELETE /api/v1/me?confirm=true`; no grace period, no soft delete, no restore |
| Deletion covers all of the user's EVORA data | Profile, vehicles, journeys, route snapshots, charging sessions, battery readings |
| Keycloak account removed with its supported capability | Keycloak's application-initiated action `kc_action=delete_account` |
| No administrative client secret | None exists. The API never calls the Keycloak admin API |
| No undocumented retention | Everything kept is listed in §5 |

**No legal, audit or operational retention requirement is documented anywhere in the project** (roadmap, design and
handover documents were checked). Charging sessions, battery readings and sync records have no special retention
rule, so they are deleted with the account. A legal review, for example under India's DPDP Act, may still be
needed before production; that is an owner decision, not a technical one.

## 2. The two systems and the order of operations

EVORA data (PostgreSQL) and the sign-in account (Keycloak) are separate systems. They are deleted in two steps,
**EVORA data first**:

1. **The client asks the user to confirm** (Phase 4 screen). It must state that deletion is permanent and immediate.
2. **`DELETE /api/v1/me?confirm=true`** with the user's access token. In one database transaction, the API:
   - takes a per-subject advisory lock;
   - deletes the `user_profiles` row, which cascades to every user-owned table (V2, V4, V5 foreign keys,
     `ON DELETE CASCADE`);
   - records the token subject in `evora.deleted_accounts`.

   Either all of it happens or none of it does. The response:
   ```json
   { "evoraDataDeleted": true, "deletedAt": "2026-12-07T17:40:12.123456Z",
     "identityAccountDeleted": false, "identityAccountAction": "delete_account" }
   ```
   `identityAccountDeleted` is always `false`: the API cannot delete the Keycloak account and never claims it did.
3. **The client opens Keycloak's delete-account action** in the system browser or an in-app auth session. It uses
   the normal authorization request plus `kc_action=delete_account`:
   ```
   GET {issuer}/protocol/openid-connect/auth?client_id=evora-mobile&response_type=code&scope=openid
       &redirect_uri=evora://callback&code_challenge=…&code_challenge_method=S256&state=…&kc_action=delete_account
   ```
   - Keycloak asks for the password again (re-authentication), then shows its own confirmation page, then deletes
     the user.
   - Keycloak 26.8.2 then shows its sign-in page; it does **not** redirect to the app (observed live).
   - The client should treat a closed or returned browser as "finished", then confirm the result: a
     refresh-token grant must now fail with `invalid_grant`.
4. **The client discards all local data and tokens** (SQLite, secure storage).

Why EVORA data first? If the order were reversed and the app failed after step 3, the user's EVORA data would be
orphaned, and the user could no longer authenticate to delete it. Without an admin credential, nothing could find
or remove it.

## 3. Partial failure and recovery

| What failed | Result | Recovery |
|---|---|---|
| Step 2 fails (database error) | Transaction rolls back: all data intact, no tombstone, generic `500` problem. The client must not start step 3 | Retry step 2. Tested: `AccountDeletionApiIntegrationTest.aDatabaseFailureRollsBackTheWholeDeletion` |
| Step 2 succeeds, step 3 abandoned or failed | EVORA data erased. The Keycloak account still exists, and the user can still sign in to Keycloak. Every EVORA request for that subject gets `403 Account deleted`, so no data is readable and no profile can be recreated | Run step 3 again (the app should offer this whenever it receives `403 Account deleted`). Or delete the account in the Keycloak Account Console. Verified live (E2E "PARTIAL FAILURE" and "RECOVERY" checks) |
| Step 2 repeated (lost response, retry) | Idempotent: `200` with the original `deletedAt` | None needed |
| User signs up again with the same e-mail after full deletion | Keycloak issues a **new** subject id, so the user gets a fresh, empty EVORA profile | Expected behaviour (verified live) |

## 4. After deletion: tokens and sessions

- Access tokens are stateless JWTs that live up to **300 s**, so one issued before the deletion stays
  cryptographically valid until it expires.
- The API therefore checks `evora.deleted_accounts` on every `/api/v1/**` request (`DeletedAccountGuard`) and
  answers `403` with `title: "Account deleted"`.
- Profile creation (`insertIfAbsent`) refuses tombstoned subjects under the same advisory lock, so a request racing
  the deletion cannot resurrect the profile.
- After step 3, Keycloak has removed the user, their sessions and their refresh tokens. No new token can be issued.

## 5. What is retained, and why

| Data | Where | Why | How long |
|---|---|---|---|
| Token subject UUID and `deleted_at` | `evora.deleted_accounts` | Blocks still-valid tokens, and blocks a deleted-but-not-yet-identity-deleted user from recreating data. Not a name, e-mail or any profile data | Indefinitely (it is an opaque id). Purging rows older than the access-token lifetime is possible **only after** the Keycloak account is gone. That cleanup job is a production decision |
| One INFO log line `EVORA account data erased (subject <uuid>, profile existed: true)` | API logs | Operational trace of the deletion | Log retention is a production hosting decision (deferred) |
| Database backups taken before the deletion | Wherever backups are stored (none automated yet; manual dev backups live in `%USERPROFILE%\evora-backups`) | Disaster recovery | Until the backups expire. A production backup-retention policy is a deferred hosting decision |
| Shared catalogue rows the user referenced | `vehicle_battery_specs`, `charging_stations` | Not personal data | Unchanged |

## 6. Keycloak configuration (committed realm `backend/keycloak/evora-realm.json`)

- The required action `delete_account` is **enabled**. The realm file lists all 14 Keycloak 26.8.2 default
  actions, so none is dropped; only `delete_account` changes from its default (disabled).
- The default role `default-roles-evora` includes `account/delete-account` (plus the defaults `view-profile`,
  `manage-account`, `offline_access`, `uma_authorization`). Every user, including existing ones, therefore holds it.
- **Applying it to an existing Keycloak:** `--import-realm` skips a realm that already exists.
  - On this machine no Keycloak volume exists yet, so the first `docker compose up keycloak` imports the new file.
  - Where a realm already exists, enable *Authentication → Required actions → Delete Account* and add
    `account → delete-account` to *Realm roles → default-roles-evora* in the admin console. Or recreate the
    `evora_keycloak_data` volume, which loses that Keycloak's users.

## 7. Verification evidence

**Automated** (`.\mvnw.cmd -B clean verify`): `AccountDeletionApiIntegrationTest` has 6 tests, covering:
- full cascade (7 rows: profile, vehicle, journey, route, session, 2 readings);
- another user's data untouched; shared station and spec untouched; tombstone written;
- confirmation required (missing / `false` / garbage → 400) and authentication required (401);
- repeated request idempotent;
- deletion of a user who never created a profile;
- every later request with the old token → 403 (GET/PATCH me, vehicles list/create, journeys, sessions, catalogue),
  and no profile recreated;
- simulated database failure → 500, full rollback, no tombstone, then a successful retry.

**Live** (`backend/e2e/Run-Phase3E2E.ps1`, real Keycloak 26.8.2 with the committed realm, real API jar, throwaway
PostgreSQL 17): 20/20 checks, covering:
- 400 without `confirm`, 401 without a token, 200 with an honest report;
- old token → 403; repeated delete → 200;
- Keycloak `delete_account` (re-authentication + confirmation) → refresh token `invalid_grant`, password sign-in
  fails;
- e-mail re-registrable → new subject, fresh empty profile;
- abandoned Keycloak step → sign-in still possible but EVORA → 403; later recovery completes the deletion.
