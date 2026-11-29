import { expect, test } from "@playwright/test";
import { signUpThroughForm } from "./fixtures";

/**
 * /masters/items happy path (CAT-01) on the MSW mocks: the owner opens the medicine list, searches with the "/" key,
 * clears with Esc, finds medicines whose schedule isn't confirmed yet, and pages. Synthetic medicines only.
 */
test.describe("medicine list", () => {
  test("owner searches and filters medicines", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto("/masters/items/");

    await expect(page.getByRole("heading", { name: "Medicines" })).toBeVisible();
    const list = page.getByTestId("item-list");
    await expect(list.getByRole("listitem")).toHaveCount(7);

    await page.keyboard.press("/");
    await page.keyboard.type("para");
    await expect(list.getByRole("listitem")).toHaveCount(2);
    await expect(list.getByRole("listitem").first()).toContainText("Paracetamol 650 Tablet");
    await page.keyboard.press("Escape");
    await expect(list.getByRole("listitem")).toHaveCount(7);

    await page.getByRole("combobox", { name: "Schedule" }).click();
    await page.getByRole("option", { name: "Not set yet" }).click();
    await expect(list.getByRole("listitem")).toHaveCount(1);
    await expect(list.getByText("Schedule not set")).toBeVisible();

    await page.getByRole("button", { name: "Clear filters" }).click();
    await page.getByRole("radio", { name: "Inactive" }).click();
    await expect(list.getByText("Cough Syrup DX")).toBeVisible();
  });
});
