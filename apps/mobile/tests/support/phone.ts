/** A phone's secure store in memory. Use: `jest.mock("expo-secure-store", () => require("…/tests/support/phone").secureStoreMock())`. */
const phone = globalThis as unknown as { keychain?: Map<string, string> };
/** It stays when a test loads the app again, as the real one stays when the app is closed. */
export const keychain = (phone.keychain ??= new Map());

export const secureStoreMock = () => ({
  WHEN_UNLOCKED_THIS_DEVICE_ONLY: 6,
  getItemAsync: jest.fn(async (k: string) => keychain.get(k) ?? null),
  setItemAsync: jest.fn(async (k: string, v: string) => void keychain.set(k, v)),
  deleteItemAsync: jest.fn(async (k: string) => void keychain.delete(k)),
});

export const answer = (n: number, idleMinutes = 0) => ({
  accessToken: `access-${n}`,
  tokenType: "Bearer",
  expiresIn: 900,
  user: { id: "u1", tenantId: "t1", email: "owner@shop.example", fullName: "Test Owner", roles: [] },
  refreshToken: `refresh-${n}`,
  refreshExpiresAt: "2027-02-01T00:00:00Z",
  idleMinutes,
});

/** The server, one answer per address. Set `reply` in a test. */
export const json = (status: number, body?: unknown) => new Response(body === undefined ? null : JSON.stringify(body), { status, headers: { "Content-Type": "application/json" } });
