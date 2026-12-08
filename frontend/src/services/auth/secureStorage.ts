import * as SecureStore from 'expo-secure-store';
import type { AuthSession } from './types';

const SESSION_STORAGE_KEY = 'evora.auth.session.v1';

export interface SecureTokenStorage {
  readSession(): Promise<AuthSession | null>;
  writeSession(session: AuthSession): Promise<void>;
  clearSession(): Promise<void>;
}

export const expoSecureTokenStorage: SecureTokenStorage = {
  async readSession(): Promise<AuthSession | null> {
    const raw = await SecureStore.getItemAsync(SESSION_STORAGE_KEY);
    if (!raw) return null;
    try {
      const parsed = JSON.parse(raw) as Partial<AuthSession>;
      if (
        typeof parsed.sub !== 'string' ||
        typeof parsed.accessToken !== 'string' ||
        typeof parsed.expiresAtEpochMs !== 'number'
      ) {
        return null;
      }
      return {
        sub: parsed.sub,
        email: typeof parsed.email === 'string' ? parsed.email : null,
        name: typeof parsed.name === 'string' ? parsed.name : null,
        accessToken: parsed.accessToken,
        refreshToken: typeof parsed.refreshToken === 'string' ? parsed.refreshToken : null,
        idToken: typeof parsed.idToken === 'string' ? parsed.idToken : null,
        expiresAtEpochMs: parsed.expiresAtEpochMs,
      };
    } catch {
      return null;
    }
  },

  async writeSession(session: AuthSession): Promise<void> {
    await SecureStore.setItemAsync(SESSION_STORAGE_KEY, JSON.stringify(session));
  },

  async clearSession(): Promise<void> {
    await SecureStore.deleteItemAsync(SESSION_STORAGE_KEY);
  },
};
