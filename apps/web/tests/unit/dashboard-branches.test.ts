import type { BranchFigures } from "@marunthagam/api-client";
import { describe, expect, it } from "vitest";
import { rankBranches } from "@/features/dashboard/branches";

const rows: BranchFigures[] = [
  { branchId: "a", sales: "9.00", margin: undefined },
  { branchId: "b", sales: "100.00", margin: "-5.00" },
  { branchId: "c", sales: "20.00", margin: "3.00" },
];
const order = (metric: "sales" | "margin") => rankBranches(rows, metric).map((r) => r.branchId);

describe("rankBranches", () => {
  it("compares money as numbers, not text", () => {
    expect(order("sales")).toEqual(["b", "c", "a"]);
  });

  it("puts a branch with no figure last, below a negative one", () => {
    expect(order("margin")).toEqual(["c", "b", "a"]);
  });
});
