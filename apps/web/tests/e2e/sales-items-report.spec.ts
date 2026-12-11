import { expect, test } from "@playwright/test";
import { signUpThroughForm } from "./fixtures";

/** Item-wise sales (RPT-02) on the MSW mocks. Runs on the counter-pc and phone projects. */
test.describe("item-wise sales report", () => {
  test("owner sees the honest empty state, then medicines with a search", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto("/reports/sales/items/");
    await expect(page.getByRole("heading", { level: 1, name: "Item-wise sales" })).toBeVisible();
    await expect(page.getByText("Nothing has been sold yet.")).toBeVisible();

    await page.evaluate(() => sessionStorage.setItem("meno.mock.salesitems", "sample"));
    await page.goto("/reports/sales/items/");
    await expect(page.getByText("Paracetamol 500")).toBeVisible();
    await expect(page.getByText("Amoxicillin 250")).toBeVisible();

    await page.getByTestId("sales-items-search").fill("amox");
    await expect(page.getByText("Paracetamol 500")).toHaveCount(0);
    await expect(page.getByText("Amoxicillin 250")).toBeVisible();
    await page.getByTestId("sales-items-search").fill("a");
    await expect(page.getByText("Type at least 2 letters to search.")).toBeVisible();
  });

  test("a failed load shows a friendly error and Try again recovers", async ({ page }) => {
    await signUpThroughForm(page);
    await page.evaluate(() => sessionStorage.setItem("meno.mock.salesitems", "error"));
    await page.goto("/reports/sales/items/");
    await expect(page.getByText(/Something went wrong on our side/)).toBeVisible({ timeout: 15_000 });
    await page.evaluate(() => sessionStorage.removeItem("meno.mock.salesitems"));
    await page.getByTestId("sales-items-retry").click();
    await expect(page.getByTestId("sales-items")).toBeVisible();
  });

  test("the keyboard reaches a control on the page", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto("/reports/sales/items/");
    await expect(page.getByTestId("sales-items")).toBeVisible();
    await page.keyboard.press("Tab");
    const focused = await page.evaluate(() => document.activeElement?.tagName ?? "BODY");
    expect(focused).not.toBe("BODY");
  });
});
