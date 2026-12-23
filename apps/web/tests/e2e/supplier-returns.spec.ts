import { expect, test, type Page } from "@playwright/test";
import { signUpThroughForm } from "./fixtures";

/**
 * Supplier returns (RET-03, /purchase/returns) on the MSW mocks: the empty history, three sample returns with filters
 * and the read-only drawer, the supplier filter that Supplier details links to, a failed load with retry, a person
 * without the permission, and the phone and counter-PC widths. Suppliers and medicines are synthetic. Nothing here
 * creates a return: posting one is a later page.
 */
const setFlag = (page: Page, value: string | null) =>
  page.evaluate((v) => (v === null ? sessionStorage.removeItem("meno.mock.purchasereturns") : sessionStorage.setItem("meno.mock.purchasereturns", v)), value);

const list = (page: Page) => page.locator('[data-testid="ret-table"], [data-testid="ret-list"]');
const SUPPLIER_A = "00000000-0000-4000-8000-000000000a01";

test.describe("supplier returns", () => {
  test("an empty history says so and that posting a return is not built yet", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto("/purchase/returns/");
    await expect(page.getByRole("heading", { level: 1, name: "Supplier returns" })).toBeVisible();
    await expect(page.getByText("No returns to suppliers yet.")).toBeVisible();
    await expect(page.getByTestId("ret-not-built")).toContainText("A draft is a record only");
  });

  test("sample returns list, filter by status and reason, and open a read-only drawer", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto("/purchase/returns/");
    await setFlag(page, "sample");
    await page.reload();

    await expect(list(page)).toContainText("PR/26-27/900002");
    await expect(list(page)).toContainText("PR/26-27/900001");
    await expect(list(page)).toContainText("PR/26-27/900000");

    await page.getByRole("radio", { name: "Posted" }).click();
    await expect(list(page)).toContainText("PR/26-27/900002");
    await expect(list(page)).not.toContainText("PR/26-27/900001");
    await page.getByRole("radio", { name: "All" }).click();

    await page.getByTestId("ret-search").fill("example");
    await expect(list(page)).toContainText("PR/26-27/900001");
    await expect(list(page)).not.toContainText("PR/26-27/900002");
    await page.getByTestId("ret-search").fill("");

    await page.getByRole("button", { name: "Open PR/26-27/900002" }).click();
    const drawer = page.getByTestId("ret-drawer");
    await expect(drawer).toContainText("Amoxycillin 500 Capsule");
    await expect(drawer).toContainText("AMX-2301");
    await expect(drawer).toContainText("Paracetamol 650 Tablet");
    await expect(page.getByTestId("ret-drawer-total")).toContainText("1,180.00");
    await expect(page.getByRole("button", { name: /post|cancel return|edit/i })).toHaveCount(0);
    await page.keyboard.press("Escape");
    await expect(drawer).toHaveCount(0);
  });

  test("?supplier= shows one supplier's returns with a chip to clear it", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto("/purchase/returns/");
    await setFlag(page, "sample");
    await page.goto(`/purchase/returns/?supplier=${SUPPLIER_A}`);

    await expect(page.getByTestId("ret-supplier-chip")).toBeVisible();
    await expect(list(page)).toContainText("PR/26-27/900002");
    await expect(list(page)).not.toContainText("PR/26-27/900001");

    await page.getByTestId("ret-supplier-clear").click();
    await expect(page).toHaveURL(/\/purchase\/returns\/$/);
    await expect(page.getByTestId("ret-supplier-chip")).toHaveCount(0);
    await expect(list(page)).toContainText("PR/26-27/900001");
  });

  test("Supplier details links to that supplier's returns", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto("/masters/suppliers/");
    await page.getByRole("link", { name: "Sample Distributors" }).click();
    await page.getByTestId("supplier-returns-link").click();
    await expect(page).toHaveURL(/\/purchase\/returns\/\?supplier=/);
    await expect(page.getByTestId("ret-supplier-chip")).toContainText("Sample Distributors");
  });

  test("a failed load says so and Try again recovers", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto("/purchase/returns/");
    await setFlag(page, "error");
    await page.reload();
    await expect(page.getByTestId("ret-retry")).toBeVisible();
    await setFlag(page, "sample");
    await page.getByTestId("ret-retry").click();
    await expect(list(page)).toContainText("PR/26-27/900002");
  });

  test("a person without the permission sees a friendly message", async ({ page }) => {
    await page.goto("/invite?token=demo-invite");
    await page.getByLabel("Your name").fill("Test Cashier");
    await page.getByLabel("Mobile").fill("9876543299");
    await page.getByLabel(/^Password/).fill("e2e-pass-12345");
    await page.getByLabel("Type it again").fill("e2e-pass-12345");
    await page.getByRole("button", { name: "Join and sign in" }).click();
    await expect(page).toHaveURL(/\/dashboard\/$/);
    await page.goto("/purchase/returns/");
    await expect(page.getByTestId("ret-denied")).toContainText("You don’t have permission to see supplier returns.");
  });

  for (const [name, size] of [["phone", { width: 375, height: 800 }], ["counter PC", { width: 1280, height: 800 }]] as const) {
    test(`fits on a ${name} without sideways scrolling`, async ({ page }) => {
      await page.setViewportSize(size);
      await signUpThroughForm(page);
      await page.goto("/purchase/returns/");
      await setFlag(page, "sample");
      await page.reload();
      await expect(page.getByRole("button", { name: "Open PR/26-27/900002" })).toBeVisible();
      const overflow = await page.evaluate(() => document.documentElement.scrollWidth > document.documentElement.clientWidth);
      expect(overflow).toBe(false);
    });
  }
});
