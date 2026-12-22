import { expect, test } from "@playwright/test";
import { signUpThroughForm } from "./fixtures";

/** Owner digest (/admin/notifications/digest, NTF-07) on the MSW mocks: today's preview, validation, save, send now and the log. Fake data only. */
test.describe("owner digest", () => {
  test("sets up the digest, previews it and sends it now", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto("/admin/notifications/digest/");
    await expect(page.getByRole("heading", { level: 1, name: "Owner digest" })).toBeVisible();
    await expect(page.getByTestId("digest-line-SALES")).toContainText("Sales");
    await expect(page.getByTestId("digest-send")).toBeDisabled();
    await page.getByTestId("digest-enabled").check();
    await page.getByTestId("digest-save").click();
    await expect(page.getByTestId("digest-settings")).toContainText("Add at least one address or number");
    await page.getByTestId("digest-email-to").fill("nope");
    await page.getByTestId("digest-save").click();
    await expect(page.getByTestId("digest-settings")).toContainText("Enter valid email addresses.");
    await page.getByTestId("digest-email-to").fill("boss@firm.test");
    await page.getByTestId("digest-save").click();
    await expect(page.getByTestId("digest-send")).toBeEnabled();
    await page.getByTestId("digest-send").click();
    await expect(page.getByTestId("digest-run-table")).toContainText("Sent");
    expect(await page.evaluate(() => document.documentElement.scrollWidth - document.documentElement.clientWidth)).toBeLessThanOrEqual(0);
  });
});
