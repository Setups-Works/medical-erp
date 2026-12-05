import { expect, test, type Page } from "@playwright/test";
import { signUpThroughForm } from "./fixtures";

/**
 * Stock reconciliation happy path (INV-12) on the MSW mocks: the status line and figures, the drift table with the
 * signed difference in words, the Differences / All batches view, Run check now (a result and a new line in Recent
 * checks), the clean, empty, many, error and failed-run states, the honest notes and the no-permission notice. Runs on
 * the counter-pc and phone projects. Seed: 8 batches, PCM-B2 is 2 above its ledger and CET-77 is 3 below.
 */
async function openReconciliation(page: Page) {
  await page.goto("/inventory/reconciliation/");
  await expect(page.getByRole("heading", { level: 1, name: "Stock reconciliation" })).toBeVisible();
}

const rows = (page: Page) => page.getByTestId("drift-list").locator("li");
const runs = (page: Page) => page.getByTestId("run-row");

test.describe("stock reconciliation", () => {
  test("owner sees the status, the figures and the batches that differ, worded", async ({ page }) => {
    await signUpThroughForm(page);
    await openReconciliation(page);
    await expect(page.getByTestId("recon-status")).toContainText("2 batches differ from their ledger.");
    await expect(page.getByTestId("report-figures")).toContainText("Batches checked");
    await expect(page.getByTestId("report-figures")).toContainText("8");
    await expect(page.getByTestId("report-figures")).toContainText("Drift found"); // the last check's status
    await expect(rows(page)).toHaveCount(2);
    const more = rows(page).filter({ hasText: "PCM-B2" });
    await expect(more).toContainText("+2");
    await expect(more).toContainText("System shows more than the ledger");
    const less = rows(page).filter({ hasText: "CET-77" });
    await expect(less).toContainText("−3");
    await expect(less).toContainText("System shows less than the ledger");

    await expect(page.getByTestId("recon-notes")).toContainText("needs stock count, which is not built yet");
    await expect(page.getByTestId("recon-notes")).toContainText("never changes a balance");
    await expect(page.getByTestId("recon-notes")).toContainText("every night");
    await expect(runs(page)).toHaveCount(2);
    await expect(runs(page).first()).toContainText("Nightly check");
  });

  test("All batches shows the ones that match too", async ({ page }) => {
    await signUpThroughForm(page);
    await openReconciliation(page);
    await page.getByRole("radio", { name: "All batches" }).click();
    await expect(rows(page)).toHaveCount(8);
    await expect(rows(page).filter({ hasText: "AMX-01" })).toContainText("Matches the ledger");
    await page.getByRole("radio", { name: "Differences" }).click();
    await expect(rows(page)).toHaveCount(2);
  });

  test("Run check now records a run and says the result", async ({ page }) => {
    await signUpThroughForm(page);
    await openReconciliation(page);
    await page.getByTestId("run-check").click();
    await expect(page.getByText("Check finished: 2 batches differ from their ledger.")).toBeVisible();
    await expect(runs(page)).toHaveCount(3);
    await expect(runs(page).first()).toContainText("Run by Test Owner");
    await expect(runs(page).first()).toContainText("Drift found");
  });

  test("with no drift the status says so and the table is empty", async ({ page }) => {
    await signUpThroughForm(page);
    await page.evaluate(() => sessionStorage.setItem("meno.mock.reconciliation", "clean"));
    await openReconciliation(page);
    await expect(page.getByTestId("recon-status")).toContainText("No drift: every batch balance matches its ledger.");
    await expect(page.getByText("No batch differs from its ledger.")).toBeVisible();
    await page.getByTestId("run-check").click();
    await expect(page.getByText("Check finished: no drift.")).toBeVisible();
    await expect(runs(page).first()).toContainText("No drift");
  });

  test("a tenant with no batches has nothing to check and no recent checks", async ({ page }) => {
    await signUpThroughForm(page);
    await page.evaluate(() => sessionStorage.setItem("meno.mock.reconciliation", "empty"));
    await openReconciliation(page);
    await expect(page.getByTestId("no-checks")).toContainText("No check has been recorded yet");
    await page.getByRole("radio", { name: "All batches" }).click();
    await expect(page.getByText("No batches to check yet.")).toBeVisible();
  });

  test("a long list pages on the server", async ({ page }) => {
    await signUpThroughForm(page);
    await page.evaluate(() => sessionStorage.setItem("meno.mock.reconciliation", "many"));
    await openReconciliation(page);
    await expect(rows(page)).toHaveCount(25);
    await expect(page.getByText("Showing 1–25 of 60")).toBeVisible();
    await page.getByRole("button", { name: "Next", exact: true }).click();
    await expect(page.getByText("Showing 26–50 of 60")).toBeVisible();
  });

  test("a failed load shows a friendly error and Try again recovers; a failed run says so", async ({ page }) => {
    await signUpThroughForm(page);
    await page.evaluate(() => sessionStorage.setItem("meno.mock.reconciliation", "error"));
    await openReconciliation(page).catch(() => undefined);
    await expect(page.getByText("Something went wrong on our side. Try again in a moment.").first()).toBeVisible({ timeout: 15_000 });
    await page.evaluate(() => sessionStorage.setItem("meno.mock.reconciliation", "run-error"));
    await page.getByTestId("recon-retry").click();
    await expect(rows(page)).toHaveCount(2);
    await page.reload(); // the Recent checks list asks again too
    await expect(runs(page)).toHaveCount(2);
    await page.getByTestId("run-check").click();
    await expect(page.getByTestId("run-error")).toContainText("Something went wrong on our side.");
    await expect(runs(page)).toHaveCount(2);
  });

  test("the keyboard runs the check and moves between the views", async ({ page }) => {
    await signUpThroughForm(page);
    await openReconciliation(page);
    await page.getByTestId("run-check").focus();
    await page.keyboard.press("Enter");
    await expect(runs(page)).toHaveCount(3);
    await page.getByRole("radio", { name: "Differences" }).focus();
    await page.keyboard.press("ArrowRight");
    await expect(page.getByRole("radio", { name: "All batches" })).toBeChecked();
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
    await page.goto("/inventory/reconciliation/");
    await expect(page.getByText("You don’t have permission to see stock reconciliation.")).toBeVisible();
    await expect(page.getByTestId("drift-list")).toBeHidden();
    await expect(page.getByTestId("run-check")).toBeHidden();
  });
});
