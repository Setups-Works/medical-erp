import { expect, test, type Page } from "@playwright/test";
import { signUpThroughForm } from "./fixtures";

/**
 * GST rate changes (GST-15) on the MSW mocks: the empty history, a preview that flags HSNs which can't take the change,
 * removing them, applying, the saved report, the field rules, the error state and the no-permission notice. Every
 * percentage and HSN code is a synthetic placeholder, not a real rate. Runs on the counter-pc and phone projects.
 */
async function openChanges(page: Page) {
  await page.goto("/gst/rate-changes/");
  await expect(page.getByRole("heading", { level: 1, name: "GST rate changes" })).toBeVisible();
}

const form = (page: Page) => page.getByTestId("rate-change-form");

async function startChange(page: Page, hsns: string) {
  await page.getByTestId("rate-change-add").click();
  await page.getByTestId("rate-change-hsns").fill(hsns);
  await form(page).getByRole("combobox", { name: "New tax rate" }).click();
  await page.getByRole("option", { name: "2.25% + 0.00% cess, from 01 Jan 2026" }).click();
}

test.describe("GST rate changes", () => {
  test("preview flags what can't change, then applying saves a change with its report", async ({ page }) => {
    await signUpThroughForm(page);
    await openChanges(page);
    await expect(page.getByText("No GST rate changes yet.")).toBeVisible();
    await expect(page.getByTestId("rate-change-rule-note")).toContainText("Rules to be confirmed with the CA");

    await startChange(page, "1234, 4321");
    await page.getByTestId("rate-change-preview-button").click();
    const lines = page.getByTestId("rate-change-preview-report").getByTestId("rate-change-line");
    await expect(lines).toHaveCount(2);
    await expect(lines.filter({ hasText: "1234" })).toContainText("Already this rate");
    await expect(lines.filter({ hasText: "1234" })).toContainText("3 medicines");
    await expect(lines.filter({ hasText: "4321" })).toContainText("New rate");
    await expect(lines.filter({ hasText: "4321" })).toContainText("No rate → 2.25%");
    await expect(page.getByTestId("rate-change-apply")).toBeHidden();

    await page.getByTestId("rate-change-remove-refused").click();
    await expect(page.getByTestId("rate-change-hsns")).toHaveValue("4321");
    await page.getByTestId("rate-change-preview-button").click();
    await expect(page.getByTestId("rate-change-preview-report").getByTestId("rate-change-line")).toHaveCount(1);
    await page.getByTestId("rate-change-apply").click();
    await expect(page.getByTestId("rate-change-form")).toBeHidden();

    const rows = page.getByTestId("rate-change-list").locator("li");
    await expect(rows).toHaveCount(1);
    await expect(rows.first()).toContainText("1 HSN code");
    await expect(rows.first()).toContainText("2.25%");
    await rows.first().getByRole("button").first().click();
    await expect(page.getByTestId("rate-change-detail")).toContainText("4321");
    await expect(page.getByTestId("rate-change-detail")).toContainText("New rate");
  });

  test("the HSN list is checked before anything is sent", async ({ page }) => {
    await signUpThroughForm(page);
    await openChanges(page);
    await startChange(page, "1234 300");
    await page.getByTestId("rate-change-preview-button").click();
    await expect(page.getByText("300: Enter a 4, 6 or 8 digit HSN code.")).toBeVisible();
    await page.getByTestId("rate-change-hsns").fill("1234 1234");
    await page.getByTestId("rate-change-preview-button").click();
    await expect(page.getByText("HSN 1234 is in the list twice. Keep it once.")).toBeVisible();
    await page.keyboard.press("Escape");
    await expect(page.getByTestId("rate-change-form")).toBeHidden();
  });

  test("a failed load shows a friendly error and Try again recovers", async ({ page }) => {
    await signUpThroughForm(page);
    await page.evaluate(() => sessionStorage.setItem("meno.mock.rateChanges", "error"));
    await openChanges(page);
    await expect(page.getByText("Something went wrong on our side. Try again in a moment.")).toBeVisible({ timeout: 15_000 });
    await page.evaluate(() => sessionStorage.removeItem("meno.mock.rateChanges"));
    await page.getByTestId("rate-change-retry").click();
    await expect(page.getByText("No GST rate changes yet.")).toBeVisible();
  });

  test("a person without the permission gets a friendly notice", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto("/invite?token=demo-invite");
    await page.getByLabel("Your name").fill("Test Cashier");
    await page.getByLabel("Mobile").fill("9876543299");
    await page.getByLabel(/^Password/).fill("e2e-pass-12345");
    await page.getByLabel("Type it again").fill("e2e-pass-12345");
    await page.getByRole("button", { name: "Join and sign in" }).click();
    await expect(page).toHaveURL(/\/dashboard\/$/);
    await page.goto("/gst/rate-changes/");
    await expect(page.getByText("You don’t have permission to change GST rates.", { exact: false })).toBeVisible();
    await expect(page.getByTestId("rate-change-list")).toBeHidden();
  });
});
