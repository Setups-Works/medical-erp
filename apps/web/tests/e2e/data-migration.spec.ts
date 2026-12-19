import { expect, test } from "@playwright/test";
import { signUpThroughForm } from "./fixtures";

/** /admin/migration (PLT-26) on the MSW mocks: switched off by default, then a chosen program carries into the Import centre. */
test.describe("data migration", () => {
  test.beforeEach(async ({ page }) => {
    await signUpThroughForm(page);
  });

  test("says the other-software reading is off and still offers the templates in order", async ({ page }) => {
    await page.goto("/admin/migration/");
    await expect(page.getByRole("heading", { level: 1, name: "Data migration" })).toBeVisible();
    await expect(page.getByTestId("migration-off")).toBeVisible();
    await expect(page.getByTestId("migration-source")).toHaveCount(0);
    const rows = page.getByTestId("migration-types").locator("li");
    await expect(rows.nth(0)).toContainText("Medicines");
    await expect(page.getByTestId("data-template-items")).toBeVisible();
  });

  test("once on, the chosen software is preselected in the Import centre", async ({ page }) => {
    await page.goto("/admin/");
    await page.getByTestId("setting-imports.sources_enabled").check();
    await page.getByTestId("save-settings").click();
    await expect(page.getByText("Settings saved.")).toBeVisible();

    await page.goto("/admin/migration/");
    await page.getByTestId("migration-source").focus();
    await page.keyboard.press("Enter");
    await page.getByRole("option", { name: "Marg ERP" }).click();
    await page.getByTestId("data-import-items").click();
    await expect(page).toHaveURL(/source=marg/);
    await expect(page.getByTestId("import-source")).toContainText("Marg ERP");
  });

  test("fits a phone screen", async ({ page }) => {
    await page.setViewportSize({ width: 375, height: 812 });
    await page.goto("/admin/migration/");
    await expect(page.getByTestId("migration-types")).toBeVisible();
    expect(await page.evaluate(() => document.documentElement.scrollWidth - document.documentElement.clientWidth)).toBeLessThanOrEqual(0);
  });
});
