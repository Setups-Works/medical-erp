import { describe, expect, it } from "vitest";
import { displayLines, takesCash } from "@/features/pos/hardware";

describe("counter hardware (POS-13)", () => {
  it("opens the drawer only when cash changes hands", () => {
    expect(takesCash([{ tender: "UPI", amount: "10" }, { tender: "CASH", amount: "5" }])).toBe(true);
    expect(takesCash([{ tender: "CARD", amount: "10" }])).toBe(false);
    expect(takesCash([{ tender: "CASH", amount: "0.00" }])).toBe(false);
  });

  it("shows the current medicine and the server's total", () => {
    expect(displayLines("Paracetamol", "224.00")).toEqual(["Paracetamol", "TOTAL Rs 224.00"]);
    expect(displayLines("Paracetamol", undefined)).toBeNull();
  });
});
