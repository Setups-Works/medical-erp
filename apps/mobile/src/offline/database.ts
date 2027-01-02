import { getRandomBytesAsync } from "expo-crypto";
import { openDatabaseAsync, type SQLiteDatabase } from "expo-sqlite";
import { databaseKey } from "@/api/secureStore";

/**
 * The phone's own database: work not sent yet, and the few saved lists. It is encrypted whole (SQLCipher), with a key only this phone's
 * Keychain or Keystore holds. Expo Go has no SQLCipher; there the same tables live in memory and are gone when the app closes.
 * Nothing is ever written unencrypted.
 */
const SCHEMA = `
  create table if not exists outbox (
    seq integer primary key autoincrement,
    id text not null unique,
    person text not null,
    kind text not null,
    label text not null,
    body text not null,
    made_at text not null,
    attempts integer not null default 0,
    problem text
  );
  create table if not exists copy (
    person text not null,
    branch text not null,
    name text not null,
    saved_at text not null,
    data text not null,
    primary key (person, branch, name)
  );
  pragma user_version = 1;`;

const hex = (bytes: Uint8Array) => Array.from(bytes, (n) => n.toString(16).padStart(2, "0")).join("");
/** SQLITE_CORRUPT and SQLITE_NOTADB. Anything else may pass, so the file is left alone. */
const isDamaged = (e: unknown) => /malformed|not a database/i.test(e instanceof Error ? e.message : "");

export type Saved = {
  db: SQLiteDatabase;
  /** False in Expo Go: kept in memory only. */
  lasting: boolean;
  /** The file from before could not be read, so what waited in it is not here. */
  lost: boolean;
};

async function hasCipher() {
  const probe = await openDatabaseAsync(":memory:", { useNewConnection: true });
  try {
    return !!(await probe.getFirstAsync("pragma cipher_version"));
  } finally {
    await probe.closeAsync();
  }
}

/** A new name with every new key, so a file nobody can read any more is never in the way and never written over. */
async function newFile() {
  const record = { file: `saved-${hex(await getRandomBytesAsync(6))}.db`, key: hex(await getRandomBytesAsync(32)) };
  await databaseKey.write(JSON.stringify(record));
  return record;
}

async function connect({ file, key }: { file: string; key: string }) {
  const db = await openDatabaseAsync(file, { useNewConnection: true });
  try {
    // First of all statements. FULL: what the app calls kept is on the disk, also when the battery dies.
    await db.execAsync(`pragma key = "x'${key}'"; pragma journal_mode = wal; pragma synchronous = full; ${SCHEMA}`);
    return db;
  } catch (e) {
    await db.closeAsync().catch(() => undefined);
    throw e;
  }
}

async function open(): Promise<Saved> {
  if (!(await hasCipher())) {
    const db = await openDatabaseAsync(":memory:", { useNewConnection: true });
    await db.execAsync(SCHEMA);
    return { db, lasting: false, lost: false };
  }
  // A key that can't be read just now throws: work may be encrypted with it, so it is never replaced for that.
  const text = await databaseKey.read();
  if (!text) return { db: await connect(await newFile()), lasting: true, lost: false };
  try {
    return { db: await connect(JSON.parse(text) as { file: string; key: string }), lasting: true, lost: false };
  } catch (e) {
    if (!isDamaged(e)) throw e;
    return { db: await connect(await newFile()), lasting: true, lost: true };
  }
}

let opened: Promise<Saved> | null = null;

/** Opens once. After a failure the next call tries again. */
export function database(): Promise<Saved> {
  opened ??= open().catch((e: unknown) => {
    opened = null;
    throw e;
  });
  return opened;
}
