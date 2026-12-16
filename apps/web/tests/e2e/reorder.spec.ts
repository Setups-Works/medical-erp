import { expect, test } from "@playwright/test";
import { signUpThroughForm } from "./fixtures";

/** Reorder management (/inventory/reorder, PUR-11, MKT-01) on the MSW mocks. Runs on the counter-pc and phone projects. */
test.describe("reorder management", () => {
  test("shows what to order and why, and keeps a short book", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto("/inventory/reorder/");
    await expect(page.getByRole("heading", { level: 1, name: "Reorder management" })).toBeVisible();
    const row = page.getByTestId("reorder-row");
    await expect(row).toContainText("Below minimum");
    await expect(row).toContainText("Sample Distributors");
    await expect(row.getByTestId("reorder-qty")).toHaveValue("46");
    await expect(page.getByTestId("reorder-order")).toBeDisabled();
    await row.getByRole("checkbox").check();
    await expect(page.getByTestId("reorder-order")).toContainText("Make 1 purchase order for 1");

    // A bad quantity can't be ordered.
    await row.getByTestId("reorder-qty").fill("1.2345");
    await expect(page.getByTestId("reorder-order")).toBeDisabled();

    await page.getByRole("tab", { name: "Short book" }).click();
    await expect(page.getByText("The short book is empty.")).toBeVisible();
    await page.getByTestId("short-book-add").click();
    await expect(page.getByText("Choose a medicine.")).toBeVisible();
    await page.getByTestId("short-book-picker-search").fill("para");
    await page.getByTestId("short-book-picker-results").getByRole("button").first().click();
    await page.getByTestId("short-book-qty").fill("5");
    await page.getByTestId("short-book-add").click();
    await expect(page.getByTestId("short-book-row")).toContainText("Qty 5");
    await page.getByRole("button", { name: /^Close / }).click();
    await expect(page.getByText("The short book is empty.")).toBeVisible();
  });
});
