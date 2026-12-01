import { expect, test } from "@playwright/test";
import { signUpThroughForm } from "./fixtures";

/**
 * Medicine categories happy path (CAT-06) on the MSW mocks: the owner adds a category and a sub-group, meets the
 * "name already used" answer, makes the sub-group inactive, and adds a cold-chain storage condition. Synthetic names.
 */
test.describe("medicine categories", () => {
  test("owner builds categories and a storage condition", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto("/masters/categories/");
    await expect(page.getByRole("heading", { name: "Medicine categories" })).toBeVisible();

    const categories = page.getByTestId("groups-category");
    await page.getByTestId("add-category").click();
    await categories.getByLabel("New category").fill("Tablets");
    await categories.getByRole("button", { name: "Save" }).click();
    await expect(categories.getByText("Tablets", { exact: true })).toBeVisible();

    await categories.getByRole("button", { name: "Add sub-group" }).click();
    await categories.getByLabel("New sub-group of Tablets").fill("Coated");
    await categories.getByRole("button", { name: "Save" }).click();
    await expect(categories.getByText("Coated", { exact: true })).toBeVisible();

    await page.getByTestId("add-category").click();
    await categories.getByLabel("New category").fill("tablets");
    await categories.getByRole("button", { name: "Save" }).click();
    await expect(page.getByText("This name is already used here.")).toBeVisible();
    await page.keyboard.press("Escape");

    await categories.getByRole("button", { name: "Make inactive" }).last().click();
    await expect(categories.getByText("Coated", { exact: true })).toBeHidden();
    await page.getByLabel("Show inactive").check();
    await expect(categories.getByText("Inactive", { exact: true })).toBeVisible();

    const storage = page.getByTestId("storage-conditions");
    await page.getByTestId("add-storage").click();
    await storage.getByLabel("Name").fill("Cold chain");
    await storage.getByLabel("Lowest °C").fill("9");
    await storage.getByLabel("Highest °C").fill("3");
    await storage.getByRole("checkbox", { name: /Cold chain/ }).check();
    await storage.getByRole("button", { name: "Save" }).click();
    await expect(page.getByText("The lowest temperature can't be above the highest.")).toBeVisible();
    await storage.getByLabel("Lowest °C").fill("2");
    await storage.getByLabel("Highest °C").fill("8");
    await storage.getByRole("button", { name: "Save" }).click();
    await expect(storage.getByText("2–8 °C")).toBeVisible();
    await expect(storage.getByText("Cold chain", { exact: true }).first()).toBeVisible();
  });
});
