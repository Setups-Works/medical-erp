import { describe, expect, it } from "vitest";
import {
  RETURN_INSPECTION_NOTE_MAX,
  RETURN_INSPECTION_NOTE_MESSAGE,
  RETURN_INSPECTION_RESULT_MESSAGE,
  RETURN_INSPECTION_SEARCH_MESSAGE,
  returnInspectionFilter,
  returnInspectionSave,
} from "../src/returnInspection";

const issues = (schema: { safeParse: (v: unknown) => { success: boolean; error?: { issues: { path: PropertyKey[]; message: string }[] } } }, v: unknown) => {
  const r = schema.safeParse(v);
  return r.success ? [] : (r.error?.issues ?? []).map((i) => `${i.path.join(".")}:${i.message}`);
};

describe("returnInspectionSave", () => {
  it("takes a result with or without a note", () => {
    expect(issues(returnInspectionSave, { result: "SALEABLE", note: "" })).toEqual([]);
    expect(issues(returnInspectionSave, { result: "DAMAGED", note: "Box crushed" })).toEqual([]);
  });
  it("needs a result, in the API's words", () => {
    expect(issues(returnInspectionSave, { result: "", note: "" })).toEqual([`result:${RETURN_INSPECTION_RESULT_MESSAGE}`]);
    expect(issues(returnInspectionSave, { result: "  ", note: "" })).toEqual([`result:${RETURN_INSPECTION_RESULT_MESSAGE}`]);
  });
  it("allows a note of 200 characters and refuses 201, after trimming", () => {
    expect(issues(returnInspectionSave, { result: "EXPIRED", note: "x".repeat(RETURN_INSPECTION_NOTE_MAX) })).toEqual([]);
    expect(issues(returnInspectionSave, { result: "EXPIRED", note: ` ${"x".repeat(RETURN_INSPECTION_NOTE_MAX)} ` })).toEqual([]);
    expect(issues(returnInspectionSave, { result: "EXPIRED", note: "x".repeat(RETURN_INSPECTION_NOTE_MAX + 1) })).toEqual([`note:${RETURN_INSPECTION_NOTE_MESSAGE}`]);
  });
  it("does not hard-code the results: the API's list decides", () => {
    expect(issues(returnInspectionSave, { result: "ANYTHING", note: "" })).toEqual([]);
  });
});

describe("returnInspectionFilter", () => {
  it("takes a blank search and 2+ letters, and refuses one letter", () => {
    expect(issues(returnInspectionFilter, { q: "" })).toEqual([]);
    expect(issues(returnInspectionFilter, { q: "  " })).toEqual([]);
    expect(issues(returnInspectionFilter, { q: "ab" })).toEqual([]);
    expect(issues(returnInspectionFilter, { q: " a " })).toEqual([`q:${RETURN_INSPECTION_SEARCH_MESSAGE}`]);
  });
});
