import { expect, test } from "@playwright/test";
import { signUpThroughForm } from "./fixtures";

/** Outstanding reports (RPT-07, RPT-17) on the MSW mocks. */
test.describe("outstanding reports", () => {
  test("receivables page, then the grouped report", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto("/reports/outstanding/");
    await expect(page.getByTestId("outstanding-reports")).toBeVisible();

    await page.evaluate(() => sessionStorage.setItem("meno.mock.outstandinggroups", "sample"));
    await page.goto("/reports/outstanding/by-area/");
    await expect(page.getByRole("heading", { level: 1, name: "Outstanding by area / route" })).toBeVisible();
    await expect(page.getByText("Madurai").filter({ visible: true }).first()).toBeVisible();
  });
});
