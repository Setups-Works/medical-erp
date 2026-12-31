import { createCipheriv, createDecipheriv, randomBytes } from "node:crypto";
import { existsSync, mkdirSync, renameSync } from "node:fs";
import { join } from "node:path";
import type { DatabaseSync } from "node:sqlite";
import type { SignedBill } from "../../devices/signing";
import type { Vault } from "../../devices/vault";

/**
 * What the counter keeps to work offline (DSK-02, POS-15, ADR-0033), in SQLite: the read-only stock copy in parts, and the
 * signed bills waiting to be sent, one row each. SQLite comes with Electron, so nothing native is built. Every value is
 * encrypted (AES-256-GCM) with a key the OS keystore holds, and tied to its row, so rows can't be swapped. A change is
 * written whole or not at all, also through a power cut.
 */
const KEY = "offline-key";
const FILE = "offline.db";

export type Part = { no: number; hash: string; items: string };
/** `head`: the copy without its medicines. `hashes`: every part there must be afterwards. */
export type CopyChange = { head: string; parts: Part[]; hashes: Record<string, string>; reset: boolean };

const SCHEMA = `
  create table head (id integer primary key check (id = 1), data blob not null) strict;
  create table part (no integer primary key, hash text not null, data blob not null) strict;
  create table bill (seq integer primary key autoincrement, key text not null unique, data blob not null) strict;
  pragma user_version = 1;`;

/** Added later. An older version of the app leaves them alone, so the version number stays the same. */
const ADDED = `
  create table if not exists counter (series text primary key, next integer not null) strict;
  create table if not exists held (seq integer primary key autoincrement, key text not null unique, data blob not null) strict;`;

/** SQLITE_CORRUPT and SQLITE_NOTADB. */
const isDamaged = (e: unknown) => [11, 26].includes(((e as { errcode?: number }).errcode ?? 0) & 0xff);

export class LocalDb {
  private db: DatabaseSync | null = null;
  private key: Buffer | null = null;
  /** A file with something in it that can't be read: it may hold bills, so it is kept. The person is told once. */
  setAside: string | null = null;
  private warned = false;
  /** Off while the older file holds bills the database couldn't take: it must not be written over. */
  private mirroring = true;

  constructor(
    private readonly dir: string,
    private readonly vault: Vault,
  ) {}

  /** Null without a working OS keystore: nothing is ever kept in the clear. */
  private open(): DatabaseSync | null {
    if (this.db) return this.db;
    if (!this.vault.ready()) return null;
    const file = join(this.dir, FILE);
    let key = this.vault.readSecret(KEY);
    if (!key) {
      // A key that is there but can't be read now must not be replaced: the bills are encrypted with it.
      if (this.vault.has(KEY)) return null;
      key = randomBytes(32).toString("base64");
      if (!this.vault.writeSecret(KEY, key)) return null;
      if (existsSync(file)) this.moveAside(file);
    }
    this.key = Buffer.from(key, "base64");
    mkdirSync(this.dir, { recursive: true });
    try {
      this.db = this.connect(file);
    } catch (e) {
      // Busy, or not allowed just now: the file is fine, so nothing is kept until it can be read.
      if (!isDamaged(e)) return null;
      this.moveAside(file);
      this.db = this.connect(file);
    }
    this.takeOver(this.db);
    return this.db;
  }

  private connect(file: string): DatabaseSync {
    const { DatabaseSync } = process.getBuiltinModule("node:sqlite");
    const db = new DatabaseSync(file);
    try {
      // FULL: a bill the counter called saved is on the disk, not in a buffer.
      db.exec("pragma journal_mode = wal; pragma synchronous = full; pragma secure_delete = on;");
      if ((db.prepare("pragma quick_check(1)").get() as { quick_check: string }).quick_check !== "ok") throw Object.assign(new Error("damaged"), { errcode: 11 });
      if ((db.prepare("pragma user_version").get() as { user_version: number }).user_version === 0) db.exec(SCHEMA);
      db.exec(ADDED);
      return db;
    } catch (e) {
      db.close();
      throw e;
    }
  }

  private moveAside(file: string): void {
    const to = `${file}.damaged-${Date.now()}`;
    for (const end of ["", "-wal", "-shm"]) if (existsSync(file + end)) renameSync(file + end, to + end);
    this.setAside = to;
  }

  /**
   * What an older version kept as vault files. The bills' file stays: it is also kept up to date from here (`mirror`), so an
   * older version finds the waiting bills, and so does this one when the database was damaged. A bill already sent by the
   * other version is sent again and gets the same answer.
   */
  private takeOver(db: DatabaseSync): void {
    const bills = this.vault.readSecret("outbox");
    this.mirroring = !bills || this.addBills(JSON.parse(bills) as SignedBill[]) !== null;
    const copy = this.vault.readSecret("catalogue");
    if (copy && (db.prepare("select 1 from head").get() || this.replaceCopy(copy))) this.vault.removeSecret("catalogue");
  }

  private seal(row: string, text: string): Buffer {
    const iv = randomBytes(12);
    const cipher = createCipheriv("aes-256-gcm", this.key!, iv).setAAD(Buffer.from(row));
    const body = Buffer.concat([cipher.update(text, "utf8"), cipher.final()]);
    return Buffer.concat([iv, cipher.getAuthTag(), body]);
  }

  private unseal(row: string, data: Uint8Array): string {
    const b = Buffer.from(data);
    const d = createDecipheriv("aes-256-gcm", this.key!, b.subarray(0, 12)).setAAD(Buffer.from(row)).setAuthTag(b.subarray(12, 28));
    return Buffer.concat([d.update(b.subarray(28)), d.final()]).toString("utf8");
  }

  private whole<T>(db: DatabaseSync, run: () => T): T {
    db.exec("begin immediate");
    try {
      const out = run();
      db.exec("commit");
      return out;
    } catch (e) {
      db.exec("rollback");
      throw e;
    }
  }

  /** The waiting bills as the file older versions read. The database is what counts, so a failure here changes nothing. */
  private mirror(): void {
    if (!this.mirroring) return;
    try {
      const bills = this.bills();
      if (bills.length > 0) this.vault.writeSecret("outbox", JSON.stringify(bills));
      else this.vault.removeSecret("outbox");
    } catch {
      /* written again with the next bill */
    }
  }

  /** How many were new; null when nothing could be kept. */
  addBills(bills: readonly SignedBill[]): number | null {
    const db = this.open();
    if (!db) return null;
    const insert = db.prepare("insert into bill (key, data) values (?, ?) on conflict (key) do nothing");
    try {
      const added = this.whole(db, () => bills.reduce((n, b) => n + Number(insert.run(b.key, this.seal(`bill:${b.key}`, JSON.stringify(b))).changes), 0));
      if (added > 0) this.mirror();
      return added;
    } catch {
      return null; // a full disk, for one: the counter must not say "saved"
    }
  }

  /**
   * Keeps one document and gives it its number in the same step, so a number is never given twice or lost to a power cut.
   * `make` gets the next number of `series`, never below `atLeast`; null from it keeps nothing. The same key again changes
   * nothing. Returns the kept document.
   */
  issue(key: string, series: string, atLeast: number, make: (next: number) => SignedBill | null): SignedBill | null {
    const db = this.open();
    if (!db) return null;
    try {
      const kept = this.whole(db, () => {
        const old = db.prepare("select data from bill where key = ?").get(key) as { data: Uint8Array } | undefined;
        if (old) return JSON.parse(this.unseal(`bill:${key}`, old.data)) as SignedBill;
        const last = db.prepare("select next from counter where series = ?").get(series) as { next: number } | undefined;
        const next = Math.max(atLeast, last?.next ?? 1);
        const bill = make(next);
        if (!bill) return null;
        db.prepare("insert into counter (series, next) values (?, ?) on conflict (series) do update set next = excluded.next").run(series, next + 1);
        db.prepare("insert into bill (key, data) values (?, ?)").run(key, this.seal(`bill:${key}`, JSON.stringify(bill)));
        return bill;
      });
      if (kept) this.mirror();
      return kept;
    } catch {
      return null;
    }
  }

  /** The settings of the copy (everything but the medicines), or null. */
  head(): Record<string, unknown> | null {
    try {
      const row = this.open()?.prepare("select data from head").get() as { data: Uint8Array } | undefined;
      return row ? (JSON.parse(this.unseal("head", row.data)) as Record<string, unknown>) : null;
    } catch {
      return null;
    }
  }

  // ---- bills put on hold while there is no connection: not signed and not sent as sales.

  putHeld(key: string, json: string): boolean {
    const db = this.open();
    if (!db) return false;
    try {
      db.prepare("insert into held (key, data) values (?, ?) on conflict (key) do update set data = excluded.data").run(key, this.seal(`held:${key}`, json));
      return true;
    } catch {
      return false;
    }
  }

  held(): { key: string; json: string }[] {
    const rows = (this.open()?.prepare("select key, data from held order by seq").all() ?? []) as { key: string; data: Uint8Array }[];
    return rows.flatMap((r) => {
      try {
        return [{ key: r.key, json: this.unseal(`held:${r.key}`, r.data) }];
      } catch {
        return [];
      }
    });
  }

  removeHeld(key: string): boolean {
    const db = this.open();
    db?.prepare("delete from held where key = ?").run(key);
    return db !== null;
  }

  /** Oldest first. A row that can't be read is left where it is and skipped, so it never holds up the others. */
  bills(): SignedBill[] {
    const rows = (this.open()?.prepare("select key, data from bill order by seq").all() ?? []) as { key: string; data: Uint8Array }[];
    return rows.flatMap((r) => {
      try {
        return [JSON.parse(this.unseal(`bill:${r.key}`, r.data)) as SignedBill];
      } catch {
        if (!this.warned) this.setAside = join(this.dir, FILE);
        this.warned = true;
        return [];
      }
    });
  }

  removeBill(key: string): boolean {
    const db = this.open();
    db?.prepare("delete from bill where key = ?").run(key);
    if (db) this.mirror();
    return db !== null;
  }

  /** The whole copy as one document (a server that doesn't answer with parts). */
  replaceCopy(json: string): boolean {
    const { catalogue } = JSON.parse(json) as { catalogue: Record<string, unknown> };
    return this.changeCopy({ head: JSON.stringify({ ...catalogue, items: undefined }), parts: [{ no: 0, hash: "", items: JSON.stringify(catalogue.items) }], hashes: { 0: "" }, reset: true });
  }

  /** False, with nothing changed, when the copy would not come to exactly `hashes` (another window changed it meanwhile). */
  changeCopy({ head, parts, hashes, reset }: CopyChange): boolean {
    const db = this.open();
    if (!db) return false;
    try {
      this.whole(db, () => {
        if (reset) db.exec("delete from part");
        db.prepare("insert into head (id, data) values (1, ?) on conflict (id) do update set data = excluded.data").run(this.seal("head", head));
        const put = db.prepare("insert into part (no, hash, data) values (?, ?, ?) on conflict (no) do update set hash = excluded.hash, data = excluded.data");
        const drop = db.prepare("delete from part where no = ?");
        for (const p of parts) {
          if (p.items === "[]") drop.run(p.no);
          else put.run(p.no, p.hash, this.seal(`part:${p.no}`, p.items));
        }
        const now = db.prepare("select no, hash from part").all() as { no: number; hash: string }[];
        if (now.length !== Object.keys(hashes).length || now.some((r) => hashes[r.no] !== r.hash)) throw new Error("out of step");
      });
      return true;
    } catch {
      return false;
    }
  }

  /** `{ catalogue, parts }` as text. The medicines are in the order of `parts`, which says how many each one has. */
  copy(): string | null {
    const db = this.open();
    const head = db?.prepare("select data from head").get() as { data: Uint8Array } | undefined;
    if (!db || !head) return null;
    try {
      const rows = db.prepare("select no, hash, data from part order by no").all() as { no: number; hash: string; data: Uint8Array }[];
      const open = rows.map((r) => ({ no: r.no, hash: r.hash, items: this.unseal(`part:${r.no}`, r.data) }));
      const parts = open.map(({ no, hash, items }) => ({ no, hash, count: (JSON.parse(items) as unknown[]).length }));
      const items = open.map((p) => p.items.slice(1, -1)).filter(Boolean).join(",");
      return `{"parts":${JSON.stringify(parts)},"catalogue":${this.unseal("head", head.data).slice(0, -1)},"items":[${items}]}}`;
    } catch {
      return null; // taken afresh at the next sync
    }
  }

  clearCopy(): void {
    this.open()?.exec("delete from part; delete from head;");
  }

  /** Before the folder is erased: an open file can't be deleted on Windows. */
  close(): void {
    this.db?.close();
    this.db = null;
    this.key = null;
  }
}
