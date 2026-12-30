import Dexie, { type Table } from 'dexie';

export interface KvEntry {
  key: string;
  value: unknown;
}

export interface OutboxEntry {
  id?: number;
  opType: string;
  payload: unknown;
  createdAt: number;
}

class GoalFlowOfflineDb extends Dexie {
  kv!: Table<KvEntry, string>;
  outbox!: Table<OutboxEntry, number>;

  constructor() {
    super('goalflow_offline_db');
    this.version(1).stores({
      kv: 'key',
      outbox: '++id, opType, createdAt',
    });
  }
}

export const offlineDb = new GoalFlowOfflineDb();

export async function kvGet<T>(key: string): Promise<T | null> {
  try {
    const row = await offlineDb.kv.get(key);
    return row ? (row.value as T) : null;
  } catch {
    return null;
  }
}

export async function kvSet(key: string, value: unknown): Promise<void> {
  try {
    await offlineDb.kv.put({ key, value });
  } catch {
    // Ignore storage quota/private-mode errors gracefully
  }
}

export async function kvDelete(key: string): Promise<void> {
  try {
    await offlineDb.kv.delete(key);
  } catch {
    // ignore
  }
}

export async function enqueueOutbox(opType: string, payload: unknown): Promise<void> {
  try {
    await offlineDb.outbox.add({ opType, payload, createdAt: Date.now() });
  } catch {
    // ignore
  }
}

export async function listOutbox(): Promise<OutboxEntry[]> {
  try {
    return await offlineDb.outbox.orderBy('id').toArray();
  } catch {
    return [];
  }
}

export async function removeOutbox(id: number): Promise<void> {
  try {
    await offlineDb.outbox.delete(id);
  } catch {
    // ignore
  }
}

export async function clearAllOfflineData(): Promise<void> {
  try {
    await offlineDb.kv.clear();
    await offlineDb.outbox.clear();
  } catch {
    // ignore
  }
}
