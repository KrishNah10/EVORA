import { decodeJwtClaims } from './jwtClaims';
import {
  defaultOidcAdapter,
  RefreshGrantRejectedError,
  type OidcProviderAdapter,
} from './oidcClient';
import { expoSecureTokenStorage, type SecureTokenStorage } from './secureStorage';
import type { AuthSession, AuthStatus, TokenExchangeResult } from './types';

export interface AuthStateSnapshot {
  status: AuthStatus;
  session: AuthSession | null;
  errorMessage: string | null;
}

export interface SignInOutcome {
  previousSub: string | null;
  session: AuthSession;
  switchedUser: boolean;
}

const EXPIRY_SAFETY_MARGIN_MS = 30_000;

export class AuthManager {
  private readonly storage: SecureTokenStorage;
  private readonly oidc: OidcProviderAdapter;
  private state: AuthStateSnapshot = {
    status: 'initializing',
    session: null,
    errorMessage: null,
  };
  private listeners = new Set<(state: AuthStateSnapshot) => void>();
  private inFlightRefresh: Promise<string | null> | null = null;
  private onBeforeSignOutOrSwitch?: (
    action: 'sign_out' | 'account_deleted' | 'switch_user',
    previousSub: string | null,
    nextSub: string | null,
  ) => Promise<void>;

  constructor(
    storage: SecureTokenStorage = expoSecureTokenStorage,
    oidc: OidcProviderAdapter = defaultOidcAdapter,
  ) {
    this.storage = storage;
    this.oidc = oidc;
  }

  setLifecycleHandler(
    handler: (
      action: 'sign_out' | 'account_deleted' | 'switch_user',
      previousSub: string | null,
      nextSub: string | null,
    ) => Promise<void>,
  ): void {
    this.onBeforeSignOutOrSwitch = handler;
  }

  getSnapshot(): AuthStateSnapshot {
    return this.state;
  }

  subscribe(listener: (state: AuthStateSnapshot) => void): () => void {
    this.listeners.add(listener);
    return () => {
      this.listeners.delete(listener);
    };
  }

  private emit(next: AuthStateSnapshot): void {
    this.state = next;
    for (const listener of this.listeners) {
      listener(next);
    }
  }

  private buildSession(res: TokenExchangeResult, fallbackEmail?: string | null): AuthSession {
    const claims = decodeJwtClaims(res.accessToken);
    const now = Date.now();
    const expiresAtEpochMs =
      claims.exp !== null
        ? claims.exp * 1000
        : now + Math.max(30, res.expiresInSeconds) * 1000;
    return {
      sub: claims.sub,
      email: claims.email ?? fallbackEmail ?? null,
      name: claims.name,
      accessToken: res.accessToken,
      refreshToken: res.refreshToken,
      idToken: res.idToken,
      expiresAtEpochMs,
    };
  }

  async initialize(): Promise<AuthStateSnapshot> {
    const stored = await this.storage.readSession();
    if (!stored) {
      const next: AuthStateSnapshot = {
        status: 'anonymous',
        session: null,
        errorMessage: null,
      };
      this.emit(next);
      return next;
    }

    const next: AuthStateSnapshot = {
      status: 'authenticated',
      session: stored,
      errorMessage: null,
    };
    this.emit(next);
    return next;
  }

  async signIn(options?: { prompt?: 'login'; loginHint?: string }): Promise<SignInOutcome> {
    const previousSub = this.state.session?.sub ?? null;
    const tokens = await this.oidc.signInWithPkce(options);
    const session = this.buildSession(tokens);
    const switchedUser = previousSub !== null && previousSub !== session.sub;

    if (switchedUser && this.onBeforeSignOutOrSwitch) {
      await this.onBeforeSignOutOrSwitch('switch_user', previousSub, session.sub);
    }

    await this.storage.writeSession(session);
    this.emit({
      status: 'authenticated',
      session,
      errorMessage: null,
    });

    return {
      previousSub,
      session,
      switchedUser,
    };
  }

  /**
   * Used by Stage 9 automated instrumentation or token-pair injection where PKCE browser UI is mocked/pre-completed.
   */
  async applyTokenExchangeResult(tokens: TokenExchangeResult): Promise<SignInOutcome> {
    const previousSub = this.state.session?.sub ?? null;
    const session = this.buildSession(tokens);
    const switchedUser = previousSub !== null && previousSub !== session.sub;
    if (switchedUser && this.onBeforeSignOutOrSwitch) {
      await this.onBeforeSignOutOrSwitch('switch_user', previousSub, session.sub);
    }
    await this.storage.writeSession(session);
    this.emit({
      status: 'authenticated',
      session,
      errorMessage: null,
    });
    return { previousSub, session, switchedUser };
  }

  async getValidAccessToken(): Promise<string | null> {
    const session = this.state.session;
    if (!session) return null;

    if (Date.now() + EXPIRY_SAFETY_MARGIN_MS < session.expiresAtEpochMs) {
      return session.accessToken;
    }
    return this.refreshAccessToken();
  }

  /**
   * Single-flight token refresh mutex: concurrent 401/expired callers share one network request.
   */
  async refreshAccessToken(): Promise<string | null> {
    if (this.inFlightRefresh) {
      return this.inFlightRefresh;
    }

    const session = this.state.session;
    if (!session?.refreshToken) {
      this.emit({
        status: 'reauth_required',
        session,
        errorMessage: 'Session expired. Please sign in again to continue cloud sync.',
      });
      return null;
    }

    this.inFlightRefresh = (async () => {
      try {
        const refreshedTokens = await this.oidc.refreshTokens(session.refreshToken!);
        const nextSession = this.buildSession(refreshedTokens, session.email);
        await this.storage.writeSession(nextSession);
        this.emit({
          status: 'authenticated',
          session: nextSession,
          errorMessage: null,
        });
        return nextSession.accessToken;
      } catch (err) {
        if (err instanceof RefreshGrantRejectedError) {
          this.emit({
            status: 'reauth_required',
            session,
            errorMessage: 'Session refresh expired. Sign in again to resume cloud sync.',
          });
          return null;
        }
        // Transient network error keeps authenticated state & allows retry later
        return null;
      } finally {
        this.inFlightRefresh = null;
      }
    })();

    return this.inFlightRefresh;
  }

  markAccountDeletedPendingIdentity(): void {
    this.emit({
      status: 'account_deleted_pending_identity',
      session: this.state.session,
      errorMessage:
        'Your EVORA cloud data was erased. Complete identity removal in Keycloak.',
    });
  }

  async completeKeycloakAccountDeletion(): Promise<{ refreshRejected: boolean }> {
    const email = this.state.session?.email ?? null;
    const previousSub = this.state.session?.sub ?? null;
    const oldRefreshToken = this.state.session?.refreshToken ?? null;

    await this.oidc.launchDeleteAccountAction(email);

    let refreshRejected = false;
    if (oldRefreshToken) {
      try {
        await this.oidc.refreshTokens(oldRefreshToken);
      } catch {
        refreshRejected = true;
      }
    } else {
      refreshRejected = true;
    }

    if (this.onBeforeSignOutOrSwitch) {
      await this.onBeforeSignOutOrSwitch('account_deleted', previousSub, null);
    }
    await this.storage.clearSession();
    this.emit({
      status: 'anonymous',
      session: null,
      errorMessage: null,
    });
    return { refreshRejected };
  }

  async signOut(): Promise<void> {
    const previousSub = this.state.session?.sub ?? null;
    const idToken = this.state.session?.idToken ?? null;

    if (this.onBeforeSignOutOrSwitch) {
      await this.onBeforeSignOutOrSwitch('sign_out', previousSub, null);
    }
    await this.storage.clearSession();
    await this.oidc.endSession(idToken);
    this.emit({
      status: 'anonymous',
      session: null,
      errorMessage: null,
    });
  }
}

export const authManager = new AuthManager();
