import { expect, test } from "@playwright/test";
import { signUpThroughForm } from "./fixtures";

/**
 * Edit medicine happy path (CAT-01) on the MSW mocks: the owner opens a medicine from the list, confirms its
 * schedule, types a new manufacturer, saves with Ctrl+S and sees the change in the list. Synthetic medicines only.
 */
test.describe("edit medicine", () => {
  test("owner confirms a schedule and saves", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto("/masters/items/");

    await page.getByRole("link", { name: "Pantoprazole 40 Tablet" }).click();
    await page.getByTestId("item-edit-link").click();
    await expect(page.getByRole("heading", { name: "Pantoprazole 40 Tablet" })).toBeVisible();
    const save = page.getByTestId("item-save");
    await expect(save).toBeDisabled();

    await page.getByRole("combobox", { name: "Schedule" }).click();
    await page.getByRole("option", { name: "Schedule H", exact: true }).click();
    await page.getByRole("combobox", { name: "Prescription required" }).click();
    await page.getByRole("option", { name: "Yes, needs a prescription" }).click();
    await page.getByRole("combobox", { name: "Manufacturer" }).fill("New Maker Pharma");

    await page.getByLabel("HSN code").fill("12345");
    await page.keyboard.press("Control+s");
    await expect(page.getByText("HSN codes have 4, 6 or 8 digits.")).toBeVisible();
    await page.getByLabel("HSN code").fill("300490");
    await page.keyboard.press("Control+s");
    await expect(page.getByText("Saved.")).toBeVisible();

    await page.getByRole("link", { name: "Medicines" }).click();
    await expect(page.getByRole("heading", { name: "Medicines" })).toBeVisible();
    await page.getByTestId("item-search").fill("panto");
    const row = page.getByTestId("item-list").getByRole("listitem").filter({ hasText: "Pantoprazole 40 Tablet" });
    await expect(page.getByTestId("item-list").getByRole("listitem")).toHaveCount(1);
    await expect(row).toContainText("Schedule H");
    await expect(row).toContainText("New Maker Pharma");
  });
});
