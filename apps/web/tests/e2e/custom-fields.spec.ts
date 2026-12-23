import { expect, test } from "@playwright/test";
import { signUpThroughForm } from "./fixtures";

/** Custom fields (/admin/custom-fields; PLT-30) on the MSW mocks: define a list field, see it in the list, switch it off. Fake data only. */
test.describe("custom fields", () => {
  test("defines, validates and switches off a field", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto("/admin/custom-fields/");
    await expect(page.getByRole("heading", { level: 1, name: "Custom fields" })).toBeVisible();
    await expect(page.getByTestId("cf-list")).toContainText("No custom fields yet.");

    await page.getByTestId("cf-new").click();
    await page.getByTestId("cf-save").click();
    await expect(page.getByTestId("cf-form")).toContainText("Choose where the field goes.");
    await page.getByRole("combobox", { name: "Goes on" }).click();
    await page.getByRole("option", { name: "Customers and suppliers" }).click();
    await page.getByTestId("cf-label").fill("Tier");
    await page.getByTestId("cf-key").fill("Bad Key");
    await page.getByRole("combobox", { name: "Type" }).click();
    await page.getByRole("option", { name: "List of choices" }).click();
    await page.getByTestId("cf-choices").fill("Gold");
    await page.getByTestId("cf-save").click();
    await expect(page.getByTestId("cf-form")).toContainText("Use 2 to 30 lower-case letters");
    await expect(page.getByTestId("cf-form")).toContainText("A list needs 2 to 50 choices");
    await page.getByTestId("cf-key").fill("tier");
    await page.getByTestId("cf-choices").fill("Gold\nSilver");
    await page.getByTestId("cf-searchable").check();
    await page.getByTestId("cf-save").click();
    await expect(page.getByTestId("cf-list")).toContainText("Tier");
    await expect(page.getByTestId("cf-list")).toContainText("Searchable");

    await page.getByTestId("cf-edit-tier").first().click();
    await page.getByTestId("cf-active").uncheck();
    await page.getByTestId("cf-save").click();
    await expect(page.getByTestId("cf-list")).toContainText("Off");
    expect(await page.evaluate(() => document.documentElement.scrollWidth - document.documentElement.clientWidth)).toBeLessThanOrEqual(0);
  });
});
