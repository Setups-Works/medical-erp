import { expect, test } from "@playwright/test";
import { signUpThroughForm } from "./fixtures";

/**
 * Unit master happy path (CAT-17) on the MSW mocks: the owner searches, adds a unit, is told about a repeated code,
 * edits it, makes it inactive, and drives the form from the keyboard. The units are synthetic examples.
 */
test.describe("unit master", () => {
  test("owner adds, edits and deactivates a unit", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto("/masters/units/");
    await expect(page.getByRole("heading", { name: "Units" })).toBeVisible();
    const list = page.getByTestId("unit-list");
    await expect(list).toContainText("Tablet");
    await expect(list).toContainText("Whole numbers only");
    await expect(list).toContainText("Allows decimals");

    // Search by code.
    await page.getByTestId("unit-search").fill("ml");
    await expect(list.getByText("Millilitre", { exact: true })).toBeVisible();
    await expect(list.getByText("Tablet", { exact: true })).toBeHidden();
    await page.getByTestId("unit-search").press("Escape");
    await expect(list.getByText("Tablet", { exact: true })).toBeVisible();

    // Add with the keyboard focus already in Code; the code is upper-cased.
    const form = page.getByTestId("unit-form");
    await page.getByTestId("add-unit").click();
    await expect(form.getByLabel("Code")).toBeFocused();
    await page.keyboard.type("vial");
    await form.getByLabel("Name").fill("Vial");
    await form.getByRole("button", { name: "Save" }).click();
    await expect(list.getByText("Vial", { exact: true })).toBeVisible();
    await expect(list).toContainText("VIAL");

    // A repeated code is refused by the API, under the field.
    await page.getByTestId("add-unit").click();
    await form.getByLabel("Code").fill("strip");
    await form.getByLabel("Name").fill("Another strip");
    await form.getByRole("button", { name: "Save" }).click();
    await expect(page.getByText("A unit with this code already exists.")).toBeVisible();
    await page.keyboard.press("Escape");
    await expect(form).toBeHidden();

    // Edit: it allows decimals, then inactive.
    await list.getByRole("button", { name: "Edit Vial" }).click();
    await form.getByRole("checkbox", { name: /Quantities can have decimals/ }).check();
    await form.getByRole("button", { name: "Save" }).click();
    await expect(list.getByText("Vial", { exact: true })).toBeVisible();
    await list.getByRole("button", { name: "Edit Vial" }).click();
    await form.getByRole("checkbox", { name: "Active" }).uncheck();
    await form.getByRole("button", { name: "Save" }).click();
    await expect(list.getByText("Vial", { exact: true })).toBeHidden(); // inactive: hidden under the Active filter
    await page.getByRole("radio", { name: "Inactive" }).click();
    await expect(list.getByText("Vial", { exact: true })).toBeVisible();
    await expect(list).toContainText("Inactive");
  });
});
