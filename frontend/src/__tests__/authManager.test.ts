import { AuthManager } from '../services/auth/authManager';
import { RefreshGrantRejectedError, type OidcProviderAdapter } from '../services/auth/oidcClient';
import type { SecureTokenStorage } from '../services/auth/secureStorage';
import type { AuthSession } from '../services/auth/types';

function makeJwt(sub: string, email: string, expSecondsFromNow: number): string {
  const header = Buffer.from(JSON.stringify({ alg: 'RS256', typ: 'JWT' })).toString('base64url');
  const payload = Buffer.from(
    JSON.stringify({
      sub,
      email,
      name: 'Driver Test',
      exp: Math.floor(Date.now() / 1000) + expSecondsFromNow,
      aud: ['evora-api'],
    }),
  ).toString('base64url');
  return `${header}.${payload}.sig`;
}

function makeMemoryStorage(): SecureTokenStorage & { current: AuthSession | null } {
  const box: SecureTokenStorage & { current: AuthSession | null } = {
    current: null,
    async readSession() {
      return box.current;
    },
    async writeSession(s) {
      box.current = s;
    },
    async clearSession() {
      box.current = null;
    },
  };
  return box;
}

describe('AuthManager & PKCE Single-Flight Refresh', () => {
  test('signs in via PKCE, persists to secure storage, and enforces single-flight refresh mutex', async () => {
    const storage = makeMemoryStorage();
    const expiredJwt = makeJwt('user-a', 'driver-a@evora.test', -60);
    const freshJwt = makeJwt('user-a', 'driver-a@evora.test', 300);

    const oidc: OidcProviderAdapter = {
      signInWithPkce: jest.fn(async () => ({
        accessToken: expiredJwt,
        refreshToken: 'refresh-1',
        idToken: 'id-1',
        expiresInSeconds: 300,
      })),
      refreshTokens: jest.fn(async () => {
        await new Promise((r) => setTimeout(r, 20));
        return {
          accessToken: freshJwt,
          refreshToken: 'refresh-2',
          idToken: 'id-2',
          expiresInSeconds: 300,
        };
      }),
      launchDeleteAccountAction: jest.fn(async () => ({ dismissedOrReturned: true })),
      endSession: jest.fn(async () => {}),
    };

    const manager = new AuthManager(storage, oidc);
    await manager.initialize();
    expect(manager.getSnapshot().status).toBe('anonymous');

    const outcome = await manager.signIn();
    expect(outcome.session.sub).toBe('user-a');
    expect(storage.current?.accessToken).toBe(expiredJwt);

    // Fire 5 concurrent token requests on an already-expired token -> must only refresh ONCE
    const results = await Promise.all([
      manager.getValidAccessToken(),
      manager.getValidAccessToken(),
      manager.getValidAccessToken(),
      manager.getValidAccessToken(),
      manager.getValidAccessToken(),
    ]);

    expect(oidc.refreshTokens).toHaveBeenCalledTimes(1);
    expect(results.every((t) => t === freshJwt)).toBe(true);
    expect(storage.current?.refreshToken).toBe('refresh-2');
  });

  test('transitions to reauth_required on rejected refresh without wiping storage or offline data', async () => {
    const storage = makeMemoryStorage();
    const expiredJwt = makeJwt('user-a', 'driver-a@evora.test', -10);
    storage.current = {
      sub: 'user-a',
      email: 'driver-a@evora.test',
      name: 'Driver A',
      accessToken: expiredJwt,
      refreshToken: 'revoked-refresh',
      idToken: null,
      expiresAtEpochMs: Date.now() - 10_000,
    };

    const oidc: OidcProviderAdapter = {
      signInWithPkce: jest.fn(),
      refreshTokens: jest.fn(async () => {
        throw new RefreshGrantRejectedError('invalid_grant');
      }),
      launchDeleteAccountAction: jest.fn(async () => ({ dismissedOrReturned: true })),
      endSession: jest.fn(async () => {}),
    };

    const lifecycleSpy = jest.fn(async () => {});
    const manager = new AuthManager(storage, oidc);
    manager.setLifecycleHandler(lifecycleSpy);
    await manager.initialize();

    const token = await manager.getValidAccessToken();
    expect(token).toBeNull();
    expect(manager.getSnapshot().status).toBe('reauth_required');
    // Crucial: local session/data is NOT wiped by failed refresh
    expect(lifecycleSpy).not.toHaveBeenCalled();
  });

  test('invokes switch_user handler when signing in with a different sub, and wipes on signOut', async () => {
    const storage = makeMemoryStorage();
    const events: string[] = [];
    const oidc: OidcProviderAdapter = {
      signInWithPkce: jest
        .fn()
        .mockResolvedValueOnce({
          accessToken: makeJwt('user-a', 'a@evora.test', 300),
          refreshToken: 'r-a',
          idToken: 'id-a',
          expiresInSeconds: 300,
        })
        .mockResolvedValueOnce({
          accessToken: makeJwt('user-b', 'b@evora.test', 300),
          refreshToken: 'r-b',
          idToken: 'id-b',
          expiresInSeconds: 300,
        }),
      refreshTokens: jest.fn(),
      launchDeleteAccountAction: jest.fn(async () => ({ dismissedOrReturned: true })),
      endSession: jest.fn(async () => {}),
    };

    const manager = new AuthManager(storage, oidc);
    manager.setLifecycleHandler(async (action, prev, next) => {
      events.push(`${action}:${prev}->${next}`);
    });
    await manager.initialize();

    await manager.signIn();
    await manager.signIn();
    await manager.signOut();

    expect(events).toEqual(['switch_user:user-a->user-b', 'sign_out:user-b->null']);
    expect(storage.current).toBeNull();
    expect(manager.getSnapshot().status).toBe('anonymous');
  });
});
