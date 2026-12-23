import { describe, expect, it } from "vitest";
import { customerReason, flagOptions, medicineReason, MEDICINE_FLAG } from "@/features/intelligence/utils";

describe("intelligence wording", () => {
  it("says every reason a customer is listed", () => {
    expect(customerReason({ flags: ["OVER_LIMIT", "LAPSED"], outstanding: "1200.00", creditLimit: "1000.00", daysSince: 95 })).toMatch(/Owes .*1,200\.00 of a .*1,000\.00 limit\. No bill for 95 days\./);
    expect(customerReason({ flags: ["AT_RISK"], usualGapDays: 1, daysSince: 3 })).toBe("Usually comes every 1 day, now away 3 days.");
  });
  it("words a medicine's flag", () => {
    expect(medicineReason({ flag: "DEAD" })).toBe("Never sold.");
    expect(medicineReason({ flag: "DECLINING", recent: "4", previous: "20", changePct: "-80" })).toBe("Sold 4, was 20 (80% less).");
  });
  it("puts counts on the options and can hide some", () => {
    expect(flagOptions(MEDICINE_FLAG, { DEAD: 2 }, ["SLOW"]).map((o) => o.label)).toEqual(["All", "Dead stock 2", "Selling less"]);
  });
});
