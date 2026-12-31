import { describe, expect, it } from "vitest";
import { ApiError } from "@marunthagam/api-client";
import { creditNoteActionLabel, isCreditNoteDateRangeError, salesCreditNoteErrorMessage, settleText } from "@/features/returns/salesCreditNoteUtils";
import { returnStatus } from "@/features/returns/utils";

describe("returnStatus on a credit note", () => {
  it("says the three statuses in words", () => {
    expect(returnStatus("DRAFT").label).toBe("Draft");
    expect(returnStatus("POSTED")).toEqual({ label: "Posted", tint: "green" });
    expect(returnStatus("CANCELLED")).toEqual({ label: "Cancelled", tint: "red" });
  });
});

describe("settleText", () => {
  it("shows the API's label and says Not decided while there is none", () => {
    expect(settleText("Refund")).toBe("Refund");
    expect(settleText(" Use on future bills ")).toBe("Use on future bills");
    expect(settleText(null)).toBe("Not decided");
    expect(settleText("  ")).toBe("Not decided");
    expect(settleText(undefined)).toBe("Not decided");
  });
});

describe("creditNoteActionLabel", () => {
  it("labels the actions and falls back for a new one", () => {
    expect(creditNoteActionLabel("NEW_CREDIT_NOTE")).toBe("New credit note");
    expect(creditNoteActionLabel("REFUND")).toBe("Refund");
    expect(creditNoteActionLabel("ADJUST_OUTSTANDING")).toBe("Adjust against outstanding");
    expect(creditNoteActionLabel("CARRY_FORWARD")).toBe("Use on future bills");
    expect(creditNoteActionLabel("SEND_EMAIL")).toBe("Send email");
    expect(creditNoteActionLabel(undefined)).toBe("Action");
  });
});

describe("errors", () => {
  const err = (status: number, code: string, detail: string) => new ApiError(status, { code, detail });
  it("shows the server's own words for RETURNS_CREDIT_NOTE_ codes", () => {
    expect(salesCreditNoteErrorMessage(err(400, "RETURNS_CREDIT_NOTE_SETTLE_MODE_INVALID", "Choose a settlement from the list."), "x")).toBe("Choose a settlement from the list.");
  });
  it("uses the shared wording for server errors", () => {
    expect(salesCreditNoteErrorMessage(err(500, "HTTP_500", "boom"), "x")).toBe("Something went wrong on our side. Try again in a moment.");
    expect(salesCreditNoteErrorMessage(new Error("nope"), "Couldn't load.")).toBe("Couldn't load.");
  });
  it("tells a bad period from a failed load", () => {
    expect(isCreditNoteDateRangeError(err(400, "RETURNS_CREDIT_NOTE_DATE_RANGE_INVALID", "x"))).toBe(true);
    expect(isCreditNoteDateRangeError(err(500, "HTTP_500", "x"))).toBe(false);
    expect(isCreditNoteDateRangeError(null)).toBe(false);
  });
});
