import { expect, test } from "@playwright/test";
import { signUpThroughForm } from "./fixtures";

/** Head-office control (/admin/central-control; PLT-29) on the MSW mocks: push to outlets, the log, the override rules and an outlet override. Fake data only. */
test.describe("head-office control", () => {
  test("pushes, sets the override rules and an outlet changes a field", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto("/admin/central-control/");
    await expect(page.getByRole("heading", { level: 1, name: "Head-office control" })).toBeVisible();
    await expect(page.getByTestId("cc-entities")).toContainText("Items, HSN and GST");
    await page.getByTestId("cc-push-ITEM").click();
    await expect(page.getByTestId("cc-entities")).toContainText("Up to date");

    await page.getByTestId("cc-tab-log").click();
    await expect(page.getByTestId("cc-pushes")).toContainText("South outlet: waiting");
    await expect(page.getByTestId("cc-pushes")).toContainText("North outlet: has it");

    await page.getByTestId("cc-tab-rules").click();
    await page.getByTestId("cc-rule-ITEM-rack").check();
    await page.getByTestId("cc-rules-save").click();

    await page.getByTestId("cc-tab-overrides").click();
    await expect(page.getByTestId("cc-override-list")).toContainText("No outlet has changed anything");
    await page.getByRole("combobox", { name: "Outlet", exact: true }).click();
    await page.getByRole("option", { name: "North outlet" }).click();
    await page.getByRole("combobox", { name: "What", exact: true }).click();
    await page.getByRole("option", { name: "Items, HSN and GST" }).click();
    await page.getByRole("combobox", { name: "Record", exact: true }).click();
    await page.getByRole("option", { name: "Paracetamol 500 mg" }).click();
    await page.getByRole("combobox", { name: "Field", exact: true }).click();
    await page.getByRole("option", { name: "Rack or shelf" }).click();
    await page.getByTestId("cc-value").fill("Rack B2");
    await page.getByTestId("cc-override-save").click();
    await expect(page.getByTestId("cc-override-list")).toContainText("Rack B2");
    await page.getByTestId("cc-clear").first().click();
    await page.getByRole("button", { name: "Clear it" }).click();
    await expect(page.getByTestId("cc-override-list")).toContainText("No outlet has changed anything");
    expect(await page.evaluate(() => document.documentElement.scrollWidth - document.documentElement.clientWidth)).toBeLessThanOrEqual(0);
  });
});
