import { describe, expect, it } from "vitest";
import { emailLayout, emailTemplateDraft } from "../src/emailTemplates";

const schema = emailTemplateDraft({
  hasButton: true,
  variables: [
    { name: "name", label: "Person's name", required: false },
    { name: "key", label: "License key", required: true },
  ],
});
const good = { subject: "Hi {{name}}", heading: "Hello", body: "Your key is {{ key }}.", buttonLabel: "Open" };
const messages = (v: unknown) => schema.safeParse(v).error?.issues.map((i) => `${i.path.join(".")}: ${i.message}`) ?? [];

describe("emailTemplateDraft", () => {
  it("takes known values, spaces inside the brackets included", () => expect(messages(good)).toEqual([]));
  it("refuses an unknown value", () => expect(messages({ ...good, subject: "Hi {{who}}" })).toEqual(["subject: This email has no value called {{who}}."]));
  it("refuses half a placeholder", () => expect(messages({ ...good, heading: "Hi {{name}" })[0]).toMatch(/^heading: Write values like/));
  it("keeps the required value", () => expect(messages({ ...good, body: "Your key is ready." })).toEqual(["body: Keep {{key}} in the message: License key."]));
  it("needs a button label only when the email has a button", () => {
    expect(messages({ ...good, buttonLabel: "" })).toEqual(["buttonLabel: Use 2 to 40 characters."]);
    expect(emailTemplateDraft({ hasButton: false, variables: [] }).safeParse({ ...good, subject: "Hello", body: "A long message", buttonLabel: "" }).success).toBe(true);
  });
  it("reads a blank support address as none", () => {
    expect(emailLayout.parse({ footerText: "Our footer", supportEmail: " " }).supportEmail).toBeNull();
    expect(emailLayout.safeParse({ footerText: "Our footer", supportEmail: "nope" }).success).toBe(false);
  });
});
