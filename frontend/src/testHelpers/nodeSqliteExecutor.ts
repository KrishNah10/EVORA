import { DatabaseSync, type SQLInputValue } from 'node:sqlite';
import type { DatabaseExecutor, SqlBindValue, SqlRunResult } from '../data/local/types';

/**
 * Test-only DatabaseExecutor backed by Node 22 built-in SQLite (`node:sqlite`)
 * so Jest tests execute real SQL DDL, foreign keys, transactions, and queries.
 * Device Android verification separately executes against real native `expo-sqlite`.
 */
export function createNodeSqliteExecutor(filename: string = ':memory:'): DatabaseExecutor {
  const db = new DatabaseSync(filename);

  const executor: DatabaseExecutor = {
    async execAsync(sql: string): Promise<void> {
      db.exec(sql);
    },
    async runAsync(sql: string, params: SqlBindValue[] = []): Promise<SqlRunResult> {
      const stmt = db.prepare(sql);
      const safeParams = params.map((p) => (p === undefined ? null : p));
      const res = stmt.run(...(safeParams as SQLInputValue[]));
      return {
        changes: Number(res.changes),
        lastInsertRowId: Number(res.lastInsertRowid),
      };
    },
    async getFirstAsync<T>(sql: string, params: SqlBindValue[] = []): Promise<T | null> {
      const stmt = db.prepare(sql);
      const safeParams = params.map((p) => (p === undefined ? null : p));
      const row = stmt.get(...(safeParams as SQLInputValue[]));
      return (row as T | undefined) ?? null;
    },
    async getAllAsync<T>(sql: string, params: SqlBindValue[] = []): Promise<T[]> {
      const stmt = db.prepare(sql);
      const safeParams = params.map((p) => (p === undefined ? null : p));
      return stmt.all(...(safeParams as SQLInputValue[])) as T[];
    },
    async withExclusiveTransactionAsync<T>(
      fn: (txn: DatabaseExecutor) => Promise<T>,
    ): Promise<T> {
      db.exec('BEGIN IMMEDIATE;');
      try {
        const result = await fn(executor);
        db.exec('COMMIT;');
        return result;
      } catch (err) {
        db.exec('ROLLBACK;');
        throw err;
      }
    },
    async closeAsync(): Promise<void> {
      db.close();
    },
  };

  return executor;
}
