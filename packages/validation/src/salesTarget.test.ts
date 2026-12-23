import { describe, expect, it } from "vitest";
import { salesTargetForm } from "./salesTarget";

const base = { scope: "SALESMAN", salesmanId: "s", area: "", manufacturerId: "", itemId: "", branchId: "", measure: "VALUE", target: "100000", from: "2026-06-01", to: "2026-06-30", incentiveType: "", slabs: [], notes: "" };
const problems = (more: object) => {
  const r = salesTargetForm.safeParse({ ...base, ...more });
  return r.success ? [] : r.error.issues.map((i) => i.path.join("."));
};

describe("sales target form", () => {
  it("needs the thing the target is about", () => {
    expect(problems({})).toEqual([]);
    expect(problems({ salesmanId: "" })).toEqual(["salesmanId"]);
    expect(problems({ scope: "AREA" })).toEqual(["area"]);
    expect(problems({ scope: "COMPANY" })).toEqual(["manufacturerId"]);
    expect(problems({ scope: "PRODUCT" })).toEqual(["itemId"]);
  });

  it("checks the number, the dates and packs", () => {
    for (const target of ["", "0", "-1", "1.234", "12345678901"]) expect(problems({ target })).toEqual(["target"]);
    expect(problems({ to: "2026-05-31" })).toEqual(["to"]);
    expect(problems({ measure: "QTY" })).toEqual(["measure"]);
    expect(problems({ scope: "PRODUCT", itemId: "i", measure: "QTY" })).toEqual([]);
  });

  it("checks the incentive as the API does", () => {
    const slabs = [{ fromPercent: "80", reward: "1" }, { fromPercent: "100", reward: "2" }];
    expect(problems({ incentiveType: "PERCENT_ALL", slabs })).toEqual([]);
    expect(problems({ incentiveType: "PERCENT_ALL" })).toEqual(["slabs"]);
    expect(problems({ incentiveType: "FIXED", scope: "AREA", area: "Chennai", salesmanId: "", slabs })).toEqual(["incentiveType"]);
    expect(problems({ incentiveType: "PERCENT_BAND", scope: "PRODUCT", itemId: "i", measure: "QTY", slabs })).toEqual(["incentiveType"]);
    expect(problems({ incentiveType: "PERCENT_ALL", slabs: [{ fromPercent: "1001", reward: "101" }] })).toEqual(["slabs.0.fromPercent", "slabs.0.reward"]);
    expect(problems({ incentiveType: "FIXED", slabs: [{ fromPercent: "100", reward: "500" }, { fromPercent: "100.0", reward: "900" }] })).toEqual(["slabs.1.fromPercent"]);
  });
});
