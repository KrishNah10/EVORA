import { create } from 'zustand';

/**
 * Reconstructed Stage 3 Zustand UI Store (zustand@^5.1.0).
 *
 * Strictly scoped to transient, in-memory UI state per docs/FRONTEND_ARCHITECTURE.md:
 * - Active planner form inputs during editing (saved offline drafts live in SQLite `journey_drafts`).
 * - Active station discovery filters and view toggle (`list` vs `map`).
 * - Active detail/selection pointers and transient banner alerts.
 *
 * Assumptions documented from architecture baseline:
 * - Never persists durable records, journey drafts, or outbox queues here.
 * - Never stores OAuth tokens or user secrets.
 * - Never duplicates NetInfo connectivity status (use `services/network/netinfo`).
 */

export type StationViewMode = 'list' | 'map';

export type CatalogConnectorFilter =
  | 'TYPE_2'
  | 'CCS2'
  | 'CHADEMO'
  | 'GB_T'
  | 'BHARAT_AC_001'
  | 'BHARAT_DC_001'
  | 'IS_17017_2_6'
  | 'PROPRIETARY_2W';

export interface TransientPlannerDraftInput {
  title: string;
  vehicleId: string | null;
  originName: string;
  originLatitude: string;
  originLongitude: string;
  destinationName: string;
  destinationLatitude: string;
  destinationLongitude: string;
  initialSocPct: string;
  targetArrivalSocPct: string;
}

export interface UiNotice {
  id: string;
  tone: 'info' | 'success' | 'warning' | 'error';
  message: string;
}

export interface UiStoreState {
  // Planner transient form fields (unsaved form controls only)
  plannerInput: TransientPlannerDraftInput;
  setPlannerField: <K extends keyof TransientPlannerDraftInput>(
    field: K,
    value: TransientPlannerDraftInput[K],
  ) => void;
  loadPlannerFromDraft: (draft: Partial<TransientPlannerDraftInput>) => void;
  resetPlannerInput: () => void;

  // Station discovery filters & mode
  stationViewMode: StationViewMode;
  connectorFilter: CatalogConnectorFilter | null;
  minPowerKwFilter: number | null;
  setStationViewMode: (mode: StationViewMode) => void;
  setConnectorFilter: (connector: CatalogConnectorFilter | null) => void;
  setMinPowerKwFilter: (kw: number | null) => void;
  resetStationFilters: () => void;

  // Vehicle spec filter & transient UI selections
  specCategoryFilter: 'ALL' | 'TWO_WHEELER' | 'THREE_WHEELER' | 'FOUR_WHEELER' | 'COMMERCIAL';
  setSpecCategoryFilter: (
    cat: 'ALL' | 'TWO_WHEELER' | 'THREE_WHEELER' | 'FOUR_WHEELER' | 'COMMERCIAL',
  ) => void;

  activeJourneyId: string | null;
  setActiveJourneyId: (journeyId: string | null) => void;

  notice: UiNotice | null;
  showNotice: (tone: UiNotice['tone'], message: string) => void;
  dismissNotice: () => void;
}

export const DEFAULT_PLANNER_INPUT: TransientPlannerDraftInput = {
  title: '',
  vehicleId: null,
  originName: 'Kochi',
  originLatitude: '9.931233',
  originLongitude: '76.267304',
  destinationName: 'Munnar',
  destinationLatitude: '10.088933',
  destinationLongitude: '77.059525',
  initialSocPct: '85',
  targetArrivalSocPct: '20',
};

export const useUiStore = create<UiStoreState>((set) => ({
  plannerInput: { ...DEFAULT_PLANNER_INPUT },
  setPlannerField: (field, value) =>
    set((state) => ({
      plannerInput: {
        ...state.plannerInput,
        [field]: value,
      },
    })),
  loadPlannerFromDraft: (draft) =>
    set((state) => ({
      plannerInput: {
        ...state.plannerInput,
        ...draft,
      },
    })),
  resetPlannerInput: () =>
    set({
      plannerInput: { ...DEFAULT_PLANNER_INPUT },
    }),

  stationViewMode: 'list',
  connectorFilter: null,
  minPowerKwFilter: null,
  setStationViewMode: (stationViewMode) => set({ stationViewMode }),
  setConnectorFilter: (connectorFilter) => set({ connectorFilter }),
  setMinPowerKwFilter: (minPowerKwFilter) => set({ minPowerKwFilter }),
  resetStationFilters: () =>
    set({
      connectorFilter: null,
      minPowerKwFilter: null,
    }),

  specCategoryFilter: 'FOUR_WHEELER',
  setSpecCategoryFilter: (specCategoryFilter) => set({ specCategoryFilter }),

  activeJourneyId: null,
  setActiveJourneyId: (activeJourneyId) => set({ activeJourneyId }),

  notice: null,
  showNotice: (tone, message) =>
    set({
      notice: {
        id: `${Date.now()}-${Math.random().toString(36).slice(2, 8)}`,
        tone,
        message,
      },
    }),
  dismissNotice: () => set({ notice: null }),
}));
