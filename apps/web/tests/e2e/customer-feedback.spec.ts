import { expect, test } from "@playwright/test";
import { signUpThroughForm } from "./fixtures";

/** Customer feedback (/crm/feedback and the public /feedback link; ENG-02) on the MSW mocks. Fake data only. */
test.describe("customer feedback", () => {
  test("staff read it, follow up and switch the link on", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto("/crm/feedback/");
    await expect(page.getByRole("heading", { level: 1, name: "Customer feedback" })).toBeVisible();
    await expect(page.getByTestId("fb-summary")).toContainText("2.0");
    await expect(page.getByTestId("fb-list")).toContainText("Long wait at the counter");
    await page.getByTestId("fb-follow").first().click();
    await page.getByTestId("fb-note").fill("Called the customer");
    await page.getByTestId("fb-save").click();
    await expect(page.getByTestId("fb-list")).toContainText("Called the customer");
    await page.getByTestId("fb-enabled").check();
    await page.getByTestId("fb-settings-save").click();
    await expect(page.getByTestId("fb-settings")).toContainText("Name the approved template");
    await page.getByTestId("fb-template").fill("bill_with_feedback");
    await page.getByTestId("fb-settings-save").click();
    await expect(page.getByTestId("fb-settings")).not.toContainText("Name the approved template");
    expect(await page.evaluate(() => document.documentElement.scrollWidth - document.documentElement.clientWidth)).toBeLessThanOrEqual(0);
  });

  test("a customer answers from the link without signing in", async ({ page }) => {
    await page.goto(`/feedback/?t=${"a".repeat(32)}`);
    await expect(page.getByTestId("fbp-card")).toContainText("E2E Medicals");
    await page.getByTestId("fbp-send").click();
    await expect(page.getByTestId("fbp-card")).toContainText("Choose a rating.");
    await page.getByTestId("fbp-rate-4").click();
    await page.getByTestId("fbp-comment").fill("Quick and polite");
    await page.getByTestId("fbp-send").click();
    await expect(page.getByTestId("fbp-thanks")).toBeVisible();
    expect(await page.evaluate(() => document.documentElement.scrollWidth - document.documentElement.clientWidth)).toBeLessThanOrEqual(0);
  });
});
