# EVORA — Team Workflow & Engineering Standards

> **Status:** Finalized Phase 0 Engineering Standards.

## 1. Repository & Modularity Rules

- **Strict Decoupling:** `frontend/` and `backend/` maintain independent `package.json`, dependencies, build scripts, and environment configurations. Never import runtime backend code into the mobile client or vice versa.
- **OpenAPI Contract-First Workflow:** All API endpoints and payload schemas live in versioned **OpenAPI v1** specifications owned by `backend/`. `frontend/` consumes **generated TypeScript types** derived from those specs—manual DTO duplication across repositories is prohibited.
- **Deterministic Parity via Shared Test Vectors:** Deterministic EV energy consumption and SoC formulas implemented separately in `backend/` and `frontend/` must be verified against a shared, versioned suite of **deterministic JSON test vectors** in automated tests.
- **Isolated Domain Modules:** Plug-in charging, **battery swapping** (separate domain module), vehicle telemetry adapters, and AI provider adapters must remain cleanly isolated behind interface boundaries.

## 2. Git Branching & Commit Strategy

### Branch Naming
- `main` — Default, protected baseline branch. Never commit unverified code directly to `main` once feature development begins.
- `feature/<scope>-<short-description>` — e.g., `feature/backend-soc-engine`, `feature/mobile-offline-store`
- `fix/<scope>-<short-description>` — Bug fixes
- `docs/<short-description>` — Documentation updates

### Commit Message Convention (Conventional Commits)
- `feat(scope): ...` — New capability
- `fix(scope): ...` — Bug fix
- `docs(scope): ...` — Documentation changes
- `chore(scope): ...` — Tooling, config, dependency updates
- `test(scope): ...` — Unit/integration tests

### Remote Push & History Policy
- Never rewrite shared commit history or force-push `main`.
- Never push secrets, API keys, `.env*` files (except sanitized `.env.example`), keystores, or certificates to GitHub.
- Never push without explicit review/approval when working from milestone gates.

## 3. Dependency, Environment & Verification Discipline

1. **Justify Every Dependency:** No package may be added without documenting its purpose, bundle/runtime impact, and license compatibility.
2. **Environment Variable Discipline:** All `.env*` files are gitignored by default; only sanitized `.env.example` templates are committed.
3. **Runtime Standardization:**
   - **Node.js:** Standardize on **Node.js 22 LTS** for CI and team baseline (`.nvmrc` / `engines` to be added during scaffolding). Verify compatibility if developing locally on newer Node majors (e.g., `v24.18.0`).
   - **Java / Android:** Standardize on **JDK 17 LTS** (`JAVA_HOME`) with `ANDROID_HOME` and `platform-tools` (`adb`) active on `PATH` for Expo Development Builds on Android.
4. **Verification Before Merge:** Every PR or milestone step requires:
   - Type-checking (`tsc --noEmit`) passing cleanly.
   - OpenAPI type generation up to date with backend specs.
   - Deterministic physics test vectors and unit/integration tests passing without skipped assertions.
   - Updated documentation when architecture, ADRs, or contracts change.

## 4. Windows Development Conventions

- Keep workspace paths concise and outside cloud-synced folders (such as OneDrive) — EVORA resides at `C:\PROJECTS\EVORA`.
- Ensure `%JAVA_HOME%\bin` (JDK 17) precedes legacy `Oracle\Java\java8path` / `javapath` entries in Windows `PATH`.
- Configure PowerShell execution policy (`Set-ExecutionPolicy -Scope CurrentUser RemoteSigned`) or invoke `npm.cmd` so Node/Expo CLI scripts execute reliably.
