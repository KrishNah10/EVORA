# EVORA Mobile (Expo / React Native)

**Status (2026-12-07):** design-system baseline with one status screen. The app **does not call the EVORA API
yet**: it has no API client, no sign-in and no local database. Connecting it to the backend is **Phase 4** and has
not started. The Phase 4 handover is section 20 of [`docs/PHASE_3_HANDOVER.md`](../docs/PHASE_3_HANDOVER.md).

| Item | Value |
|---|---|
| Expo SDK | `~58.1.1` |
| React Native | `0.88.1` |
| React | `19.3.0` |
| TypeScript | `~6.0.3` |
| Node | `>=22 <23` (`engines` in `package.json`) |
| Contents | Design tokens (`src/theme/`), UI primitives (`src/components/ui/`), `src/screens/StatusScreen.tsx` |
| Architecture plan | [`docs/FRONTEND_ARCHITECTURE.md`](docs/FRONTEND_ARCHITECTURE.md) |

## Commands (Windows PowerShell, from `frontend/`)

```powershell
npm ci                                   # install exactly what package-lock.json pins
npm run typecheck                        # tsc --noEmit
npm audit --audit-level=high             # fails only on high/critical advisories
npx expo export --platform android       # production Android JS bundle (Hermes); no native build
npm start                                # Expo dev server
```

Results on 2026-12-07 (Node 22.23.5): all four checks exit `0`. `npm audit` reports 3 **moderate** advisories in
Expo build tooling (`minimatch` via `@expo/fingerprint`); npm's only fix is an Expo major upgrade, which is not
done just for that.

**Not available yet:** there is no `lint` script, no ESLint configuration and no automated test suite. A native
Android build (Gradle / EAS) has not been set up; the bundle export above is the Android build check, and it runs
locally only. CI (`.github/workflows/ci.yml`) runs `npm ci`, `npm run typecheck` and
`npm audit --omit=dev --audit-level=high`.

## Backend contract the app will use (Phase 4)

- **API:** `/api/v1/**` on the Spring Boot backend. Every endpoint except health needs a Keycloak access token.
  Endpoint list: [`backend/README.md`](../backend/README.md#rest-api-apiv1); machine-readable contract:
  `GET /v3/api-docs` (`dev` profile).
- **Sign-in:** Keycloak realm `evora`, public client `evora-mobile`, authorization code flow with PKCE `S256`.
  Allowed redirect URIs are `evora://*` and `exp://*`. Note: `app.json` does not declare a `scheme` yet; the app
  needs `"scheme": "evora"` before `evora://` redirects can reach it.
- **Errors:** RFC 9457 `application/problem+json`. The app must handle `400` (with `errors[]`), `401`, `403`
  titled `Account deleted`, `404`, `409`, `413` and `500`.
- **Account deletion:** two steps, EVORA data first. See [`docs/ACCOUNT_DELETION.md`](../docs/ACCOUNT_DELETION.md).
