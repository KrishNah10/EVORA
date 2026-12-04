# EVORA — Project Overview

> **Status:** Approved Product Scope & Phase 0 Baseline (Documentation finalized; application scaffolding pending environment remediation and Phase 1 kickoff).

## 1. Problem Statement

Electric vehicle (EV) adoption in India is accelerating across both **electric four-wheelers (e-4W)** and **electric two-wheelers (e-2W)**, yet intercity and regional travel remains constrained by range anxiety, fragmented charging networks, inconsistent charger uptime, varied connector standards, steep terrain changes, and unreliable mobile connectivity along highways and hill corridors.

Conventional navigation apps either treat EVs like internal combustion vehicles or rely on routing models and online-only assumptions poorly suited to Indian conditions. EVORA addresses these gaps with an **offline-first, battery-aware, agentic journey planner** engineered for Indian vehicle profiles, road characteristics, and charging infrastructure.

## 2. Approved Product Scope & Rollout Strategy

### Pilot Geography
- **Initial Pilot Geography:** **Kerala, India** — selected as the initial launch region to validate dense intercity corridors, coastal-to-ghat elevation gradients, monsoon/ambient HVAC impacts, and intermittent rural/hill connectivity before broader pan-India expansion.

### Vehicle Scope & Phasing
1. **Phase-1 Priority — Electric Four-Wheelers (e-4W):**
   - Primary MVP user base: intercity and regional e-4W drivers using CCS2, Type 2, and Bharat DC-001 / AC-001 connectors.
   - Focuses on highway fast-charging stop optimization, backup charger selection, HVAC/elevation energy modeling, and cached corridor recovery.
2. **Subsequent Rollout — Electric Two-Wheelers (e-2W):**
   - Planned follow-on rollout building on the shared vehicle-class abstractions (smaller ~2–5 kWh battery packs, slower AC or proprietary charging networks, expressway/road-class restrictions, and higher sensitivity to gradient and payload).
3. **Separate Domain Module — Battery Swapping:**
   - Modeled as an **independent domain module** separate from plug-in kW charging curves (handling swap-network compatibility, battery pack specifications, subscription/eligibility rules, and bay/pack availability semantics) for phased integration alongside/following e-2W expansion.

### Primary User Personas
1. **Intercity e-4W Traveler (MVP Primary):** Needs reliable highway charging stops, backup ("Plan B") chargers near each planned stop, data freshness indicators, and offline recovery in cellular dead zones.
2. **Offline / Low-Connectivity Traveler (MVP Primary):** Downloads a trip corridor before departure and relies on cached corridor bundles and deterministic on-device SoC recovery when signal drops.
3. **Connected Vehicle Owner (Phased Telemetry):** Connects live SoC via compatible OBD-II/BLE adapters (e-4W) or supported OEM integrations where available, with manual SoC entry always supported as a baseline fallback.
4. **Daily & Peri-Urban e-2W Rider (Subsequent Rollout):** Needs accurate range estimation across terrain and riding modes, plus compatible slow/fast chargers or battery-swapping stations.

## 3. Core Objectives

| # | Objective | Key Capabilities |
|---|-----------|------------------|
| 1 | **Intelligent EV Journey Planning** | Multi-waypoint routing via Valhalla + OpenStreetMap tuned for Indian road classes and vehicle restrictions. |
| 2 | **Battery-Aware Route Calculation** | Deterministic, physics-informed State-of-Charge (SoC) simulation across route segments with configurable safety reserve buffers. |
| 3 | **Energy Consumption Prediction** | Segment-level Wh/km estimation incorporating elevation gain/loss, road class, speed profile, ambient/HVAC load, and vehicle parameters. |
| 4 | **Charging Station Discovery & Confidence** | Spatial discovery across public and partner data sources, filtered by connector type, power rating (kW), operator, **data freshness indicators**, and **availability confidence**. |
| 5 | **Automatic Charging Stop Recommendations** | Dynamic stop placement minimizing total travel + charging time while pairing primary stops with reachable backup options. |
| 6 | **Offline-First Navigation & Corridor Recovery** | Pre-trip **cached corridor recovery** in MVP (route geometry, elevation checkpoints, MapLibre offline tile packs, primary & backup chargers); full offline road-network rerouting is deferred to future research. |
| 7 | **Intelligent Agentic Assistance** | Provider-independent tool-calling AI co-pilot for contextual trade-off explanations and contingency suggestions—never estimating battery math probabilistically. |
| 8 | **Phased Vehicle Connectivity & Telemetry** | Manual SoC baseline in MVP, followed by compatible e-4W OBD-II/OEM integrations and future research for manufacturer-specific e-2W integrations. |
| 9 | **Privacy-Preserving Personalization** | **Anonymous local usage** initially (no mandatory sign-in), with **optional account-based synchronization** for vehicle profiles, preferences, and trip history. |

## 4. Charging Data Strategy & Confidence Model

- **Data Sources:** Charging station metadata will combine **public/open datasets** and **partner/operator feeds** as they are integrated and verified. *(No external partner APIs are assumed live until formally integrated and tested.)*
- **Freshness & Availability Confidence:** Because real-time charger uptime varies across networks, every station and connector record must surface:
  - Source attribution (public dataset, partner feed, or community check-in),
  - Explicit **`last_verified_at` / `status_updated_at` timestamps**,
  - A human-readable **freshness indicator** and **availability confidence score** to distinguish live-verified status from stale or static records.
- **No Fabricated Live Status:** Both UI views and the AI assistant must never present static or stale station records as confirmed real-time availability.

## 5. High-Level Constraints & Assumptions

- **Strict Frontend/Backend Decoupling:** `frontend/` and `backend/` are independent deployable units bound by versioned **OpenAPI** contracts and generated frontend TypeScript types.
- **Deterministic Safety Rule:** All battery reachability, SoC consumption, and charging stop feasibility calculations must come from deterministic physics/routing logic verified against shared test vectors—never from LLM inference.
- **Anonymous Local-First Privacy:** Core planning and offline corridor recovery must work locally without requiring user registration or cloud telemetry uploads.
- **Scoped Offline Guarantees:** MVP guarantees **cached corridor recovery** (including offline MapLibre viewing within licensed tile-download limits), not arbitrary offline road-network rerouting.
