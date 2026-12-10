/**
 * F5-02 regression: the ID token must never appear in a request URL during logout. On Android, rejected
 * cookies make the WebView CookieManager log the full request URL, so a token in the query string leaks.
 */
jest.mock('expo-auth-session', () => ({
  AuthRequest: jest.fn(),
  CodeChallengeMethod: { S256: 'S256' },
  exchangeCodeAsync: jest.fn(),
  refreshAsync: jest.fn(),
  makeRedirectUri: jest.fn(() => 'evora://oauth/callback'),
  resolveDiscoveryAsync: jest.fn(async () => ({
    authorizationEndpoint: 'http://localhost:8081/realms/evora/protocol/openid-connect/auth',
    tokenEndpoint: 'http://localhost:8081/realms/evora/protocol/openid-connect/token',
    endSessionEndpoint: 'http://localhost:8081/realms/evora/protocol/openid-connect/logout',
  })),
}));
jest.mock('expo-web-browser', () => ({
  maybeCompleteAuthSession: jest.fn(),
  openAuthSessionAsync: jest.fn(),
}));

import { KeycloakOidcAdapter } from '../services/auth/oidcClient';

const ID_TOKEN = 'eyJhbGciOiJSUzI1NiJ9.eyJzdWIiOiJ1c2VyLWEifQ.c2lnbmF0dXJl';

describe('KeycloakOidcAdapter.endSession (F5-02)', () => {
  const realFetch = global.fetch;
  let fetchMock: jest.Mock;

  beforeEach(() => {
    fetchMock = jest.fn(async () => ({ ok: true, status: 204 }));
    global.fetch = fetchMock as unknown as typeof fetch;
  });

  afterEach(() => {
    global.fetch = realFetch;
  });

  test('POSTs the ID token in a form body and never puts it in the URL', async () => {
    await new KeycloakOidcAdapter().endSession(ID_TOKEN);

    expect(fetchMock).toHaveBeenCalledTimes(1);
    const [url, init] = fetchMock.mock.calls[0] as [string, RequestInit];
    expect(url).toBe('http://localhost:8081/realms/evora/protocol/openid-connect/logout');
    expect(url).not.toContain(ID_TOKEN);
    expect(url).not.toContain('id_token_hint');
    expect(init.method).toBe('POST');
    expect(init.headers).toEqual({ 'Content-Type': 'application/x-www-form-urlencoded' });

    const form = new URLSearchParams(String(init.body));
    expect(form.get('id_token_hint')).toBe(ID_TOKEN);
    expect(form.get('client_id')).toBe('evora-mobile');
    expect(form.get('post_logout_redirect_uri')).toBe('evora://oauth/callback');
  });

  test('does nothing without an ID token', async () => {
    await new KeycloakOidcAdapter().endSession(null);
    expect(fetchMock).not.toHaveBeenCalled();
  });

  test('a network failure does not throw (local sign-out must still complete)', async () => {
    fetchMock.mockRejectedValueOnce(new Error('offline'));
    await expect(new KeycloakOidcAdapter().endSession(ID_TOKEN)).resolves.toBeUndefined();
  });
});
