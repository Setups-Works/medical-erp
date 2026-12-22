import { expect, test, type Page } from "@playwright/test";
import { signUpThroughForm } from "./fixtures";

/**
 * Purchase history (RPT-03, /reports/purchase) on the MSW mocks: empty by default (the mock report is not fed by
 * entered invoices), a sample set with a reversed invoice, the status and search filters, the By medicine view, the
 * error state with Try again, and the denied state. Runs on the counter-pc and phone projects. The rows are synthetic.
 */
const useMock = (page: Page, value: string) => page.evaluate((v) => sessionStorage.setItem("meno.mock.purchasereport", v), value);

test.describe("purchase history", () => {
  test("empty: says no invoices have been entered", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto("/reports/purchase/");
    await expect(page.getByRole("heading", { level: 1, name: "Purchase history" })).toBeVisible();
    await expect(page.getByText("No purchase invoices have been entered yet.")).toBeVisible();
    // The empty list keeps its test id; it has no rows and no links.
    await expect(page.getByTestId("purchase-invoices").locator("li, tr, a")).toHaveCount(0);
    await expect(page.getByTestId("report-figures")).toContainText("₹0.00");
    await expect(page.getByTestId("report-figures")).toContainText("Posted invoices");
    await page.getByRole("radio", { name: "By medicine" }).click();
    await expect(page.getByText("Nothing has been bought yet.")).toBeVisible();
  });

  test("sample data shows the totals and rows, the reversed one listed but not counted", async ({ page }) => {
    await signUpThroughForm(page);
    await useMock(page, "sample");
    await page.goto("/reports/purchase/");
    const figures = page.getByTestId("report-figures");
    await expect(figures).toContainText("₹3,000.00");
    await expect(figures).toContainText("₹150.00");
    await expect(figures).toContainText("₹3,150.00");
    const list = page.getByTestId("purchase-invoices");
    await expect(list.locator("li")).toHaveCount(3);
    await expect(list).toContainText("PI/26-27/000003");
    await expect(list).toContainText("Reversed");
    await expect(list).toContainText("Sample Wholesale Co");
    await expect(list).toContainText("SD-0871");
  });

  test("status and search filters narrow the invoices; By medicine lists what was bought", async ({ page }) => {
    await signUpThroughForm(page);
    await useMock(page, "sample");
    await page.goto("/reports/purchase/");
    const list = page.getByTestId("purchase-invoices");
    await expect(list.locator("li")).toHaveCount(3);

    await page.getByRole("radio", { name: "Reversed" }).click();
    await expect(list.locator("li")).toHaveCount(1);
    await expect(list).toContainText("PI/26-27/000003");
    await page.getByRole("button", { name: "Clear filters" }).click();
    await expect(list.locator("li")).toHaveCount(3);

    await page.getByTestId("purchase-search").fill("S");
    await expect(page.getByText("Type at least 2 letters to search.")).toBeVisible();
    await page.getByTestId("purchase-search").fill("SD-08");
    await expect(list.locator("li")).toHaveCount(2);
    await page.getByTestId("purchase-search").fill("Wholesale");
    await expect(list.locator("li")).toHaveCount(1);
    await expect(list).toContainText("Sample Wholesale Co");

    await page.getByRole("radio", { name: "By medicine" }).click();
    const items = page.getByTestId("purchase-items");
    await expect(items).toContainText("Sample Paracetamol 500 mg Tablet");
    await expect(items).toContainText("30.000");
    await expect(items).toContainText("₹3,000.00");
  });

  test("a failed load shows a friendly error and Try again recovers", async ({ page }) => {
    await signUpThroughForm(page);
    await useMock(page, "error");
    await page.goto("/reports/purchase/");
    // The query retries a server error twice (about 3 s) before the error shows.
    await expect(page.getByText("Something went wrong on our side.")).toBeVisible({ timeout: 15_000 });
    await page.evaluate(() => sessionStorage.setItem("meno.mock.purchasereport", "sample"));
    await page.getByTestId("purchase-retry").click();
    await expect(page.getByTestId("purchase-invoices")).toBeVisible();
  });

  test("a person without the permission gets a friendly notice", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto("/invite?token=demo-invite");
    await page.getByLabel("Your name").fill("Test Cashier");
    await page.getByLabel("Mobile").fill("9876543299");
    await page.getByLabel(/^Password/).fill("e2e-pass-12345");
    await page.getByLabel("Type it again").fill("e2e-pass-12345");
    await page.getByRole("button", { name: "Join and sign in" }).click();
    // A cashier lands on the counter or the dashboard; either way they are signed in.
    await expect(page).toHaveURL(/\/(sales\/pos|dashboard)\/$/);
    await page.goto("/reports/purchase/");
    await expect(page.getByText("You don’t have permission to see purchase history.")).toBeVisible();
    await expect(page.getByTestId("purchase-invoices")).toBeHidden();
  });
});
