import { expect, test } from "@playwright/test";
import { signUpThroughForm } from "./fixtures";

/** Branch comparison (/reports/branches, RPT-10) on the MSW mocks. Runs on counter-pc and phone. */
test.describe("branch comparison report", () => {
  test("lists each branch with the total, takes the period from the address and downloads it", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto("/reports/branches/?from=2026-12-01&to=2026-12-10");
    await expect(page.getByRole("heading", { level: 1, name: "Branch comparison" })).toBeVisible();
    await expect(page.getByText("01 Dec 2026 to 10 Dec 2026")).toBeVisible();
    await expect(page.getByTestId("branch-report")).toContainText("Anna Nagar shop");
    await expect(page.getByTestId("branch-report")).toContainText("All branches");
    await expect(page.getByTestId("branch-report")).toContainText("Not known");

    const download = page.waitForEvent("download");
    await page.getByTestId("branch-report-export").click();
    expect((await download).suggestedFilename()).toContain("branch-comparison");
    expect(await page.evaluate(() => document.documentElement.scrollWidth - document.documentElement.clientWidth)).toBeLessThanOrEqual(0);
  });

  test("says so when the figures can't be loaded", async ({ page }) => {
    await signUpThroughForm(page);
    await page.evaluate(() => sessionStorage.setItem("meno.mock.branchdashboard", "error"));
    await page.goto("/reports/branches/");
    await expect(page.getByTestId("branch-report-retry")).toBeVisible({ timeout: 20_000 });
  });
});
