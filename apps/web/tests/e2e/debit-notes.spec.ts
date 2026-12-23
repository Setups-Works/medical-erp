import { expect, test, type Page } from "@playwright/test";
import { signUpThroughForm } from "./fixtures";

/**
 * Supplier debit notes (RET-03, /purchase/debit-notes) on the MSW mocks: the empty list, two sample notes with filters
 * and the read-only drawer, a failed load with retry, and the phone and counter-PC widths. Synthetic data only.
 * Nothing here creates a note: raising one is not built.
 */
const setFlag = (page: Page, value: string) => page.evaluate((v) => sessionStorage.setItem("meno.mock.debitnotes", v), value);
const list = (page: Page) => page.locator('[data-testid="dn-table"], [data-testid="dn-list"]');

test.describe("debit notes", () => {
  test("an empty list says so and that raising a note is not built yet", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto("/purchase/debit-notes/");
    await expect(page.getByRole("heading", { level: 1, name: "Debit notes" })).toBeVisible();
    await expect(page.getByText("No debit notes yet.")).toBeVisible();
    await expect(page.getByTestId("dn-not-built")).toContainText("raised when a purchase return is posted");
  });

  test("sample notes list, filter and open a read-only drawer", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto("/purchase/debit-notes/");
    await setFlag(page, "sample");
    await page.reload();
    await expect(list(page)).toContainText("DN/26-27/900002");
    await expect(list(page)).toContainText("DN/26-27/900001");

    await page.getByRole("radio", { name: "Draft" }).click();
    await expect(list(page)).not.toContainText("DN/26-27/900002");
    await page.getByRole("radio", { name: "All" }).click();
    await page.getByTestId("dn-search").fill("example");
    await expect(list(page)).not.toContainText("DN/26-27/900002");
    await page.getByTestId("dn-search").fill("");

    await page.getByRole("button", { name: "Open DN/26-27/900002" }).click();
    const drawer = page.getByTestId("dn-drawer");
    await expect(drawer).toContainText("PR/26-27/900002");
    await expect(page.getByTestId("dn-drawer-total")).toContainText("1,172.00");
    await page.keyboard.press("Escape");
    await expect(drawer).toHaveCount(0);
  });

  test("a failed load says so and Try again recovers", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto("/purchase/debit-notes/");
    await setFlag(page, "error");
    await page.reload();
    await expect(page.getByTestId("dn-retry")).toBeVisible();
    await setFlag(page, "sample");
    await page.getByTestId("dn-retry").click();
    await expect(list(page)).toContainText("DN/26-27/900002");
  });

  for (const [name, size] of [["phone", { width: 375, height: 800 }], ["counter PC", { width: 1280, height: 800 }]] as const) {
    test(`fits on a ${name} without sideways scrolling`, async ({ page }) => {
      await page.setViewportSize(size);
      await signUpThroughForm(page);
      await page.goto("/purchase/debit-notes/");
      await setFlag(page, "sample");
      await page.reload();
      await expect(page.getByRole("button", { name: "Open DN/26-27/900002" })).toBeVisible();
      expect(await page.evaluate(() => document.documentElement.scrollWidth > document.documentElement.clientWidth)).toBe(false);
    });
  }
});
