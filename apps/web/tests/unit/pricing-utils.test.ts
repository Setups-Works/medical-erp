import { describe, expect, it } from "vitest";
import { ANY, STATE_FILTER_OPTIONS, USE_FILTER_OPTIONS, parseState, parseUse, qtyText, schemeText, schemeUseLabel, stateBadge } from "@/features/pricing/utils";

describe("pricing utils", () => {
  it("writes scheme quantities without trailing zeros, as text", () => {
    expect(qtyText("10.000")).toBe("10");
    expect(qtyText("0.500")).toBe("0.5");
    expect(qtyText("12.250")).toBe("12.25");
    expect(qtyText("7")).toBe("7");
    expect(qtyText(undefined)).toBe("");
    expect(schemeText("10.000", "1.000")).toBe("Buy 10, get 1 free");
    expect(schemeText("5", "0.500")).toBe("Buy 5, get 0.5 free");
  });

  it("names uses and states, with a safe fallback", () => {
    expect(schemeUseLabel("SALE")).toBe("Sales");
    expect(schemeUseLabel("BOTH")).toBe("Sales and purchases");
    expect(schemeUseLabel("X")).toBe("Unknown");
    expect(stateBadge("CURRENT")).toEqual({ label: "Running", tint: "green" });
    expect(stateBadge("OFF").label).toBe("Off");
    expect(stateBadge(null).label).toBe("Unknown");
  });

  it("parses filters, treating anything else as no filter", () => {
    expect(parseUse("PURCHASE")).toBe("PURCHASE");
    expect(parseUse(ANY)).toBeUndefined();
    expect(parseState("UPCOMING")).toBe("UPCOMING");
    expect(parseState("nope")).toBeUndefined();
    expect(USE_FILTER_OPTIONS[0]).toEqual({ value: ANY, label: "Any use" });
    expect(STATE_FILTER_OPTIONS.map((o) => o.label)).toEqual(["All", "Running", "Upcoming", "Ended", "Off"]);
  });
});
