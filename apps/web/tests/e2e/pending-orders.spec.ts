import { expect, test } from "@playwright/test";
import { signUpThroughForm } from "./fixtures";

/** Pending orders (/sales/orders?status=pending, WHS-02) on the MSW mocks: the pending list, the pick list with its shortfall, invoicing what is ready. Fake data only. */
test.describe("pending orders", () => {
  test("lists a pending order, shows the pick list with the shortfall and invoices what is ready", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto("/sales/orders/?status=pending");
    await expect(page.getByRole("heading", { level: 1, name: "Pending orders" })).toBeVisible();
    await expect(page.getByTestId("pend-list")).toContainText("Gamma Medicals");
    await page.getByTestId("pend-open").click();
    await expect(page.getByTestId("pick-rack")).toHaveText("Rack A-01");
    await expect(page.getByTestId("pick-short")).toContainText("6 not in stock");
    await page.getByTestId("pick-invoice").click();
    await expect(page.getByTestId("pick-error")).toContainText("Choose the pharmacist on duty.");
  });

  test("the order processing page is the same worklist under Wholesale", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto("/wholesale/orders/processing/");
    await expect(page.getByRole("heading", { level: 1, name: "Sales order processing" })).toBeVisible();
    await expect(page.getByTestId("pend-list")).toContainText("Gamma Medicals");
  });
});
