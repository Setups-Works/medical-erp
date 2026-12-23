import { expect, it } from "vitest";
import { change, instalmentStatus, nextToPay, taxYearLabel, taxYears } from "@/features/incomeTax/utils";

it("names tax years by their start and lists the newest first", () => {
  expect([taxYearLabel(2026), taxYearLabel(2099)]).toEqual(["2026-27", "2099-00"]);
  expect(taxYears(2024, 2026)).toEqual([2026, 2025, 2024]);
});

it("compares with the year before only when there was something", () => {
  expect(change("1200", "1000")).toBe("20% more than a year before");
  expect(change("-50", "100")).toBe("150% less than a year before");
  expect(change("100", "100")).toBe("No change from a year before");
  expect([change("1", "0"), change("1", "-5"), change(undefined, "5")]).toEqual([null, null, null]);
});

it("the latest missed date comes before the next one", () => {
  const at = (dueOn: string, status?: string) => ({ dueOn, status }) as never;
  expect(nextToPay([at("a", "PAID"), at("b", "OVERDUE"), at("c", "OVERDUE"), at("d", "DUE")])?.dueOn).toBe("c");
  expect(nextToPay([at("a", "PAID"), at("d", "DUE")])?.dueOn).toBe("d");
  expect(nextToPay([at("a"), at("b")])).toBeUndefined();
  expect(instalmentStatus(undefined)).toBeNull();
});
