import { createContext, useContext, useEffect, useState, type ReactNode } from 'react';
import { registerAuthTokenBridge } from '../api/client';
import { authManager, type AuthStateSnapshot, type SignInOutcome } from './authManager';

interface AuthContextValue extends AuthStateSnapshot {
  signIn: (options?: { prompt?: 'login'; loginHint?: string }) => Promise<SignInOutcome>;
  signOut: () => Promise<void>;
  completeKeycloakDeletion: () => Promise<{ refreshRejected: boolean }>;
  refreshAccessToken: () => Promise<string | null>;
}

const AuthContext = createContext<AuthContextValue | null>(null);

export function AuthProvider({ children }: { children: ReactNode }) {
  const [state, setState] = useState<AuthStateSnapshot>(authManager.getSnapshot());

  useEffect(() => {
    registerAuthTokenBridge({
      getAccessToken: () => authManager.getValidAccessToken(),
      refreshAccessToken: () => authManager.refreshAccessToken(),
      onAccountDeleted: () => authManager.markAccountDeletedPendingIdentity(),
    });

    const unsub = authManager.subscribe(setState);
    void authManager.initialize();

    return () => {
      unsub();
      registerAuthTokenBridge(null);
    };
  }, []);

  const value: AuthContextValue = {
    ...state,
    signIn: (opts) => authManager.signIn(opts),
    signOut: () => authManager.signOut(),
    completeKeycloakDeletion: () => authManager.completeKeycloakAccountDeletion(),
    refreshAccessToken: () => authManager.refreshAccessToken(),
  };

  return <AuthContext.Provider value={value}>{children}</AuthContext.Provider>;
}

export function useAuth(): AuthContextValue {
  const ctx = useContext(AuthContext);
  if (!ctx) {
    throw new Error('useAuth must be used inside AuthProvider');
  }
  return ctx;
}
