import { expect, test, type Page } from "@playwright/test";
import { signUpThroughForm } from "./fixtures";

/**
 * Purchase invoices list (PUR-02, read only) on the MSW mocks: the honest empty state with no create button, sample
 * invoices (one per status, fake names) with money printed from the API text, the status and search filters, a failed load
 * with Try again and a person without the permission. Entering invoices is not built, so nothing can be created here.
 */
const list = (page: Page) => page.locator('[data-testid="pi-table"], [data-testid="pi-list"]');
const rowsOf = (page: Page) => page.locator('[data-testid="pi-table"] tbody tr, [data-testid="pi-row"]');
const setFlag = (page: Page, value: string | null) =>
  page.evaluate((v) => (v === null ? sessionStorage.removeItem("meno.mock.purchaseinvoices") : sessionStorage.setItem("meno.mock.purchaseinvoices", v)), value);

test.describe("purchase invoices", () => {
  test("an empty list says nothing has been entered and offers no create button", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto("/purchase/invoices/");
    await expect(page.getByRole("heading", { level: 1, name: "Purchase invoices" })).toBeVisible();
    await expect(page.getByText("No purchase invoices have been entered yet. Entering invoices is not built yet.")).toBeVisible();
    await expect(page.getByTestId("pi-not-built")).toContainText("Not built yet");
    await expect(page.getByRole("button", { name: /new purchase invoice/i })).toHaveCount(0);
    await expect(page.getByRole("link", { name: /new purchase invoice/i })).toHaveCount(0);
  });

  test("sample invoices show all three statuses and formatted totals", async ({ page }) => {
    await signUpThroughForm(page);
    await setFlag(page, "sample");
    await page.goto("/purchase/invoices/");
    await expect(rowsOf(page)).toHaveCount(3);
    const l = list(page);
    await expect(l.getByText("Draft", { exact: true })).toBeVisible();
    await expect(l.getByText("Posted", { exact: true })).toBeVisible();
    await expect(l.getByText("Reversed", { exact: true })).toBeVisible();
    await expect(l.getByText("PI/26-27/900002")).toBeVisible();
    await expect(l.getByText("Example Pharma Traders")).toBeVisible();
    await expect(l.getByText("₹13,826.96")).toBeVisible();
    await expect(l.getByText("₹12,345.50").first()).toBeVisible();
    await expect(l.getByText("₹1,481.46").first()).toBeVisible();
  });

  test("status and search filters narrow the list", async ({ page }) => {
    await signUpThroughForm(page);
    await setFlag(page, "sample");
    await page.goto("/purchase/invoices/");
    await expect(rowsOf(page)).toHaveCount(3);
    await page.getByRole("radio", { name: "Posted" }).click();
    await expect(rowsOf(page)).toHaveCount(1);
    await expect(list(page)).toContainText("PI/26-27/900002");
    await page.getByRole("radio", { name: "Reversed" }).click();
    await expect(rowsOf(page)).toHaveCount(1);
    await expect(list(page)).toContainText("PI/26-27/900001");
    await page.getByRole("radio", { name: "All" }).click();
    await expect(rowsOf(page)).toHaveCount(3);
    await page.getByTestId("pi-search").fill("zzzz");
    await expect(page.getByText("No purchase invoices match.")).toBeVisible();
    await page.getByTestId("pi-search").fill("ept-0457");
    await expect(rowsOf(page)).toHaveCount(1);
    await expect(list(page)).toContainText("Example Pharma Traders");
  });

  test("a failed load shows a friendly error and Try again", async ({ page }) => {
    await signUpThroughForm(page);
    await setFlag(page, "error");
    await page.goto("/purchase/invoices/");
    await expect(page.getByText("Something went wrong on our side. Try again in a moment.")).toBeVisible();
    await setFlag(page, null);
    await page.getByRole("button", { name: "Try again" }).click();
    await expect(page.getByText("No purchase invoices have been entered yet.")).toBeVisible();
  });

  test("a person without the permission is turned away", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto("/invite?token=demo-invite");
    await page.getByLabel("Your name").fill("Test Cashier");
    await page.getByLabel("Mobile").fill("9876543299");
    await page.getByLabel(/^Password/).fill("e2e-pass-12345");
    await page.getByLabel("Type it again").fill("e2e-pass-12345");
    await page.getByRole("button", { name: "Join and sign in" }).click();
    await expect(page).toHaveURL(/\/dashboard\/$/);
    await page.goto("/purchase/invoices/");
    await expect(page.getByTestId("pi-denied")).toContainText("You don’t have permission to see purchase invoices.");
  });
});
