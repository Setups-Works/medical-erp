import { expect, test } from "@playwright/test";
import { signUpThroughForm } from "./fixtures";

/** Sales report (RPT-02, ANX-06, ANX-07) on the MSW mocks. Runs on the counter-pc and phone projects. */
test.describe("sales report", () => {
  test("owner sees the empty state, then every register", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto("/reports/sales/");
    await expect(page.getByRole("heading", { level: 1, name: "Sales report" })).toBeVisible();
    await expect(page.getByText("Nothing to show yet.")).toBeVisible();

    await page.evaluate(() => sessionStorage.setItem("meno.mock.salesregister", "sample"));
    await page.goto("/reports/sales/");
    for (const [view, text] of [["Month", "2026-12"], ["Bills", "INV-1"], ["Customers", "Ravi Medicals"], ["Doctors", "Dr Anand"], ["Branches", "Main shop"], ["POS shifts", "Still open"], ["Sales returns", "CN-1"], ["Trends", "2026-11"]] as const) {
      await page.getByRole("radio", { name: view, exact: true }).click();
      await expect(page.getByText(text).filter({ visible: true }).first()).toBeVisible();
    }
  });

  test("a failed load shows a friendly error and Try again recovers", async ({ page }) => {
    await signUpThroughForm(page);
    await page.evaluate(() => sessionStorage.setItem("meno.mock.salesregister", "error"));
    await page.goto("/reports/sales/");
    await expect(page.getByText(/Something went wrong on our side/)).toBeVisible({ timeout: 15_000 });
    await page.evaluate(() => sessionStorage.removeItem("meno.mock.salesregister"));
    await page.getByTestId("sales-report-retry").click();
    await expect(page.getByTestId("sales-report")).toBeVisible();
  });

  test("arrow keys switch the register", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto("/reports/sales/");
    await page.getByRole("radio", { name: "Day", exact: true }).focus();
    await page.keyboard.press("ArrowRight");
    await expect(page.getByRole("radio", { name: "Month", exact: true })).toBeChecked();
  });
});
