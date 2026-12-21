import { expect, test } from "@playwright/test";
import { signUpThroughForm } from "./fixtures";

test.describe("new sales invoice", () => {
  test("opens as a real form and has print, tax and line controls", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto("/sales/invoices/new");
    await expect(page.getByRole("heading", { level: 1, name: "New sales invoice" })).toBeVisible();
    await expect(page.getByText("Composition scheme — bill of supply (OFF by default)")).toBeVisible();
    await expect(page.getByText("TCS %")).toBeVisible();
    await expect(page.getByText("TDS %")).toBeVisible();
    await expect(page.getByText("Pharmacist on duty")).toBeVisible();
    await expect(page.getByRole("button", { name: "Add line" })).toBeVisible();
  });

  test("works at 375 px and rejects an incomplete submit", async ({ page }) => {
    await page.setViewportSize({ width: 375, height: 812 });
    await signUpThroughForm(page);
    await page.goto("/sales/invoices/new");
    await page.getByRole("button", { name: "Create and post" }).click();
    await expect(page.getByText("Choose a branch.")).toBeVisible();
  });
});
