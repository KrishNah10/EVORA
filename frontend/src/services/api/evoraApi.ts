import { z } from 'zod';
import { apiRequest, type ApiResult } from './client';
import {
  AccountDeletionResponseSchema,
  BatteryRecordBatchResponseSchema,
  BatteryRecordPageResponseSchema,
  BatteryRecordResponseSchema,
  ChargingSessionResponseSchema,
  JourneyResponseSchema,
  JourneyRouteResponseSchema,
  ProfileResponseSchema,
  SyncChangesResponseSchema,
  VehicleResponseSchema,
  type AccountDeletionResponse,
  type BatteryRecordBatchResponse,
  type BatteryRecordPageResponse,
  type BatteryRecordResponse,
  type ChargingSessionResponse,
  type JourneyResponse,
  type JourneyRouteResponse,
  type ProfileResponse,
  type SyncChangesResponse,
  type VehicleResponse,
  type WaypointsSummaryV1,
} from './schemas';

export const evoraApi = {
  // Profile & Account
  async getMe(): Promise<ProfileResponse> {
    return (
      await apiRequest({
        method: 'GET',
        path: '/api/v1/me',
        schema: ProfileResponseSchema,
        auth: 'required',
      })
    ).data;
  },

  async patchMe(body: {
    expectedSyncVersion: number;
    displayName?: string | null;
    preferredDistanceUnit?: 'KM' | 'MI';
    preferredCurrency?: string;
    timezone?: string;
    clientUpdatedAt?: string | null;
  }): Promise<ProfileResponse> {
    return (
      await apiRequest({
        method: 'PATCH',
        path: '/api/v1/me',
        body,
        schema: ProfileResponseSchema,
        auth: 'required',
      })
    ).data;
  },

  async deleteMeAccount(): Promise<AccountDeletionResponse> {
    return (
      await apiRequest({
        method: 'DELETE',
        path: '/api/v1/me',
        query: { confirm: true },
        schema: AccountDeletionResponseSchema,
        auth: 'required',
      })
    ).data;
  },

  // Vehicles
  async listVehicles(): Promise<VehicleResponse[]> {
    return (
      await apiRequest({
        method: 'GET',
        path: '/api/v1/vehicles',
        schema: z.array(VehicleResponseSchema),
        auth: 'required',
      })
    ).data;
  },

  async createVehicle(body: {
    id?: string;
    batterySpecId: string;
    nickname: string;
    registrationNumber?: string | null;
    vin?: string | null;
    telemetryCapability?: 'NONE' | 'OBD_BLE' | 'OEM_CLOUD_API' | 'HYBRID';
    telemetryProvider?: string | null;
    minReserveSocPct?: number;
    targetChargeSocPct?: number;
    defaultVehicle?: boolean;
    clientUpdatedAt?: string | null;
  }): Promise<ApiResult<VehicleResponse>> {
    return apiRequest({
      method: 'POST',
      path: '/api/v1/vehicles',
      body,
      schema: VehicleResponseSchema,
      auth: 'required',
    });
  },

  async patchVehicle(
    vehicleId: string,
    body: {
      expectedSyncVersion: number;
      batterySpecId?: string;
      nickname?: string;
      registrationNumber?: string | null;
      vin?: string | null;
      minReserveSocPct?: number;
      targetChargeSocPct?: number;
      defaultVehicle?: boolean;
      vehicleStatus?: 'ACTIVE' | 'ARCHIVED';
      clientUpdatedAt?: string | null;
    },
  ): Promise<VehicleResponse> {
    return (
      await apiRequest({
        method: 'PATCH',
        path: `/api/v1/vehicles/${vehicleId}`,
        body,
        schema: VehicleResponseSchema,
        auth: 'required',
      })
    ).data;
  },

  async deleteVehicle(vehicleId: string, expectedSyncVersion: number): Promise<void> {
    await apiRequest({
      method: 'DELETE',
      path: `/api/v1/vehicles/${vehicleId}`,
      query: { expectedSyncVersion },
      auth: 'required',
    });
  },

  // Journeys & Routes
  async listJourneys(): Promise<JourneyResponse[]> {
    return (
      await apiRequest({
        method: 'GET',
        path: '/api/v1/journeys',
        schema: z.array(JourneyResponseSchema),
        auth: 'required',
      })
    ).data;
  },

  async createJourney(body: {
    id?: string;
    vehicleId: string;
    title?: string | null;
    originName: string;
    originLatitude: number;
    originLongitude: number;
    destinationName: string;
    destinationLatitude: number;
    destinationLongitude: number;
    initialSocPct: number;
    initialSocSource?: 'TELEMETRY_OBD' | 'TELEMETRY_OEM' | 'ESTIMATED' | 'MANUAL';
    targetArrivalSocPct?: number;
    plannedDepartureAt?: string | null;
    offlineCreated?: boolean;
    clientUpdatedAt?: string | null;
  }): Promise<ApiResult<JourneyResponse>> {
    return apiRequest({
      method: 'POST',
      path: '/api/v1/journeys',
      body,
      schema: JourneyResponseSchema,
      auth: 'required',
    });
  },

  async patchJourney(
    journeyId: string,
    body: {
      expectedSyncVersion: number;
      title?: string | null;
      vehicleId?: string;
      initialSocPct?: number;
      targetArrivalSocPct?: number;
      journeyStatus?: 'PLANNED' | 'ACTIVE' | 'PAUSED' | 'COMPLETED' | 'CANCELLED' | 'RECOVERED_OFFLINE';
      clientUpdatedAt?: string | null;
    },
  ): Promise<JourneyResponse> {
    return (
      await apiRequest({
        method: 'PATCH',
        path: `/api/v1/journeys/${journeyId}`,
        body,
        schema: JourneyResponseSchema,
        auth: 'required',
      })
    ).data;
  },

  async deleteJourney(journeyId: string, expectedSyncVersion: number): Promise<void> {
    await apiRequest({
      method: 'DELETE',
      path: `/api/v1/journeys/${journeyId}`,
      query: { expectedSyncVersion },
      auth: 'required',
    });
  },

  async listJourneyRoutes(journeyId: string): Promise<JourneyRouteResponse[]> {
    return (
      await apiRequest({
        method: 'GET',
        path: `/api/v1/journeys/${journeyId}/routes`,
        schema: z.array(JourneyRouteResponseSchema),
        auth: 'required',
      })
    ).data;
  },

  async createJourneyRoute(
    journeyId: string,
    body: {
      id?: string;
      routeSource: 'ONLINE_PLANNER' | 'OFFLINE_CACHE' | 'AGENTIC_REROUTE' | 'MANUAL';
      totalDistanceKm: number;
      estimatedDurationMinutes: number;
      estimatedEnergyKwh: number;
      estimatedArrivalSocPct: number;
      predictedChargingStops?: number;
      encodedPolyline?: string | null;
      waypointsSummary?: WaypointsSummaryV1 | null;
      confidenceLevel?: 'HIGH' | 'MEDIUM' | 'LOW';
      selected?: boolean;
      clientUpdatedAt?: string | null;
    },
  ): Promise<ApiResult<JourneyRouteResponse>> {
    return apiRequest({
      method: 'POST',
      path: `/api/v1/journeys/${journeyId}/routes`,
      body,
      schema: JourneyRouteResponseSchema,
      auth: 'required',
    });
  },

  async selectJourneyRoute(journeyId: string, routeId: string): Promise<JourneyRouteResponse> {
    return (
      await apiRequest({
        method: 'POST',
        path: `/api/v1/journeys/${journeyId}/routes/${routeId}/select`,
        schema: JourneyRouteResponseSchema,
        auth: 'required',
      })
    ).data;
  },

  // Charging Sessions
  async listChargingSessions(journeyId?: string): Promise<ChargingSessionResponse[]> {
    return (
      await apiRequest({
        method: 'GET',
        path: '/api/v1/charging-sessions',
        query: journeyId ? { journeyId } : undefined,
        schema: z.array(ChargingSessionResponseSchema),
        auth: 'required',
      })
    ).data;
  },

  async createChargingSession(body: {
    id?: string;
    vehicleId: string;
    journeyId?: string | null;
    stationId?: string | null;
    connectorId?: string | null;
    adHocLocationName?: string | null;
    sessionStatus?: 'PLANNED' | 'IN_PROGRESS' | 'COMPLETED' | 'ABORTED' | 'FAILED';
    dataSource: 'TELEMETRY' | 'CPO_RECEIPT' | 'ESTIMATED' | 'MANUAL';
    startedAt?: string | null;
    endedAt?: string | null;
    startSocPct?: number | null;
    endSocPct?: number | null;
    energyDeliveredKwh?: number | null;
    peakPowerKw?: number | null;
    totalCostInr?: number | null;
    clientUpdatedAt?: string | null;
  }): Promise<ApiResult<ChargingSessionResponse>> {
    return apiRequest({
      method: 'POST',
      path: '/api/v1/charging-sessions',
      body,
      schema: ChargingSessionResponseSchema,
      auth: 'required',
    });
  },

  async patchChargingSession(
    sessionId: string,
    body: {
      expectedSyncVersion: number;
      sessionStatus?: 'PLANNED' | 'IN_PROGRESS' | 'COMPLETED' | 'ABORTED' | 'FAILED';
      endSocPct?: number | null;
      energyDeliveredKwh?: number | null;
      totalCostInr?: number | null;
      endedAt?: string | null;
      clientUpdatedAt?: string | null;
    },
  ): Promise<ChargingSessionResponse> {
    return (
      await apiRequest({
        method: 'PATCH',
        path: `/api/v1/charging-sessions/${sessionId}`,
        body,
        schema: ChargingSessionResponseSchema,
        auth: 'required',
      })
    ).data;
  },

  async deleteChargingSession(sessionId: string, expectedSyncVersion: number): Promise<void> {
    await apiRequest({
      method: 'DELETE',
      path: `/api/v1/charging-sessions/${sessionId}`,
      query: { expectedSyncVersion },
      auth: 'required',
    });
  },

  // Battery Consumption Records
  async createBatteryRecords(records: {
    id?: string;
    vehicleId: string;
    journeyId?: string | null;
    journeyRouteId?: string | null;
    recordedAt: string;
    dataSource: 'TELEMETRY_OBD' | 'TELEMETRY_OEM' | 'ESTIMATED' | 'MANUAL';
    socPct: number;
    odometerKm?: number | null;
    clientUpdatedAt?: string | null;
  }[]): Promise<BatteryRecordBatchResponse> {
    return (
      await apiRequest({
        method: 'POST',
        path: '/api/v1/battery-records',
        body: { records },
        schema: BatteryRecordBatchResponseSchema,
        auth: 'required',
      })
    ).data;
  },

  async listBatteryRecords(params?: {
    vehicleId?: string;
    journeyId?: string;
    limit?: number;
  }): Promise<BatteryRecordPageResponse> {
    return (
      await apiRequest({
        method: 'GET',
        path: '/api/v1/battery-records',
        query: params,
        schema: BatteryRecordPageResponseSchema,
        auth: 'required',
      })
    ).data;
  },

  async getLatestBatteryRecord(vehicleId: string): Promise<BatteryRecordResponse> {
    return (
      await apiRequest({
        method: 'GET',
        path: '/api/v1/battery-records/latest',
        query: { vehicleId },
        schema: BatteryRecordResponseSchema,
        auth: 'required',
      })
    ).data;
  },

  // Incremental Sync Feed
  async pullSyncChanges(cursor: number, limit: number = 100): Promise<SyncChangesResponse> {
    return (
      await apiRequest({
        method: 'GET',
        path: '/api/v1/sync/changes',
        query: { cursor, limit },
        schema: SyncChangesResponseSchema,
        auth: 'required',
      })
    ).data;
  },
};
