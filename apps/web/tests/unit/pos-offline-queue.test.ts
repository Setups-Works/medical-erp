import { beforeEach, describe, expect, it, vi } from "vitest";
import { ApiError, type OfflineCatalogue, type PosBillRequest } from "@marunthagam/api-client";

const post = vi.fn();
const added: { key: string; payload: string }[] = [];
let queued: { key: string; payload: string }[] = [];
const bridge = {
  offline: {
    add: vi.fn(async (b: { key: string; payload: string }) => (added.push(b), queued.push(b), true)),
    pending: vi.fn(async () => [...queued]),
    remove: vi.fn(async (key: string) => ((queued = queued.filter((b) => b.key !== key)), true)),
  },
};

vi.mock("@/lib/api", () => ({ api: { post: (...args: unknown[]) => post(...args) } }));
vi.mock("@/lib/desktopDevice", () => ({ deviceBridge: () => bridge }));
vi.mock("@/lib/offlineLicense", () => ({ currentOfflineLicense: async () => "OK", OFFLINE_LICENSE_MESSAGE: {} }));
vi.mock("@/stores/practice", () => ({ isPractising: () => false }));
vi.mock("sonner", () => ({ toast: { error: vi.fn() } }));

const { keepBillForLater, keepOfflineBill, sendWaitingBills } = await import("@/features/pos/offlineQueue");
const { offlineStore } = await import("@/features/offline/store");

const catalogue = (blockReason?: string): OfflineCatalogue => ({ items: [{ id: "m", name: "Medicine", blockReason }] });
const body = (over: Partial<PosBillRequest> = {}): PosBillRequest => ({ branchId: "b", lines: [{ itemId: "m", batchId: "a", qty: "1" }], payments: [{ tender: "CASH", amount: "10.00" }], ...over }) as PosBillRequest;
const noAnswer = new ApiError(502, { title: "Bad gateway" });

beforeEach(() => {
  added.length = 0;
  queued = [];
  post.mockReset();
  offlineStore.set({ catalogue: catalogue() });
});

describe("keeping a bill", () => {
  it("keeps a bill the server didn't answer, with the total it must come to", async () => {
    expect(await keepBillForLater(noAnswer, body(), "k1", "10.00")).toBe(true);
    expect(JSON.parse(added[0]!.payload).offline).toEqual({ priced: false, total: "10.00" });
    expect(offlineStore.get().waiting).toHaveLength(1);
  });

  it.each([
    ["the server answered with a refusal", new ApiError(422, { title: "no" }), body(), catalogue()],
    ["it is on credit", noAnswer, body({ payments: [{ tender: "CREDIT", amount: "10.00" }] }), catalogue()],
    ["it uses a gift voucher", noAnswer, body({ payments: [{ tender: "VOUCHER", amount: "10.00" }] }), catalogue()],
    ["it has a prescription", noAnswer, body({ prescriptionId: "rx" }), catalogue()],
    ["a medicine needs a prescription", noAnswer, body(), catalogue("PRESCRIPTION")],
    ["a medicine goes in a register", noAnswer, body(), catalogue("REGISTER")],
    ["there is no offline copy to check the rules with", noAnswer, body(), null],
  ])("doesn't keep it when %s", async (_why, error, bill, copy) => {
    offlineStore.set({ catalogue: copy });
    expect(await keepBillForLater(error, bill, "k", "10.00")).toBe(false);
    expect(added).toEqual([]);
  });

  it("marks a bill priced offline, so the server applies no offers to it", async () => {
    expect(await keepOfflineBill(body(), "k2", "10.00")).toBe(true);
    expect(JSON.parse(added[0]!.payload).offline).toEqual({ priced: true, total: "10.00" });
  });
});

describe("sending waiting bills", () => {
  it("sends oldest first, counts held-back ones and stops when the server doesn't answer", async () => {
    queued = [{ key: "1", payload: "{}" }, { key: "2", payload: "{}" }, { key: "3", payload: "{}" }];
    post.mockResolvedValueOnce({ status: "POSTED" }).mockResolvedValueOnce({ status: "QUARANTINED" }).mockRejectedValueOnce(noAnswer);
    expect(await sendWaitingBills()).toEqual({ sent: 1, heldBack: 1 });
    expect(queued.map((b) => b.key)).toEqual(["3"]);
  });
});
