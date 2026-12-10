import {
  AuthRequest,
  CodeChallengeMethod,
  exchangeCodeAsync,
  makeRedirectUri,
  refreshAsync,
  resolveDiscoveryAsync,
  type DiscoveryDocument,
} from 'expo-auth-session';
import * as WebBrowser from 'expo-web-browser';
import { APP_CONSTANTS, getKeycloakClientId, getKeycloakIssuer } from '../api/config';
import type { TokenExchangeResult } from './types';

WebBrowser.maybeCompleteAuthSession();

export interface OidcProviderAdapter {
  signInWithPkce(options?: { loginHint?: string; prompt?: 'login' }): Promise<TokenExchangeResult>;
  refreshTokens(refreshToken: string): Promise<TokenExchangeResult>;
  launchDeleteAccountAction(loginHint?: string | null): Promise<{ dismissedOrReturned: boolean }>;
  endSession(idToken: string | null): Promise<void>;
}

export function getCanonicalRedirectUri(): string {
  return makeRedirectUri({
    scheme: APP_CONSTANTS.scheme,
    path: 'oauth/callback',
    native: APP_CONSTANTS.oauthRedirectUri,
  });
}

export class RefreshGrantRejectedError extends Error {
  constructor(message: string) {
    super(message);
    this.name = 'RefreshGrantRejectedError';
  }
}

export class KeycloakOidcAdapter implements OidcProviderAdapter {
  private cachedDiscovery: DiscoveryDocument | null = null;

  async getDiscovery(): Promise<DiscoveryDocument> {
    if (this.cachedDiscovery) {
      return this.cachedDiscovery;
    }
    const discovery = await resolveDiscoveryAsync(getKeycloakIssuer());
    this.cachedDiscovery = discovery;
    return discovery;
  }

  async signInWithPkce(options?: {
    loginHint?: string;
    prompt?: 'login';
  }): Promise<TokenExchangeResult> {
    const discovery = await this.getDiscovery();
    const clientId = getKeycloakClientId();
    const redirectUri = getCanonicalRedirectUri();

    const extraParams: Record<string, string> = {};
    if (options?.loginHint) extraParams.login_hint = options.loginHint;
    if (options?.prompt) extraParams.prompt = options.prompt;

    const request = new AuthRequest({
      clientId,
      redirectUri,
      scopes: ['openid', 'profile', 'email'],
      usePKCE: true,
      codeChallengeMethod: CodeChallengeMethod.S256,
      extraParams,
    });

    const result = await request.promptAsync(discovery);
    if (result.type === 'cancel' || result.type === 'dismiss') {
      throw new Error('Sign-in was cancelled.');
    }
    if (result.type === 'error' || !('params' in result) || !result.params.code) {
      const desc =
        result.type === 'error'
          ? result.error?.description || result.params.error_description || 'Authentication error'
          : 'Authorization code was not returned.';
      throw new Error(desc);
    }
    if (!request.codeVerifier) {
      throw new Error('PKCE code_verifier was not initialized.');
    }

    const tokenRes = await exchangeCodeAsync(
      {
        clientId,
        code: result.params.code,
        redirectUri,
        extraParams: {
          code_verifier: request.codeVerifier,
        },
      },
      discovery,
    );

    return {
      accessToken: tokenRes.accessToken,
      refreshToken: tokenRes.refreshToken ?? null,
      idToken: tokenRes.idToken ?? null,
      expiresInSeconds: tokenRes.expiresIn ?? 300,
    };
  }

  async refreshTokens(refreshToken: string): Promise<TokenExchangeResult> {
    const discovery = await this.getDiscovery();
    const clientId = getKeycloakClientId();
    try {
      const tokenRes = await refreshAsync(
        {
          clientId,
          refreshToken,
        },
        discovery,
      );
      return {
        accessToken: tokenRes.accessToken,
        refreshToken: tokenRes.refreshToken ?? refreshToken,
        idToken: tokenRes.idToken ?? null,
        expiresInSeconds: tokenRes.expiresIn ?? 300,
      };
    } catch (err) {
      const msg = err instanceof Error ? err.message : 'Refresh failed';
      if (/invalid_grant|expired|inactive|400|401/i.test(msg)) {
        throw new RefreshGrantRejectedError(msg);
      }
      throw err;
    }
  }

  async launchDeleteAccountAction(loginHint?: string | null): Promise<{ dismissedOrReturned: boolean }> {
    const discovery = await this.getDiscovery();
    const clientId = getKeycloakClientId();
    const redirectUri = getCanonicalRedirectUri();

    const extraParams: Record<string, string> = {
      kc_action: 'delete_account',
    };
    if (loginHint) extraParams.login_hint = loginHint;

    const request = new AuthRequest({
      clientId,
      redirectUri,
      scopes: ['openid'],
      usePKCE: true,
      codeChallengeMethod: CodeChallengeMethod.S256,
      extraParams,
    });

    const url = await request.makeAuthUrlAsync(discovery);
    await WebBrowser.openAuthSessionAsync(url, redirectUri);
    // Per docs/ACCOUNT_DELETION.md: Keycloak 26.8.2 shows sign-in page instead of redirecting back;
    // user closing the browser or returning signals deletion flow completion.
    return { dismissedOrReturned: true };
  }

  /**
   * RP-initiated logout (OpenID Connect RP-Initiated Logout 1.0). The ID token travels in a form-encoded
   * POST body, never in the URL: on Android, React Native's cookie handling goes through the WebView
   * CookieManager, which writes the full request URL to logcat when it rejects a cookie, and that leaked
   * the ID token (Phase 4 finding, F5-02).
   */
  async endSession(idToken: string | null): Promise<void> {
    if (!idToken) return;
    try {
      const discovery = await this.getDiscovery();
      if (!discovery.endSessionEndpoint) return;
      const body = new URLSearchParams({
        id_token_hint: idToken,
        client_id: getKeycloakClientId(),
        post_logout_redirect_uri: getCanonicalRedirectUri(),
      });
      await fetch(discovery.endSessionEndpoint, {
        method: 'POST',
        headers: { 'Content-Type': 'application/x-www-form-urlencoded' },
        body: body.toString(),
      });
    } catch {
      // Best-effort remote session end; local token/data wipe proceeds regardless
    }
  }
}

export const defaultOidcAdapter = new KeycloakOidcAdapter();
