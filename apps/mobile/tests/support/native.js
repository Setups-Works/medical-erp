/* global jest */
// The phone's own parts that Jest does not have, for every test. Real SQL on Node's own SQLite; `mockPhone.cipher` says whether this is our
// own build (encrypted) or Expo Go (not). Files stay when a test loads the app again, as on a phone when the app is closed.
const mockPhone = (globalThis.mockPhone ??= { cipher: true, files: new Map(), network: new Set() });

jest.mock("expo-crypto", () => {
  const { webcrypto } = require("node:crypto");
  const fill = (a) => webcrypto.getRandomValues(a);
  return { getRandomValues: fill, getRandomBytesAsync: async (n) => fill(new Uint8Array(n)) };
});

jest.mock("expo-network", () => ({
  addNetworkStateListener: (f) => {
    mockPhone.network.add(f);
    return { remove: () => mockPhone.network.delete(f) };
  },
}));

jest.mock("expo-sqlite", () => {
  const { DatabaseSync } = require("node:sqlite");
  return {
    openDatabaseAsync: async (name) => {
      const inMemory = name === ":memory:";
      if (!inMemory && !mockPhone.files.has(name)) mockPhone.files.set(name, { db: new DatabaseSync(":memory:"), key: null });
      const file = inMemory ? { db: new DatabaseSync(":memory:"), key: null } : mockPhone.files.get(name);
      const flat = (p) => (p.length === 1 && Array.isArray(p[0]) ? p[0] : p);
      return {
        execAsync: async (sql) => {
          const key = /pragma key = "x'(\w+)'"/.exec(sql)?.[1];
          if (key) file.key ??= key;
          if (file.damaged || (key && key !== file.key)) throw new Error("Error code 26: file is not a database");
          file.db.exec(sql);
        },
        runAsync: async (sql, ...p) => file.db.prepare(sql).run(...flat(p)),
        getAllAsync: async (sql, ...p) => file.db.prepare(sql).all(...flat(p)),
        getFirstAsync: async (sql, ...p) => (sql.includes("cipher_version") ? (mockPhone.cipher ? { cipher_version: "4" } : null) : (file.db.prepare(sql).get(...flat(p)) ?? null)),
        closeAsync: async () => undefined,
      };
    },
  };
});
