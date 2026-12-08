import { useEffect } from 'react';
import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { Stack } from 'expo-router';
import { StatusBar } from 'expo-status-bar';
import { SafeAreaProvider } from 'react-native-safe-area-context';
import { AppErrorBoundary } from '../components/feedback';
import { DatabaseProvider } from '../data/local';
import { AuthProvider } from '../services/auth';
import { setupOnlineManager } from '../services/network/netinfo';
import { SyncProvider } from '../services/sync';
import { colors } from '../theme';

const queryClient = new QueryClient({
  defaultOptions: {
    queries: {
      networkMode: 'offlineFirst',
      retry: 1,
      staleTime: 30_000,
    },
    mutations: {
      networkMode: 'offlineFirst',
      retry: 0,
    },
  },
});

export default function RootLayout() {
  useEffect(() => {
    setupOnlineManager();
  }, []);

  return (
    <SafeAreaProvider>
      <AppErrorBoundary>
        <DatabaseProvider>
          <AuthProvider>
            <QueryClientProvider client={queryClient}>
              <SyncProvider>
                <StatusBar style="light" />
                <Stack
                  screenOptions={{
                    headerStyle: { backgroundColor: colors.background.background },
                    headerTintColor: colors.text.primary,
                    contentStyle: { backgroundColor: colors.background.background },
                  }}
                >
                  <Stack.Screen name="(tabs)" options={{ headerShown: false }} />
                  <Stack.Screen name="oauth/callback" options={{ headerShown: false }} />
                  <Stack.Screen name="journey/[id]" options={{ title: 'Journey Details' }} />
                  <Stack.Screen name="station/[id]" options={{ title: 'Charging Station' }} />
                </Stack>
              </SyncProvider>
            </QueryClientProvider>
          </AuthProvider>
        </DatabaseProvider>
      </AppErrorBoundary>
    </SafeAreaProvider>
  );
}
