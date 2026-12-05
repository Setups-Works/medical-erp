import { expect, test } from "@playwright/test";
import { signUpThroughForm } from "./fixtures";

/**
 * Brand master happy path (CAT-16) on the MSW mocks: the owner adds a brand with a maker and a seller, meets "already in
 * the list" for the same name in another case, edits it, filters by company and makes it inactive. Synthetic names.
 */
test.describe("brand master", () => {
  test("owner adds, edits and deactivates a brand", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto("/masters/brands/");
    await expect(page.getByRole("heading", { name: "Brands" })).toBeVisible();

    const form = page.getByTestId("brand-form");
    await page.getByTestId("add-brand").click();
    await form.getByLabel("Brand name").fill("Dolo 650");
    await form.getByRole("combobox", { name: "Made by" }).click();
    await page.getByRole("option", { name: "Demo Remedies Ltd" }).click();
    await form.getByRole("combobox", { name: "Sold by" }).click();
    await page.getByRole("option", { name: "Sample Labs Pvt Ltd" }).click();
    await form.getByRole("button", { name: "Save" }).click();
    const list = page.getByTestId("brand-list");
    await expect(list.getByText("Dolo 650", { exact: true })).toBeVisible();
    await expect(list).toContainText("Made by Demo Remedies Ltd · Sold by Sample Labs Pvt Ltd");
    await expect(list).toContainText("0 medicines");

    await page.getByTestId("add-brand").click();
    await form.getByLabel("Brand name").fill("DOLO  650");
    await form.getByRole("button", { name: "Save" }).click();
    await expect(page.getByText("This brand is already in the list.")).toBeVisible();
    await page.keyboard.press("Escape");
    await expect(form).toBeHidden();

    // Filter by either company; a company with no brand shows the empty list.
    await page.getByRole("combobox", { name: "Company" }).click();
    await page.getByRole("option", { name: "Sample Labs Pvt Ltd" }).click();
    await expect(list.getByText("Dolo 650", { exact: true })).toBeVisible();
    await page.getByRole("combobox", { name: "Company" }).click();
    await page.getByRole("option", { name: "All", exact: true }).click();

    await list.getByRole("button", { name: "Edit Dolo 650" }).click();
    await form.getByLabel("Brand name").fill("Dolo 650 Tablet");
    await form.getByRole("checkbox", { name: "Active" }).uncheck();
    await form.getByRole("button", { name: "Save" }).click();
    await expect(list.getByText("Dolo 650 Tablet")).toBeHidden(); // inactive: hidden under the Active filter
    await page.getByRole("radio", { name: "All" }).click();
    await expect(list.getByText("Dolo 650 Tablet", { exact: true })).toBeVisible();
    await expect(list.getByText("Inactive", { exact: true })).toBeVisible();
  });
});
