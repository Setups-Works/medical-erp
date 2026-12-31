import { describe, expect, it } from "vitest";
import { registrationLinkForm, registrationReasonForm } from "@marunthagam/validation";

describe("registration link form (PTY-33)", () => {
  it("needs who the link is for", () => {
    expect(registrationLinkForm.safeParse({ recipientName: "" }).success).toBe(false);
    expect(registrationLinkForm.safeParse({ recipientName: "Ravi Medicals" }).success).toBe(true);
  });
  it("an email is optional but must look like one", () => {
    expect(registrationLinkForm.safeParse({ recipientName: "A", recipientEmail: "" }).success).toBe(true);
    expect(registrationLinkForm.safeParse({ recipientName: "A", recipientEmail: "ravi@example.test" }).success).toBe(true);
    expect(registrationLinkForm.safeParse({ recipientName: "A", recipientEmail: "ravi" }).success).toBe(false);
  });
  it("keeps the note short and on one line", () => {
    expect(registrationLinkForm.safeParse({ recipientName: "A", note: "x".repeat(301) }).success).toBe(false);
    expect(registrationLinkForm.safeParse({ recipientName: "A", note: "a\nb" }).success).toBe(false);
  });
  it("a rejection needs a reason of 3 to 200 characters", () => {
    expect(registrationReasonForm.safeParse({ reason: "no" }).success).toBe(false);
    expect(registrationReasonForm.safeParse({ reason: "Licence doesn't match" }).success).toBe(true);
    expect(registrationReasonForm.safeParse({ reason: "x".repeat(201) }).success).toBe(false);
  });
});
