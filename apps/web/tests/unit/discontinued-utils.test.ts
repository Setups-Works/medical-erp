import { describe, expect, it } from "vitest";
import { ApiError } from "@marunthagam/api-client";
import { discontinueForm } from "@marunthagam/validation";
import {
  discontinueErrorTarget,
  discontinueFormDefaults,
  formToDiscontinueRequest,
  isForbidden,
  isVersionConflict,
  pickableMedicines,
  reasonCounter,
  todayIso,
} from "@/features/catalog/discontinued";

const ID = "00000000-0000-7000-8000-000000000001";

describe("discontinued items helpers", () => {
  it("says today in local time as yyyy-MM-dd", () => {
    expect(todayIso(new Date(2026, 11, 3, 23, 59))).toBe("2026-12-03");
    expect(todayIso(new Date(2026, 0, 9, 0, 1))).toBe("2026-01-09");
  });

  it("starts a new mark today and an edit from the saved row", () => {
    expect(discontinueFormDefaults(undefined, "2026-12-03")).toEqual({ discontinuedAt: "2026-12-03", reason: "", replacementItemId: "" });
    expect(discontinueFormDefaults({ discontinuedAt: "2026-11-01", reason: "No supply", replacement: { id: ID, name: "X" } }, "2026-12-03")).toEqual({
      discontinuedAt: "2026-11-01",
      reason: "No supply",
      replacementItemId: ID,
    });
  });

  it("builds the PUT body: trimmed, and no replacement key when none is chosen", () => {
    expect(formToDiscontinueRequest({ discontinuedAt: "2026-12-03", reason: "  No supply  ", replacementItemId: "" })).toEqual({ discontinuedAt: "2026-12-03", reason: "No supply", replacementItemId: undefined });
    expect(formToDiscontinueRequest({ discontinuedAt: "2026-12-03", reason: "No supply", replacementItemId: ID }).replacementItemId).toBe(ID);
  });

  it("counts the reason against the 200 limit", () => {
    expect(reasonCounter("")).toBe("0/200");
    expect(reasonCounter("Low demand")).toBe("10/200");
  });

  it("lists only active, not discontinued medicines, never the excluded one", () => {
    const items = [
      { id: "a", name: "A", active: true },
      { id: "b", name: "B", active: false },
      { id: "c", name: "C", active: true, discontinued: true },
      { id: "d", name: "D", active: true, discontinued: false },
      { name: "no id", active: true },
    ];
    expect(pickableMedicines(items).map((i) => i.id)).toEqual(["a", "d"]);
    expect(pickableMedicines(items, "a").map((i) => i.id)).toEqual(["d"]);
  });

  it("puts API problems under the field they name, the rest on the form", () => {
    expect(discontinueErrorTarget("CATALOG_ITEM_DISCONTINUE_DATE_FUTURE")).toBe("discontinuedAt");
    expect(discontinueErrorTarget("CATALOG_ITEM_REPLACEMENT_INVALID")).toBe("replacementItemId");
    expect(discontinueErrorTarget("CATALOG_ITEM_DISCONTINUE_INACTIVE")).toBe("form");
    expect(discontinueErrorTarget("SOMETHING_ELSE")).toBe("form");
  });

  it("recognises a version conflict and a refusal", () => {
    const conflict = new ApiError(409, { status: 409, code: "COMMON_VERSION_CONFLICT", detail: "x" });
    const forbidden = new ApiError(403, { status: 403, code: "COMMON_PERMISSION_DENIED", detail: "x" });
    expect(isVersionConflict(conflict)).toBe(true);
    expect(isVersionConflict(forbidden)).toBe(false);
    expect(isForbidden(forbidden)).toBe(true);
    expect(isForbidden(new Error("x"))).toBe(false);
  });

  it("uses the shared schema: reason 3 to 200, date not in the future", () => {
    const base = { discontinuedAt: "2020-01-01", reason: "No supply", replacementItemId: "" };
    expect(discontinueForm.safeParse(base).success).toBe(true);
    expect(discontinueForm.safeParse({ ...base, reason: "ab" }).success).toBe(false);
    expect(discontinueForm.safeParse({ ...base, reason: "x".repeat(201) }).success).toBe(false);
    expect(discontinueForm.safeParse({ ...base, discontinuedAt: "2999-01-01" }).success).toBe(false);
    expect(discontinueForm.safeParse({ ...base, replacementItemId: "nope" }).success).toBe(false);
  });
});
