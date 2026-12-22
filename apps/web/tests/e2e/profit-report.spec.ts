import { expect, test } from "@playwright/test";
import { signUpThroughForm } from "./fixtures";

/** Profit report (RPT-06, ANX-01) on the MSW mocks. */
test.describe("profit report", () => {
  test("owner sees the empty state, then margin and rate differences", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto("/reports/profit/");
    await expect(page.getByRole("heading", { level: 1, name: "Profit report" })).toBeVisible();
    await expect(page.getByText("Nothing has been sold yet.")).toBeVisible();

    await page.evaluate(() => sessionStorage.setItem("meno.mock.profit", "sample"));
    await page.goto("/reports/profit/");
    await expect(page.getByText("Paracetamol 500").filter({ visible: true }).first()).toBeVisible();
    await page.getByRole("radio", { name: "Rate differences", exact: true }).click();
    await expect(page.getByText("Paracetamol 500").filter({ visible: true }).first()).toBeVisible();
  });
});
