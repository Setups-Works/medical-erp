import { describe, expect, it, vi } from "vitest";

let session: string | null = null;
let catalogue: string | null = null;
let light: (() => Promise<unknown>) | undefined;
vi.mock("@/lib/desktopDevice", () => ({ deviceBridge: () => ({ session: { load: async () => session, kept: light }, catalogue: { load: async () => catalogue } }) }));

const { restoreOfflineSession, sessionStillUsable } = await import("@/lib/offlineSession");

const NOW = Date.parse("2026-06-15T06:00:00Z");
const kept = (savedAt: number, userId = "u") => {
  session = JSON.stringify({ user: { id: "u", tenantId: "t" }, me: {}, savedAt });
  catalogue = JSON.stringify({ catalogue: { userId, tenantId: "t", maxAgeHours: 72 } });
};

describe("staying signed in across a restart without a connection", () => {
  it("carries on within the age the server allows", async () => {
    kept(NOW - 3_600_000);
    expect((await restoreOfflineSession(NOW))?.user.id).toBe("u");
  });
  it("not after it, nor with the clock set back, nor over another person's copy, nor with nothing kept", async () => {
    kept(NOW - 73 * 3_600_000);
    expect(await restoreOfflineSession(NOW)).toBeNull();
    expect(sessionStillUsable(NOW, 72, NOW - 7 * 3_600_000)).toBe(false);
    kept(NOW, "someone else");
    expect(await restoreOfflineSession(NOW)).toBeNull();
    session = null;
    expect(await restoreOfflineSession(NOW)).toBeNull();
  });
  it("reads only whose copy it is when the desktop app can say so", async () => {
    session = catalogue = null;
    const copy = { userId: "u", tenantId: "t", maxAgeHours: 72 };
    light = async () => ({ session: JSON.stringify({ user: { id: "u", tenantId: "t" }, me: {}, savedAt: NOW }), copy });
    expect((await restoreOfflineSession(NOW))?.user.id).toBe("u");
    light = async () => ({ session: JSON.stringify({ user: { id: "u", tenantId: "t" }, me: {}, savedAt: NOW }), copy: { ...copy, userId: "someone else" } });
    expect(await restoreOfflineSession(NOW)).toBeNull();
    light = async () => ({ session: JSON.stringify({ user: { id: "u", tenantId: "t" }, me: {}, savedAt: NOW }), copy: { ...copy, maxAgeHours: undefined } });
    expect(await restoreOfflineSession(NOW)).toBeNull();
  });
});
