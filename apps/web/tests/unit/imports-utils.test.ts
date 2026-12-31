import { describe, expect, it } from "vitest";
import { ApiError, type ImportJobView } from "@marunthagam/api-client";
import {
  canApprove,
  canDiscard,
  canRerun,
  countsText,
  defaultRowTab,
  errorFileName,
  fileProblem,
  importHref,
  importMessage,
  isStale,
  isWorking,
  pollListWhileWorking,
  pollWhileWorking,
  resolveType,
  statusMeta,
  valuePairs,
} from "@/features/imports/utils";

const job = (patch: Partial<ImportJobView> = {}): ImportJobView => ({
  id: "j1",
  type: "items",
  typeLabel: "Medicines",
  status: "VALIDATED",
  originalName: "medicines.csv",
  totalRows: 10,
  validRows: 8,
  errorRows: 2,
  createdRows: 0,
  warnings: [], createMissing: false, newMasters: [],
  createdAt: "2026-12-03T10:00:00Z",
  updatedAt: "2026-12-03T10:00:00Z",
  version: 3,
  ...patch,
});
const type = (t: string, allowed: boolean) => ({ type: t, label: t, columns: [], maxFileBytes: 1000, maxRows: 10, permission: "x.y.z", allowed, canCreateMasters: false });

describe("polling", () => {
  it("polls while a worker is on the job and stops once it settles", () => {
    for (const s of ["UPLOADED", "VALIDATING", "COMMITTING"] as const) {
      expect(isWorking(s)).toBe(true);
      expect(pollWhileWorking(job({ status: s }))).toBeGreaterThan(0);
    }
    for (const s of ["VALIDATED", "COMPLETED", "FAILED", "DISCARDED"] as const) {
      expect(isWorking(s)).toBe(false);
      expect(pollWhileWorking(job({ status: s }))).toBe(false);
    }
    expect(pollWhileWorking(undefined)).toBe(false);
  });

  it("polls the list only while a job on the page is moving", () => {
    expect(pollListWhileWorking([job(), job({ status: "VALIDATING" })])).toBeGreaterThan(0);
    expect(pollListWhileWorking([job(), job({ status: "COMPLETED" })])).toBe(false);
    expect(pollListWhileWorking(undefined)).toBe(false);
  });
});

describe("what a job offers", () => {
  it("approves only a checked job that has valid rows", () => {
    expect(canApprove(job())).toBe(true);
    expect(canApprove(job({ validRows: 0 }))).toBe(false);
    expect(canApprove(job({ status: "VALIDATING" }))).toBe(false);
    expect(canApprove(job({ status: "COMPLETED" }))).toBe(false);
  });
  it("discards before completion and runs again after", () => {
    expect(canDiscard(job({ status: "FAILED" }))).toBe(true);
    expect(canDiscard(job({ status: "COMPLETED" }))).toBe(false);
    expect(canDiscard(job({ status: "COMMITTING" }))).toBe(false);
    expect(canRerun(job({ status: "COMPLETED" }))).toBe(true);
    expect(canRerun(job({ status: "VALIDATING" }))).toBe(false);
  });
  it("labels every state", () => {
    expect(statusMeta("VALIDATED").label).toBe("Ready to import");
    expect(statusMeta("COMPLETED").tint).toBe("green");
    expect(statusMeta("FAILED").tint).toBe("red");
  });
});

describe("file check against the type's own limits", () => {
  const t = { maxFileBytes: 2048, label: "Medicines" };
  it("accepts csv and xlsx within the limit", () => {
    expect(fileProblem({ name: "a.csv", size: 100 }, t)).toBeNull();
    expect(fileProblem({ name: "A.XLSX", size: 2048 }, t)).toBeNull();
  });
  it("explains the other cases in words", () => {
    expect(fileProblem({ name: "a.pdf", size: 100 }, t)).toMatch(/CSV or Excel/);
    expect(fileProblem({ name: "a.csv", size: 0 }, t)).toMatch(/empty/);
    expect(fileProblem({ name: "a.csv", size: 4096 }, t)).toMatch(/4\.0 KB.*2\.0 KB/);
    expect(fileProblem({ name: "noext", size: 5 }, t)).toMatch(/CSV or Excel/);
  });
});

describe("type and address", () => {
  it("opens the asked-for type, else the first the person may use", () => {
    const types = [type("a", false), type("b", true), type("c", true)];
    expect(resolveType(types, "c")?.type).toBe("c");
    expect(resolveType(types, "nope")?.type).toBe("b");
    expect(resolveType(types, null)?.type).toBe("b");
    expect(resolveType([type("a", false)], null)?.type).toBe("a");
    expect(resolveType([], null)).toBeUndefined();
  });
  it("builds the centre's address", () => {
    expect(importHref()).toBe("/admin/imports/");
    expect(importHref("items")).toBe("/admin/imports/?type=items");
    expect(importHref("items", "abc")).toBe("/admin/imports/?type=items&job=abc");
  });
});

describe("messages", () => {
  it("turns API codes into friendly words", () => {
    expect(importMessage(new ApiError(400, { code: "IMPORTS_COLUMNS_MISSING" }), "x")).toMatch(/missing a required column/);
    expect(importMessage(new ApiError(409, { code: "COMMON_VERSION_CONFLICT" }), "x")).toMatch(/Reload/);
    expect(importMessage(new ApiError(503, { code: "IMPORTS_BUSY" }), "x")).toMatch(/Wait a minute/);
    expect(importMessage(new Error("boom"), "Couldn't.")).toBe("Couldn't.");
  });
  it("knows a stale job from other failures", () => {
    expect(isStale(new ApiError(409, { code: "COMMON_VERSION_CONFLICT" }))).toBe(true);
    expect(isStale(new ApiError(409, { code: "IMPORTS_STATE_CONFLICT" }))).toBe(true);
    expect(isStale(new ApiError(400, { code: "IMPORTS_COLUMNS_MISSING" }))).toBe(false);
  });
});

describe("display helpers", () => {
  it("summarises counts by state", () => {
    expect(countsText(job())).toBe("10 rows · 8 ready · 2 with errors");
    expect(countsText(job({ status: "VALIDATING", totalRows: 1 }))).toBe("1 row");
    expect(countsText(job({ status: "COMPLETED", createdRows: 8 }))).toBe("10 rows · 8 ready · 2 with errors · 8 added");
  });
  it("names the error file after the upload", () => {
    expect(errorFileName("medicines.csv")).toBe("medicines-errors.csv");
    expect(errorFileName("a.b.xlsx")).toBe("a.b-errors.csv");
  });
  it("opens on errors when there are any", () => {
    expect(defaultRowTab(job())).toBe("ERROR");
    expect(defaultRowTab(job({ errorRows: 0 }))).toBe("ALL");
    expect(defaultRowTab(job({ errorRows: 0, status: "COMPLETED", createdRows: 8 }))).toBe("CREATED");
  });
  it("lists a row's values in the type's column order, skipping empty cells", () => {
    const cols = [{ key: "name", label: "Medicine name" }, { key: "mrp", label: "MRP" }, { key: "hsn", label: "HSN" }];
    expect(valuePairs({ mrp: "10", name: "Para", hsn: "", extra: "x" }, cols)).toEqual([
      { key: "name", label: "Medicine name", value: "Para" },
      { key: "mrp", label: "MRP", value: "10" },
      { key: "extra", label: "extra", value: "x" },
    ]);
  });
});
