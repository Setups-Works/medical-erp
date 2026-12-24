import { describe, expect, it } from "vitest";
import { ApiError } from "@marunthagam/api-client";
import { bulkUpdateForm } from "@marunthagam/validation";
import {
  apiFieldErrors,
  bulkMessage,
  bulkProblemKind,
  bulkStatusMeta,
  changeText,
  changedFieldsText,
  changesFromForm,
  decidedText,
  emptyBulkForm,
  filterFromForm,
  medicineCount,
  requestFromForm,
  requestKey,
  rowAction,
  sampleKeys,
  shouldReload,
  shownValue,
} from "../../src/features/catalog/bulk";

const problem = (status: number, code: string, detail?: string, errors?: unknown[]) => new ApiError(status, { code, detail, errors });

describe("bulk update request", () => {
  it("sends only ticked fields; a ticked blank field means clear", () => {
    expect(changesFromForm({ ...emptyBulkForm, changes: { hsnCode: " 3004 ", brand: "" } })).toEqual({ hsnCode: "3004", brand: "" });
    expect(changesFromForm(emptyBulkForm)).toEqual({});
  });

  it("leaves out 'any' and short filters and keeps the status", () => {
    expect(filterFromForm(emptyBulkForm)).toEqual({ q: undefined, manufacturerId: undefined, dosageForm: undefined, schedule: undefined, status: "ACTIVE" });
    expect(filterFromForm({ filter: { q: " para ", manufacturerId: "m1", dosageForm: "Tablet", schedule: "NONE", status: "ALL" }, changes: {} })).toEqual({ q: "para", manufacturerId: "m1", dosageForm: "Tablet", schedule: "NONE", status: "ALL" });
  });

  it("builds an ITEM request and a key that changes when the selection or the change changes", () => {
    const base = { ...emptyBulkForm, changes: { brand: "Acme" } };
    expect(requestFromForm(base)).toMatchObject({ entity: "ITEM", changes: { brand: "Acme" } });
    expect(requestKey(base)).toBe(requestKey({ ...base }));
    expect(requestKey(base)).not.toBe(requestKey({ ...base, changes: { brand: "Acme 2" } }));
    expect(requestKey(base)).not.toBe(requestKey({ ...base, filter: { ...base.filter, status: "ALL" } }));
  });

  it("is validated by the shared Zod schema", () => {
    expect(bulkUpdateForm.safeParse({ filter: {}, changes: {} }).success).toBe(false);
    expect(bulkUpdateForm.safeParse({ filter: {}, changes: { hsnCode: "12" } }).success).toBe(false);
    expect(bulkUpdateForm.safeParse({ filter: {}, changes: { hsnCode: "" } }).success).toBe(true);
    expect(bulkUpdateForm.safeParse({ filter: { q: "a" }, changes: { brand: "x" } }).success).toBe(false);
  });
});

describe("bulk update words", () => {
  it("names the statuses", () => {
    expect(bulkStatusMeta("PENDING_APPROVAL").label).toBe("Waiting for approval");
    expect(bulkStatusMeta("APPLIED").label).toBe("Applied");
    expect(bulkStatusMeta("REJECTED").label).toBe("Rejected");
    expect(bulkStatusMeta("???").label).toBe("Unknown");
  });

  it("counts, lists the fields and says what a blank means", () => {
    expect(medicineCount(1)).toBe("1 medicine");
    expect(medicineCount(12)).toBe("12 medicines");
    expect(changedFieldsText({ dosageForm: "Syrup", hsnCode: "3004" })).toBe("HSN code, Dosage form");
    expect(changeText("brand", "")).toBe("Brand: cleared");
    expect(changeText("hsnCode", "3004")).toBe("HSN code: 3004");
    expect(shownValue(undefined)).toBe("Not set");
    expect(shownValue("3004")).toBe("3004");
    expect(sampleKeys({ before: { brand: "a" }, after: { hsnCode: "1", brand: "b" } })).toEqual(["hsnCode", "brand"]);
  });

  it("says who decided", () => {
    expect(decidedText({ status: "PENDING_APPROVAL" })).toBe("");
    expect(decidedText({ status: "APPLIED", approvedByName: "Asha" })).toBe("Approved by Asha");
    expect(decidedText({ status: "REJECTED", rejectedByName: "Ravi" })).toBe("Rejected by Ravi");
  });
});

describe("who may decide", () => {
  const job = { status: "PENDING_APPROVAL", createdBy: "u1" };
  it("offers Approve and Reject to another approver, a wait to the creator, nothing otherwise", () => {
    expect(rowAction(job, { id: "u2" }, true)).toBe("decide");
    expect(rowAction(job, { id: "u1" }, true)).toBe("wait-for-other");
    expect(rowAction(job, { id: "u2" }, false)).toBe("none");
    expect(rowAction({ status: "APPLIED", createdBy: "u1" }, { id: "u2" }, true)).toBe("none");
  });
});

describe("bulk update errors", () => {
  it("maps the codes the page knows to friendly sentences", () => {
    expect(bulkMessage(problem(409, "BULK_SELECTION_CHANGED", "raw"), "x")).toBe("The medicines changed since the preview. Preview again.");
    expect(bulkMessage(problem(422, "BULK_SELF_APPROVAL_NOT_ALLOWED"), "x")).toContain("another owner has to approve");
    expect(bulkMessage(problem(409, "BULK_JOB_NOT_PENDING"), "x")).toContain("already decided");
    expect(bulkMessage(problem(409, "COMMON_VERSION_CONFLICT"), "x")).toContain("up to date");
    expect(bulkMessage(problem(422, "BULK_TOO_MANY", "More than 5000 match."), "x")).toBe("More than 5000 match.");
    expect(bulkMessage(problem(422, "BULK_FIELD_NOT_ALLOWED", "Only three fields."), "x")).toBe("Only three fields.");
    expect(bulkMessage(new Error("boom"), "Couldn't approve.")).toBe("Couldn't approve.");
  });

  it("knows when to reload and where field errors go", () => {
    expect(bulkProblemKind(problem(409, "BULK_JOB_NOT_PENDING"))).toBe("not-pending");
    expect(shouldReload(problem(409, "COMMON_VERSION_CONFLICT"))).toBe(true);
    expect(shouldReload(problem(409, "BULK_SELECTION_CHANGED"))).toBe(false);
    expect(apiFieldErrors(problem(400, "COMMON_VALIDATION_FAILED", undefined, [{ field: "changes.hsnCode", code: "X", message: "HSN codes have 4, 6 or 8 digits." }]))).toEqual([{ path: "changes.hsnCode", message: "HSN codes have 4, 6 or 8 digits." }]);
    expect(apiFieldErrors(new Error("x"))).toEqual([]);
  });
});
