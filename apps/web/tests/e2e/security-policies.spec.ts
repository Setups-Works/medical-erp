import { expect, test } from "@playwright/test";
import { signUpThroughForm } from "./fixtures";

/** Security policies (/admin/security; PLT-35, PLT-36) on the MSW mocks: the password and session rules, a passkey-only role, and the key rotation. Fake data only. */
test.describe("security policies", () => {
  test("saves the policies and rotates the keys", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto("/admin/security/");
    await expect(page.getByRole("heading", { level: 1, name: "Security policies" })).toBeVisible();
    await expect(page.getByTestId("sp-form")).toContainText("No policy is saved yet");
    await page.getByTestId("sp-length").fill("5");
    await page.getByTestId("sp-save").click();
    await expect(page.getByTestId("sp-form")).toContainText("Choose a minimum length from 8 to 128.");
    await page.getByTestId("sp-length").fill("12");
    await page.getByTestId("sp-upper").check();
    await page.getByTestId("sp-idle").fill("30");
    await page.getByTestId("sp-role-ADMIN").check();
    await page.getByTestId("sp-bind").check();
    await page.getByTestId("sp-save").click();
    await expect(page.getByTestId("sp-form")).not.toContainText("No policy is saved yet");

    await page.getByTestId("sp-tab-data").click();
    await expect(page.getByTestId("sp-rotation-due")).toBeVisible();
    await expect(page.getByTestId("sp-vaults")).toContainText("PAN of customers and suppliers");
    await page.getByTestId("sp-rotate").click();
    await expect(page.getByTestId("sp-history")).toContainText("2 moved");
    await expect(page.getByTestId("sp-rotation-due")).toHaveCount(0);
    expect(await page.evaluate(() => document.documentElement.scrollWidth - document.documentElement.clientWidth)).toBeLessThanOrEqual(0);
  });
});
