import { createContext, useContext, useEffect, useState, type ReactNode } from 'react';
import { StyleSheet, View } from 'react-native';
import { EmptyState, LoadingState } from '../../components/feedback';
import { colors, layout } from '../../theme';
import { openEvoraDatabase } from './db';
import type { DatabaseExecutor } from './types';

interface DatabaseContextValue {
  db: DatabaseExecutor;
}

const DatabaseContext = createContext<DatabaseContextValue | null>(null);

export function DatabaseProvider({ children }: { children: ReactNode }) {
  const [db, setDb] = useState<DatabaseExecutor | null>(null);
  const [error, setError] = useState<string | null>(null);
  const [attempt, setAttempt] = useState(0);

  useEffect(() => {
    let mounted = true;
    let opened: DatabaseExecutor | null = null;

    openEvoraDatabase()
      .then((instance) => {
        opened = instance;
        if (mounted) {
          setDb(instance);
          setError(null);
        }
      })
      .catch((err) => {
        if (mounted) {
          setError(err instanceof Error ? err.message : 'Failed to initialize offline database');
        }
      });

    return () => {
      mounted = false;
      if (opened) {
        void opened.closeAsync();
      }
    };
  }, [attempt]);

  if (error) {
    return (
      <View style={styles.container}>
        <EmptyState
          title="Offline Database Error"
          description={error}
          actionLabel="Retry Database Init"
          onAction={() => setAttempt((n) => n + 1)}
        />
      </View>
    );
  }

  if (!db) {
    return (
      <View style={styles.container}>
        <LoadingState message="Initializing offline SQLite store..." />
      </View>
    );
  }

  return <DatabaseContext.Provider value={{ db }}>{children}</DatabaseContext.Provider>;
}

export function useEvoraDb(): DatabaseExecutor {
  const ctx = useContext(DatabaseContext);
  if (!ctx) {
    throw new Error('useEvoraDb must be used inside DatabaseProvider');
  }
  return ctx.db;
}

const styles = StyleSheet.create({
  container: {
    flex: 1,
    backgroundColor: colors.background.background,
    justifyContent: 'center',
    padding: layout.screenHorizontalPadding,
  },
});
