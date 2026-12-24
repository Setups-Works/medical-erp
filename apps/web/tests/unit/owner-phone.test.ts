import { describe, expect, it } from "vitest";
import { alertMessage, newAlerts } from "@/features/ownerPhone/alerts";

const a = { key: "n:1", title: "3 batches expire within 90 days" };
const b = { key: "a:2", title: "Approval needed: PO/0001" };

describe("phone alerts (MOB-01)", () => {
  it("announces nothing on the first look, then only what is new", () => {
    expect(newAlerts(null, [a, b])).toEqual([]);
    expect(newAlerts(new Set([a.key]), [a, b])).toEqual([b]);
    expect(newAlerts(new Set([a.key, b.key]), [a])).toEqual([]);
  });

  it("makes one message, with the title of a single alert or the number of several", () => {
    expect(alertMessage([])).toBeNull();
    expect(alertMessage([a])).toEqual({ title: "Marunthagam", body: a.title });
    expect(alertMessage([a, b])).toEqual({ title: "Marunthagam", body: "2 new alerts" });
  });
});
