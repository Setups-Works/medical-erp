import { expect, test } from "@playwright/test";
import { signUpThroughForm } from "./fixtures";

/** Exception report (RPT-18) and group register (RPT-22) on the MSW mocks. */
test.describe("exception report and group register", () => {
  for (const [route, title, empty, found] of [
    ["exceptions", "Exception report", "No exceptions so far.", "Cancelled bill"],
    ["groups", "Group register", "Nothing was sold in this period.", "Analgesics"],
    ["payment-behaviour", "Payment behaviour", "No bills were paid in this period.", "Ravi Medicals"],
  ] as const) {
    test(`${title}: owner sees the empty state, then rows`, async ({ page }) => {
      await signUpThroughForm(page);
      await page.goto(`/reports/${route}/`);
      await expect(page.getByRole("heading", { level: 1, name: title })).toBeVisible();
      await expect(page.getByText(empty)).toBeVisible();

      await page.evaluate(() => sessionStorage.setItem("meno.mock.audits", "sample"));
      await page.goto(`/reports/${route}/`);
      await expect(page.getByText(found).filter({ visible: true }).first()).toBeVisible();
    });
  }

  test("reorder report: owner sees the purchase requirement", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto("/reports/reorder/");
    await expect(page.getByRole("heading", { level: 1, name: "Reorder report" })).toBeVisible();
    await expect(page.getByRole("link", { name: "Order from the suggestions" })).toBeVisible();
  });
});
