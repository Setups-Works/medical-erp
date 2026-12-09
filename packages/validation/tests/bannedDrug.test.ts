import { describe, expect, it } from "vitest";
import { BANNED_DRUG_MESSAGES as M, bannedDrugForm, bannedDrugLiftForm, type BannedDrugForm } from "../src/bannedDrug";

const day = (offset: number) => {
  const d = new Date();
  d.setDate(d.getDate() + offset);
  const pad = (n: number) => String(n).padStart(2, "0");
  return `${d.getFullYear()}-${pad(d.getMonth() + 1)}-${pad(d.getDate())}`;
};
const valid: BannedDrugForm = { kind: "BANNED", title: "Test combination", itemId: "", batchNo: "", referenceNo: "GSR 1(E)", notifiedOn: day(-1), sourceNote: "", reason: "" };
const errorsOf = (v: Partial<BannedDrugForm>) => {
  const r = bannedDrugForm.safeParse({ ...valid, ...v });
  return r.success ? {} : Object.fromEntries(r.error.issues.map((i) => [i.path.join("."), i.message]));
};

describe("banned / recalled drug form (CAT-12)", () => {
  it("accepts the minimum and tidies text", () => {
    expect(errorsOf({})).toEqual({});
    expect(bannedDrugForm.parse({ ...valid, title: "  Test   combo ", referenceNo: " GSR  2(E) " })).toMatchObject({ title: "Test combo", referenceNo: "GSR 2(E)" });
  });

  it("needs a kind, a name, a notice number and a notice date", () => {
    expect(errorsOf({ kind: "" as never })).toEqual({ kind: M.kind });
    expect(errorsOf({ title: "  " })).toEqual({ title: M.title });
    expect(errorsOf({ referenceNo: "" })).toEqual({ referenceNo: M.referenceNo });
    expect(errorsOf({ notifiedOn: "" })).toEqual({ notifiedOn: M.notifiedOn });
  });

  it("does not take a notice date in the future, today is fine", () => {
    expect(errorsOf({ notifiedOn: day(0) })).toEqual({});
    expect(errorsOf({ notifiedOn: day(1) })).toEqual({ notifiedOn: M.notifiedFuture });
  });

  it("takes a batch only for a recall", () => {
    expect(errorsOf({ kind: "RECALLED", batchNo: "B-1" })).toEqual({});
    expect(errorsOf({ kind: "BANNED", batchNo: "B-1" })).toEqual({ batchNo: M.batchOnlyForRecall });
  });

  it("checks lengths, control characters and the medicine id", () => {
    expect(errorsOf({ title: "x".repeat(201) })).toEqual({ title: M.titleLong });
    expect(errorsOf({ referenceNo: "x".repeat(101) })).toEqual({ referenceNo: M.referenceLong });
    expect(errorsOf({ sourceNote: "x".repeat(301) })).toEqual({ sourceNote: M.sourceLong });
    expect(errorsOf({ reason: "x".repeat(301) })).toEqual({ reason: M.reasonLong });
    expect(errorsOf({ kind: "RECALLED", batchNo: "x".repeat(41) })).toEqual({ batchNo: M.batchLong });
    expect(errorsOf({ title: "a\u0007b" })).toEqual({ title: M.control });
    expect(errorsOf({ itemId: "not-an-id" })).toHaveProperty("itemId");
    expect(errorsOf({ itemId: "00000000-0000-7000-8000-000000000001" })).toEqual({});
  });
});

describe("lift form", () => {
  const schema = bannedDrugLiftForm(day(-10));
  const errors = (v: { liftedOn: string; note: string }) => {
    const r = schema.safeParse(v);
    return r.success ? {} : Object.fromEntries(r.error.issues.map((i) => [i.path.join("."), i.message]));
  };

  it("needs a date between the notice and today, and a note of 3 to 200 characters", () => {
    expect(errors({ liftedOn: day(-10), note: "Court stay" })).toEqual({});
    expect(errors({ liftedOn: day(0), note: " Court   stay " })).toEqual({});
    expect(errors({ liftedOn: "", note: "Court stay" })).toEqual({ liftedOn: M.liftedOn });
    expect(errors({ liftedOn: day(1), note: "Court stay" })).toEqual({ liftedOn: M.liftedFuture });
    expect(errors({ liftedOn: day(-11), note: "Court stay" })).toEqual({ liftedOn: M.liftedBeforeNotice });
    expect(errors({ liftedOn: day(0), note: "ab" })).toEqual({ note: M.liftNote });
    expect(errors({ liftedOn: day(0), note: "x".repeat(201) })).toEqual({ note: M.liftNote });
  });
});
