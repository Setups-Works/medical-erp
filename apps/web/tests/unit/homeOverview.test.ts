import { describe, expect, it } from "vitest";
import { kpiView } from "@/features/dashboard/overview";

describe("kpiView", () => {
  it("shows the server's change with its direction", () => {
    expect(kpiView({ key: "SALES", value: "100.00", change: "-3.0" }, "vs yesterday").change).toEqual({ text: "−3.0% vs yesterday", tone: "crit" });
    expect(kpiView({ key: "MARGIN_PCT", value: "21.4", change: "1.2" }, "vs yesterday")).toMatchObject({ value: "21.4%", change: { text: "+1.2 pts vs yesterday", tone: "ok" } });
    expect(kpiView({ key: "SALES", value: "1.00", change: "0.0" }, "x").change).toEqual({ text: "0.0% x", tone: "muted" });
  });

  it("has no value or change when the server sends none", () => {
    expect(kpiView({ key: "MARGIN_PCT" }, "vs yesterday")).toMatchObject({ value: null, change: undefined });
  });
});
