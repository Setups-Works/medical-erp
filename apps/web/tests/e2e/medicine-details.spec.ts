import { expect, test } from "@playwright/test";
import { signUpThroughForm } from "./fixtures";

/**
 * Medicine details happy path (CAT-20) on the MSW mocks: the owner opens a medicine from the list, sees its profile
 * and the sections that wait for inventory, changes a schedule from "Edit medicine" and finds the change in the
 * history. Synthetic medicines only.
 */
test.describe("medicine details", () => {
  test("owner opens a medicine and sees its change history", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto("/masters/items/");

    await page.getByRole("link", { name: "Pantoprazole 40 Tablet" }).click();
    await expect(page.getByRole("heading", { name: "Pantoprazole 40 Tablet" })).toBeVisible();
    await expect(page.getByTestId("item-details")).toContainText("Stock and batches");
    await expect(page.getByTestId("item-details")).toContainText("Substitutes");
    await expect(page.getByText("No changes recorded yet.")).toBeVisible();

    await page.getByTestId("item-edit-link").click();
    await page.getByRole("combobox", { name: "Schedule" }).click();
    await page.getByRole("option", { name: "Schedule H", exact: true }).click();
    await page.keyboard.press("Control+s");
    await expect(page.getByText("Saved.")).toBeVisible();

    await page.goBack();
    await expect(page.getByTestId("item-history")).toContainText("Schedule: empty → H");
  });

  test("Esc returns to the list", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto("/masters/items/");
    await page.getByRole("link", { name: "Pantoprazole 40 Tablet" }).click();
    await expect(page.getByTestId("item-details")).toBeVisible();
    await page.keyboard.press("Escape");
    await expect(page.getByRole("heading", { name: "Medicines" })).toBeVisible();
  });
});
