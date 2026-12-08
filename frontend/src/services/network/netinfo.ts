import { useEffect, useState } from 'react';
import NetInfo, { type NetInfoState } from '@react-native-community/netinfo';
import { onlineManager } from '@tanstack/react-query';

function isStateOnline(state: NetInfoState): boolean {
  if (state.isConnected === false) return false;
  if (state.isInternetReachable === false) return false;
  return Boolean(state.isConnected ?? true);
}

/**
 * Configures TanStack Query's onlineManager using a single NetInfo subscription.
 * Connectivity state is never duplicated in Zustand.
 */
export function setupOnlineManager(): void {
  onlineManager.setEventListener((setOnline) => {
    return NetInfo.addEventListener((state) => {
      setOnline(isStateOnline(state));
    });
  });
}

export function useNetworkStatus(): { isOnline: boolean; connectionType: string } {
  const [status, setStatus] = useState<{ isOnline: boolean; connectionType: string }>({
    isOnline: true,
    connectionType: 'unknown',
  });

  useEffect(() => {
    let active = true;
    NetInfo.fetch().then((state) => {
      if (!active) return;
      setStatus({
        isOnline: isStateOnline(state),
        connectionType: state.type,
      });
    });
    const sub = NetInfo.addEventListener((state) => {
      if (!active) return;
      setStatus({
        isOnline: isStateOnline(state),
        connectionType: state.type,
      });
    });
    return () => {
      active = false;
      sub();
    };
  }, []);

  return status;
}
