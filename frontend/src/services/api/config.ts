import Constants from 'expo-constants';
import { Platform } from 'react-native';

export const APP_CONSTANTS = {
  applicationId: 'com.evora.app',
  scheme: 'evora',
  oauthRedirectUri: 'evora://oauth/callback',
  clientVersion: Constants.expoConfig?.version ?? '0.1.0',
  getTimeoutMs: 15_000,
  writeTimeoutMs: 30_000,
  syncPageLimit: 100,
  outboxMaxRetries: 8,
  outboxBaseBackoffMs: 2_000,
  outboxMaxBackoffMs: 15 * 60 * 1_000,
} as const;

function defaultApiBaseUrl(): string {
  // Using adb reverse tcp:8080 tcp:8080 makes localhost:8080 work on both emulator and web;
  // fallback 10.0.2.2 supports emulator without reverse for API calls when explicitly configured.
  if (Platform.OS === 'android') {
    return 'http://localhost:8080';
  }
  return 'http://localhost:8080';
}

function defaultKeycloakIssuer(): string {
  return 'http://localhost:8081/realms/evora';
}

function stripTrailingSlash(url: string): string {
  return url.replace(/\/+$/, '');
}

export function getApiBaseUrl(): string {
  const configured = process.env.EXPO_PUBLIC_API_BASE_URL?.trim();
  const base = configured && configured.length > 0 ? configured : defaultApiBaseUrl();
  if (!/^https?:\/\//i.test(base)) {
    throw new Error(`Invalid EXPO_PUBLIC_API_BASE_URL configuration: "${base}"`);
  }
  return stripTrailingSlash(base);
}

export function getKeycloakIssuer(): string {
  const configured = process.env.EXPO_PUBLIC_KEYCLOAK_ISSUER?.trim();
  const issuer = configured && configured.length > 0 ? configured : defaultKeycloakIssuer();
  if (!/^https?:\/\//i.test(issuer)) {
    throw new Error(`Invalid EXPO_PUBLIC_KEYCLOAK_ISSUER configuration: "${issuer}"`);
  }
  return stripTrailingSlash(issuer);
}

export function getKeycloakClientId(): string {
  const configured = process.env.EXPO_PUBLIC_KEYCLOAK_CLIENT_ID?.trim();
  return configured && configured.length > 0 ? configured : 'evora-mobile';
}
