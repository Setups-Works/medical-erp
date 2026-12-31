import type { FieldCustomerSheet, FieldDay, FieldItem, FieldItemName, FieldMe, FieldVisitRequest } from "@marunthagam/api-client";
import { isPractising } from "@/stores/practice";

/**
 * What the phone keeps (MOB-02), in IndexedDB. The day (customers, credit, prices) is a copy that expires and goes on sign-out.
 * Visits not sent yet are the only copy there is: they stay until the API has them or the salesman removes them.
 */
export type SavedDay = { userId: string; savedAt: string; me: FieldMe; day: FieldDay; sheets: Record<string, FieldCustomerSheet>; names: FieldItemName[] };

/** `changes` in the problem FIELD_RATE_CHANGED; the OpenAPI file has no schemas for problem extensions. */
export type FieldPriceChange = { itemId: string; name: string; seenNetRate: string; netRate: string; seenFreeScheme?: string | null; freeScheme?: string | null };

export type VisitLine = { item: FieldItem; qty: string };
/** `problem`: the API refused it, so a person has to look. Without one it is only waiting for a connection. */
export type WaitingVisit = {
  userId: string;
  request: FieldVisitRequest;
  customerName: string;
  /** Empty for a visit without an order. */
  lines: VisitLine[];
  estimate?: string;
  problem?: { code: string; message: string; changes?: FieldPriceChange[] };
};

/** Visits waiting to be sent are real orders: the practice company (AUT-12) never sees or sends them. */
const dbName = () => (isPractising() ? "meno-field-practice" : "meno-field");
const DAY = "day";
const VISITS = "visits";

function open(): Promise<IDBDatabase> {
  return new Promise((resolve, reject) => {
    const r = indexedDB.open(dbName(), 1);
    r.onupgradeneeded = () => {
      r.result.createObjectStore(DAY);
      r.result.createObjectStore(VISITS);
    };
    r.onsuccess = () => resolve(r.result);
    r.onerror = () => reject(r.error ?? new Error("IndexedDB"));
  });
}

/** Resolves when the transaction is complete, so "saved" means it is on the disk. */
async function run<T>(store: string, mode: IDBTransactionMode, work: (s: IDBObjectStore) => IDBRequest<T>): Promise<T> {
  const db = await open();
  try {
    return await new Promise<T>((resolve, reject) => {
      const tx = db.transaction(store, mode);
      const r = work(tx.objectStore(store));
      tx.oncomplete = () => resolve(r.result);
      tx.onerror = tx.onabort = () => reject(tx.error ?? new Error("IndexedDB"));
    });
  } finally {
    db.close();
  }
}

export const isFresh = (d: SavedDay, now = Date.now()) => now - Date.parse(d.savedAt) < (d.me.offlineHours ?? 0) * 3_600_000;

/** The saved day while it may still be used; an expired one is deleted. `userId` undefined: nobody is signed in, use whoever saved it. */
export async function readDay(userId?: string): Promise<SavedDay | null> {
  const d = await run<SavedDay | undefined>(DAY, "readonly", (s) => s.get(DAY));
  if (!d || (userId && d.userId !== userId)) return null;
  if (isFresh(d)) return d;
  await clearDay();
  return null;
}

export const saveDay = (d: SavedDay) => run(DAY, "readwrite", (s) => s.put(d, DAY)).then(() => undefined);

/** Never fails: sign-out must go on where the browser has no IndexedDB. */
export const clearDay = () => run(DAY, "readwrite", (s) => s.clear()).catch(() => undefined);

export async function waitingVisits(userId: string): Promise<WaitingVisit[]> {
  const all = await run<WaitingVisit[]>(VISITS, "readonly", (s) => s.getAll() as IDBRequest<WaitingVisit[]>);
  return all.filter((v) => v.userId === userId).sort((a, b) => a.request.visitedAt.localeCompare(b.request.visitedAt));
}

export const keepVisit = (v: WaitingVisit) => run(VISITS, "readwrite", (s) => s.put(v, v.request.id)).then(() => undefined);
export const dropVisit = (id: string) => run(VISITS, "readwrite", (s) => s.delete(id)).then(() => undefined);
