# EVORA — Offline-First Agentic EV Journey Planner

EVORA is an offline-first, battery-aware, agentic electric vehicle (EV) journey-planning platform designed for India, starting with a **Kerala, India** pilot focused on **electric four-wheelers (e-4W)**, followed by a subsequent rollout for **electric two-wheelers (e-2W)** and a separate **battery-swapping** domain module.

> **Project Status:** Phase 0, Step 3 — Architecture Finalization & Git Baseline (`main` branch initialized with finalized documentation and repository configuration; application scaffolding is pending local Windows environment remediation).

## Approved Architecture & Stack Summary

- **Mobile Client (`frontend/`):** React Native + Expo Development Builds (TypeScript), `expo-sqlite`, MapLibre offline map viewing (licensed tile-download strategy).
- **Backend Platform (`backend/`):** Node.js (standardized on Node 22 LTS) + TypeScript + Fastify, PostgreSQL + PostGIS, Drizzle ORM + typed PostGIS SQL, Valhalla routing on OpenStreetMap data.
- **API & Parity Contracts:** Versioned **OpenAPI v1** specs with generated frontend TypeScript types (zero runtime coupling) and shared deterministic JSON test vectors for battery/SoC calculations.
- **Offline Scope:** MVP provides **cached corridor recovery** (pre-packaged corridor data, backup charging stations, and bounded tile caches with LRU/TTL eviction); full offline road-network rerouting is future research.
- **AI Layer:** Provider-independent tool-calling architecture handling contextual recommendations—never deterministic battery math.
- **Auth & Telemetry:** Anonymous local usage initially with optional account-based synchronization; phased vehicle telemetry (manual SoC baseline, compatible e-4W OBD-II/OEM integrations, future e-2W research).

## Repository Structure

```text
EVORA/
├── frontend/          # Mobile app workspace (pending minimal scaffolding)
├── backend/           # API & routing workspace (pending minimal scaffolding)
├── docs/              # Finalized Phase 0 architecture, stack, roadmap, and standards
├── .gitignore         # Monorepo ignore rules (.env* excluded, .env.example allowed)
└── README.md          # Project overview and current status
```

## Documentation Index

- [Project Overview](docs/PROJECT_OVERVIEW.md) — Kerala pilot scope, e-4W priority, e-2W & swapping phasing, freshness/confidence requirements.
- [System Architecture](docs/SYSTEM_ARCHITECTURE.md) — Subsystem architecture, ADR-001 through ADR-005, OpenAPI & test-vector parity, cache eviction, and anonymous usage.
- [Technology Stack](docs/TECH_STACK.md) — Approved stack, Drizzle + typed PostGIS SQL, Node.js version standardization, and operational trade-offs.
- [Development Roadmap](docs/DEVELOPMENT_ROADMAP.md) — Phase-gated delivery plan from Phase 0 baseline through field validation.
- [Team Workflow](docs/TEAM_WORKFLOW.md) — Branching (`main`), Conventional Commits, OpenAPI contract rules, and Windows environment conventions.

## Current Phase & Next Step

- **Completed:** Phase 0 Steps 1–3 (Environment audit & revalidation, architecture & ADR finalization, documentation baseline, `.gitignore` hardening, and `main` Git baseline).
- **Next:** Remediate local Windows environment blockers (install JDK 17 LTS, configure `JAVA_HOME`/`ANDROID_HOME`/`adb` in active `PATH`, enable PowerShell `RemoteSigned` for `CurrentUser`), then scaffold minimal `frontend/` and `backend/` baselines.
