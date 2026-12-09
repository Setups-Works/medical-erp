import { describe, expect, it } from "vitest";
import { EMAIL_ADDRESS_MESSAGE, EMAIL_SENDER_NAME_MESSAGE, emailReplyTo, emailSenderName, emailTestAddress } from "../src/emailNotifications";

describe("email sender name", () => {
  it("trims, and blank means none", () => {
    expect(emailSenderName.parse("  Green Cross Pharmacy ")).toBe("Green Cross Pharmacy");
    expect(emailSenderName.parse("   ")).toBeNull();
  });

  it("rejects too short, too long and header-breaking characters", () => {
    for (const bad of ["A", "x".repeat(61), "Shop <a@b.test>", "Shop, Inc", "me@shop", 'Say "hi"', "a;b", "a:b", "Line\nBreak"]) {
      expect(emailSenderName.safeParse(bad).error?.issues[0]?.message).toBe(EMAIL_SENDER_NAME_MESSAGE);
    }
    expect(emailSenderName.safeParse("x".repeat(60)).success).toBe(true);
  });
});

describe("email addresses", () => {
  it("reply-to is trimmed, lower-cased, and blank means none", () => {
    expect(emailReplyTo.parse(" Billing@GreenCross.test ")).toBe("billing@greencross.test");
    expect(emailReplyTo.parse("")).toBeNull();
  });

  it("rejects things that are not an address", () => {
    for (const bad of ["nope", "a@b", "a b@c.test", "@c.test", `${"a".repeat(250)}@c.test`]) {
      expect(emailReplyTo.safeParse(bad).error?.issues[0]?.message).toBe(EMAIL_ADDRESS_MESSAGE);
      expect(emailTestAddress.safeParse(bad).success).toBe(false);
    }
  });

  it("a test address is required", () => {
    expect(emailTestAddress.safeParse("").error?.issues[0]?.message).toBe("Enter an email address.");
    expect(emailTestAddress.parse("Owner@Shop.test")).toBe("owner@shop.test");
  });
});
