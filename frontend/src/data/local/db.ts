import * as SQLite from 'expo-sqlite';
import { SCHEMA_VERSION_1, V1_INITIAL_SQL } from './migrations/v1_initial';
import type { DatabaseExecutor, SqlBindValue, SqlRunResult } from './types';

export const EVORA_DB_NAME = 'evora_offline_v1.db';

function wrapExpoDb(
  target: Pick<
    SQLite.SQLiteDatabase,
    'execAsync' | 'runAsync' | 'getFirstAsync' | 'getAllAsync'
  > & {
    withExclusiveTransactionAsync?: SQLite.SQLiteDatabase['withExclusiveTransactionAsync'];
    closeAsync?: SQLite.SQLiteDatabase['closeAsync'];
  },
): DatabaseExecutor {
  return {
    execAsync: (sql: string) => target.execAsync(sql),
    runAsync: async (sql: string, params: SqlBindValue[] = []): Promise<SqlRunResult> => {
      const res = await target.runAsync(sql, params);
      return {
        changes: res.changes,
        lastInsertRowId: res.lastInsertRowId,
      };
    },
    getFirstAsync: <T>(sql: string, params: SqlBindValue[] = []): Promise<T | null> =>
      target.getFirstAsync<T>(sql, params),
    getAllAsync: <T>(sql: string, params: SqlBindValue[] = []): Promise<T[]> =>
      target.getAllAsync<T>(sql, params),
    withExclusiveTransactionAsync: async <T>(
      fn: (txn: DatabaseExecutor) => Promise<T>,
    ): Promise<T> => {
      if (!target.withExclusiveTransactionAsync) {
        return fn(wrapExpoDb(target));
      }
      let result!: T;
      await target.withExclusiveTransactionAsync(async (txn) => {
        result = await fn(wrapExpoDb(txn));
      });
      return result;
    },
    closeAsync: async () => {
      if (target.closeAsync) {
        await target.closeAsync();
      }
    },
  };
}

export async function initializeAndMigrateDatabase(db: DatabaseExecutor): Promise<number> {
  // PRAGMA statements must execute before opening transactional schema migration on WAL
  await db.execAsync('PRAGMA foreign_keys = ON;');
  await db.execAsync('PRAGMA journal_mode = WAL;');
  await db.execAsync('PRAGMA busy_timeout = 5000;');

  const row = await db.getFirstAsync<{ user_version: number }>('PRAGMA user_version;');
  const currentVersion = row?.user_version ?? 0;

  if (currentVersion < SCHEMA_VERSION_1) {
    await db.withExclusiveTransactionAsync(async (txn) => {
      const checkRow = await txn.getFirstAsync<{ user_version: number }>('PRAGMA user_version;');
      const v = checkRow?.user_version ?? 0;
      if (v < SCHEMA_VERSION_1) {
        await txn.execAsync(V1_INITIAL_SQL);
        await txn.execAsync(`PRAGMA user_version = ${SCHEMA_VERSION_1};`);
      }
    });
  }

  // Re-verify foreign keys are enabled after migration
  await db.execAsync('PRAGMA foreign_keys = ON;');
  const finalRow = await db.getFirstAsync<{ user_version: number }>('PRAGMA user_version;');
  return finalRow?.user_version ?? SCHEMA_VERSION_1;
}

/**
 * Single Phase 4 adapter boundary opening plain `expo-sqlite` in app sandbox.
 * Designed per docs/SQLITE_ENCRYPTION_RESEARCH.md so Phase 6 can enable SQLCipher cleanly behind this function.
 */
export async function openEvoraDatabase(): Promise<DatabaseExecutor> {
  const nativeDb = await SQLite.openDatabaseAsync(EVORA_DB_NAME);
  const executor = wrapExpoDb(nativeDb);
  await initializeAndMigrateDatabase(executor);
  return executor;
}
