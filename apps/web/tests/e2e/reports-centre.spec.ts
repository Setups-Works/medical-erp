import { expect, test } from "@playwright/test";
import { signUpThroughForm } from "./fixtures";

/** Reports centre (RPT-13) on the MSW mocks. Runs on the counter-pc and phone projects. */
test.describe("reports centre", () => {
  test("owner sees the catalogue, stars a report and sees it under favourites", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto("/reports/");
    await expect(page.getByRole("heading", { level: 1, name: "Reports centre" })).toBeVisible();
    await expect(page.getByTestId("report-PURCHASE_HISTORY")).toBeVisible();
    await expect(page.getByTestId("report-AUDIT")).toBeVisible();
    await expect(page.getByTestId("reports-favourites")).toHaveCount(0);

    await page.getByTestId("report-STOCK-favourite").click();
    await expect(page.getByTestId("reports-favourites").getByText("Stock report")).toBeVisible();
    await page.getByTestId("reports-favourites").getByTestId("report-STOCK-favourite").click();
    await expect(page.getByTestId("reports-favourites")).toHaveCount(0);
  });

  test("opening a report puts it under recently opened", async ({ page }) => {
    await signUpThroughForm(page);
    const recentRequest = page.waitForResponse((response) => response.url().includes("/report-centre/recent/STOCK") && response.status() === 204);
    await page.goto("/reports/stock/");
    await expect(page.getByRole("heading", { level: 1 })).toBeVisible();
    await recentRequest;
    await page.goto("/reports/");
    await expect(page.getByTestId("reports-recent").getByText("Stock report")).toBeVisible();
  });

  test("owner saves a filter, opens it on the report, and deletes it", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto("/reports/");
    await expect(page.getByTestId("saved-filters-empty")).toBeVisible();

    // Nothing chosen: said plainly.
    await page.getByTestId("saved-filter-save").click();
    await expect(page.getByText("Choose a report.")).toBeVisible();

    await page.getByRole("combobox", { name: "Report" }).click();
    await page.getByRole("option", { name: "Purchase history" }).click();
    await page.getByTestId("saved-filter-name").fill("Cipla orders");
    await page.getByTestId("saved-filter-save").click();
    await expect(page.getByText("Choose at least one thing to filter by.")).toBeVisible();

    await page.getByTestId("saved-filter-search").fill("cipla");
    await page.getByTestId("saved-filter-save").click();
    const row = page.getByTestId("saved-filter-row");
    await expect(row).toHaveCount(1);
    await expect(row).toContainText("Purchase history");

    await row.getByRole("link", { name: "Cipla orders" }).click();
    await expect(page).toHaveURL(/\/reports\/purchase\/\?q=cipla/);

    await page.goto("/reports/");
    await page.getByTestId("saved-filter-row").getByTestId("saved-filter-delete").click();
    await expect(page.getByTestId("saved-filters-empty")).toBeVisible();
  });

  test("a failed load shows a friendly error and Try again recovers", async ({ page }) => {
    await signUpThroughForm(page);
    await page.evaluate(() => sessionStorage.setItem("meno.mock.reportcentre", "error"));
    await page.goto("/reports/");
    await expect(page.getByText(/Something went wrong on our side/)).toBeVisible({ timeout: 15_000 });
    await page.evaluate(() => sessionStorage.removeItem("meno.mock.reportcentre"));
    await page.getByTestId("reports-retry").click();
    await expect(page.getByTestId("report-PURCHASE_HISTORY")).toBeVisible();
  });

  test("the keyboard reaches a control on the page", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto("/reports/");
    await expect(page.getByTestId("reports-centre")).toBeVisible();
    await page.keyboard.press("Tab");
    const focused = await page.evaluate(() => document.activeElement?.tagName ?? "BODY");
    expect(focused).not.toBe("BODY");
  });
});
