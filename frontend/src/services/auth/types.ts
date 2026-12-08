export interface AuthSession {
  sub: string;
  email: string | null;
  name: string | null;
  accessToken: string;
  refreshToken: string | null;
  idToken: string | null;
  expiresAtEpochMs: number;
}

export type AuthStatus =
  | 'initializing'
  | 'anonymous'
  | 'authenticated'
  | 'reauth_required'
  | 'account_deleted_pending_identity';

export interface DecodedJwtClaims {
  sub: string;
  email: string | null;
  name: string | null;
  exp: number | null;
  aud: string | string[] | null;
  iss: string | null;
}

export interface TokenExchangeResult {
  accessToken: string;
  refreshToken: string | null;
  idToken: string | null;
  expiresInSeconds: number;
}
