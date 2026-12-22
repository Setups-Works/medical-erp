import { expect, test } from "@playwright/test";
import { signUpThroughForm } from "./fixtures";

/** Fraud alerts (/reports/fraud-alerts, SEC-05) on the MSW mocks: the alert list, working a case with notes, and changing a rule's threshold. Fake data only. */
test.describe("fraud alerts", () => {
  test("works a case with notes and changes a rule", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto("/reports/fraud-alerts/");
    await expect(page.getByRole("heading", { level: 1, name: "Fraud alerts" })).toBeVisible();
    await expect(page.getByTestId("fraud-list")).toContainText("Cancelled bills");
    await page.getByTestId("fraud-list").getByText("Cancelled bills").first().click();
    await page.getByTestId("fraud-review").click();
    await expect(page.getByTestId("fraud-case")).toContainText("Write at least 3 characters");
    await page.getByTestId("fraud-note").fill("Asked Asha about the cancelled bills.");
    await page.getByTestId("fraud-review").click();
    await expect(page.getByTestId("fraud-notes")).toContainText("Asked Asha about the cancelled bills.");
    await page.getByTestId("fraud-note").fill("Her explanation holds; the customers returned the goods.");
    await page.getByTestId("fraud-dismiss").click();
    await expect(page.getByTestId("fraud-case")).toContainText("Dismissed");
    await page.keyboard.press("Escape");

    await page.getByTestId("fraud-tab-rules").click();
    await page.getByTestId("fraud-threshold-VOID").fill("0");
    await page.getByTestId("fraud-save-VOID").click();
    await expect(page.getByTestId("fraud-rule-VOID")).toContainText("Enter more than 0");
    await page.getByTestId("fraud-threshold-VOID").fill("8");
    await page.getByTestId("fraud-save-VOID").click();
    await expect(page.getByTestId("fraud-rule-VOID")).toContainText("On");
    expect(await page.evaluate(() => document.documentElement.scrollWidth - document.documentElement.clientWidth)).toBeLessThanOrEqual(0);
  });
});
