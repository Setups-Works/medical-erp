import { describe, expect, it } from "vitest";
import { ApiError } from "@marunthagam/api-client";
import { canMerge, kindWord, linkNote, mergeProblem, partyFacts, partyLabel, partySearchTerm, survivorHref } from "../../src/features/party/mergeUtils";

const err = (status: number, code: string, detail?: string, errors?: unknown[]) => new ApiError(status, { code, detail, errors });

describe("party merge helpers", () => {
  it("searches from two letters, tidied", () => {
    expect(partySearchTerm(" a ")).toBeUndefined();
    expect(partySearchTerm("  sample   dist ")).toBe("sample dist");
  });

  it("names parties and their facts", () => {
    expect(partyLabel({ code: "SUP-001", name: "Sample" })).toBe("SUP-001 Sample");
    expect(partyLabel({ name: "Sample" })).toBe("Sample");
    expect(partyFacts({ code: "SUP-001", city: "Chennai", gstin: "33AAAAA0000A1Z5" })).toBe("SUP-001 · Chennai · GSTIN 33AAAAA0000A1Z5");
    expect(partyFacts({})).toBe("");
    expect(kindWord("RETAILER")).toBe("retailer");
  });

  it("links the survivor's detail page, retailers as customers", () => {
    expect(survivorHref("SUPPLIER", "a b")).toBe("/masters/suppliers/detail/?id=a%20b");
    expect(survivorHref("RETAILER", "x")).toBe("/masters/customers/detail/?id=x");
    expect(survivorHref("CUSTOMER", "x")).toBe("/masters/customers/detail/?id=x");
  });

  it("gates Merge on the GSTIN tick only when the GSTINs differ", () => {
    expect(canMerge(undefined, true)).toBe(false);
    expect(canMerge({ gstinDiffers: false }, false)).toBe(true);
    expect(canMerge({ gstinDiffers: true }, false)).toBe(false);
    expect(canMerge({ gstinDiffers: true }, true)).toBe(true);
  });

  it("says what happens to each linked record", () => {
    expect(linkNote({ moves: true, mergeCount: 3 })).toBe("Moves to the party you keep");
    expect(linkNote({ moves: false, mergeCount: 1 })).toBe("Stays on the retired record");
    expect(linkNote({ moves: true, mergeCount: 0 })).toBe("Nothing to move");
  });
});

describe("mergeProblem", () => {
  it("maps every API answer to words, never the code", () => {
    const cases: [number, string, RegExp][] = [
      [404, "PARTY_NOT_FOUND", /doesn’t exist/],
      [422, "PARTY_MERGE_SAME", /two different parties/],
      [422, "PARTY_MERGE_KIND_MISMATCH", /same kind|own kind/],
      [422, "PARTY_MERGE_ALREADY_MERGED", /already merged/],
      [422, "PARTY_MERGE_INACTIVE", /must be active/],
    ];
    for (const [status, code, re] of cases) {
      const p = mergeProblem(err(status, code));
      expect(p.message).toMatch(re);
      expect(p.message).not.toContain("PARTY_");
    }
  });

  it("offers a reload on a stale version and flags denied and the GSTIN tick", () => {
    expect(mergeProblem(err(409, "COMMON_VERSION_CONFLICT")).reload).toBe(true);
    expect(mergeProblem(err(403, "COMMON_PERMISSION_DENIED")).denied).toBe(true);
    expect(mergeProblem(err(422, "PARTY_MERGE_GSTIN_MISMATCH")).needsGstin).toBe(true);
  });

  it("keeps the user-ready text of a document clash and hides server errors", () => {
    expect(mergeProblem(err(422, "PARTY_MERGE_DOCUMENT_CLASH", "Both booked INV-1 in 2026-27.")).message).toBe("Both booked INV-1 in 2026-27.");
    expect(mergeProblem(err(500, "COMMON_INTERNAL_ERROR", "boom")).message).toBe("Couldn’t merge the parties.");
    expect(mergeProblem(new Error("x")).message).toBe("Couldn’t merge the parties.");
  });

  it("uses the first field error of a 400", () => {
    expect(mergeProblem(err(400, "COMMON_VALIDATION_FAILED", undefined, [{ field: "keepId", code: "X", message: "Choose the party to keep." }])).message).toBe("Choose the party to keep.");
  });
});
