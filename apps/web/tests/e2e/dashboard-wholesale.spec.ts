import { expect, test } from "@playwright/test";
import { signUpThroughForm } from "./fixtures";

/** Wholesale dashboard (/dashboard/wholesale, DSH-03) on the MSW mocks. Runs on the counter-pc and phone projects. */
test.describe("wholesale dashboard", () => {
  test("owner sees sales, receivables, credit breaches, salesmen and what is not available yet", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto("/dashboard/wholesale/");
    await expect(page.getByRole("heading", { level: 1, name: "Wholesale dashboard" })).toBeVisible();
    await expect(page.getByTestId("tile-BILLS_TODAY")).toContainText("4");
    await expect(page.getByTestId("tile-RECEIVABLES")).toContainText("2,580.00");
    await expect(page.getByTestId("tile-CREDIT_LIMIT_BREACHES")).toContainText("1");
    await expect(page.getByTestId("tile-ORDERS_BY_STATUS")).toContainText("Not available yet");
    await expect(page.getByTestId("tile-ORDERS_BY_STATUS")).toContainText("WHS-01");
    await expect(page.getByTestId("tile-DISPATCH")).toContainText("WHS-05");

    const receivables = page.getByTestId("wholesale-receivables");
    await expect(receivables.getByTestId("receivables-total")).toContainText("2,580.00");
    await expect(receivables.getByTestId("receivables-overdue")).toContainText("200.00");
    await expect(receivables.getByTestId("receivables-ageing")).toContainText("Not yet due");
    await receivables.getByRole("link", { name: "Ravi Medicals" }).click();
    await expect(page).toHaveURL(/\/masters\/customers\/outstanding\/\?id=/, { timeout: 30_000 });
    await page.goBack();

    const breaches = page.getByTestId("wholesale-credit-breaches");
    await expect(breaches.getByTestId("breaches-over")).toHaveText("1");
    await expect(breaches.getByTestId("breaches-top")).toContainText("500.00 over");
    await expect(breaches.getByRole("link", { name: "Open credit limits" })).toHaveAttribute("href", /\/wholesale\/credit\/?$/);

    const salesmen = page.getByTestId("wholesale-salesmen");
    await expect(salesmen.getByTestId("salesmen-list")).toContainText("Arun");
    await expect(salesmen.getByTestId("salesmen-list")).toContainText("No salesman assigned");
    await expect(page.getByTestId("wholesale-orders")).toHaveCount(0);
  });

  test("a business with nothing yet sees zeros and empty states", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto("/dashboard/wholesale/");
    await page.evaluate(() => sessionStorage.setItem("meno.mock.wholesale", "empty"));
    await page.reload();
    await expect(page.getByTestId("receivables-total")).toContainText("0.00");
    await expect(page.getByText("No customer owes you anything.")).toBeVisible();
    await expect(page.getByText("No customer is over their credit limit.")).toBeVisible();
    await expect(page.getByText("No wholesale sales this month.").first()).toBeVisible();
  });

  test("without the outstanding permission the receivables and credit sections are hidden", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto("/dashboard/wholesale/");
    await page.evaluate(() => sessionStorage.setItem("meno.mock.wholesale", "limited"));
    await page.reload();
    await expect(page.getByTestId("tile-BILLS_TODAY")).toBeVisible();
    await expect(page.getByTestId("tile-RECEIVABLES")).toHaveCount(0);
    await expect(page.getByTestId("wholesale-receivables")).toHaveCount(0);
    await expect(page.getByTestId("wholesale-credit-breaches")).toHaveCount(0);
    await expect(page.getByTestId("wholesale-salesmen")).toBeVisible();
  });

  test("orders and dispatch show their counts once those pages provide them", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto("/dashboard/wholesale/");
    await page.evaluate(() => sessionStorage.setItem("meno.mock.wholesale", "orders"));
    await page.reload();
    await expect(page.getByTestId("tile-ORDERS_BY_STATUS")).toContainText("6");
    await expect(page.getByTestId("wholesale-orders")).toContainText("Packed");
    await expect(page.getByTestId("wholesale-dispatch")).toContainText("To dispatch");
  });
});
