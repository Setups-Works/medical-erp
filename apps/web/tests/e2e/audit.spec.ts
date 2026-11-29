import { expect, test } from "@playwright/test";
import { OWNER, signUpThroughForm } from "./fixtures";

/**
 * /reports/audit happy path (PLT-12) on the MSW mocks: the owner opens the audit report from the Reports menu, sees
 * entries newest first, opens one to read its before / after values, narrows to that record and filters by action.
 * The mock builds a few synthetic entries from the mock tenant's people. Fake data only.
 */
test.describe("audit report", () => {
  test("owner reads, opens and filters audit entries", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto("/reports/audit/");

    await expect(page.getByRole("heading", { name: "Audit report" })).toBeVisible();
    const list = page.getByTestId("audit-list");
    await expect(list.getByText(`${OWNER.name} signed in`)).toBeVisible();

    await list.getByText("Changed 1 setting").click();
    const entry = page.getByTestId("audit-entry");
    await expect(entry.getByRole("heading", { name: "Changed 1 setting" })).toBeVisible();
    await expect(entry.getByRole("row", { name: /Stock near expiry days.*90.*60/ })).toBeVisible();
    await page.keyboard.press("Escape");
    await expect(entry).toBeHidden();

    await list.getByText(/Saved company details/).click();
    await expect(entry.getByText("••••234F")).toBeVisible();
    await entry.getByRole("button", { name: "History of this record" }).click();
    await expect(page.getByTestId("audit-record-filter")).toBeVisible();
    await expect(list.getByRole("listitem")).toHaveCount(1);
    await page.getByRole("button", { name: "Show every record" }).click();

    await page.getByRole("combobox", { name: "Action" }).click();
    await page.getByRole("option", { name: "Signed in" }).click();
    await expect(list.getByRole("listitem")).toHaveCount(1);
    await page.getByRole("button", { name: "Clear filters" }).click();
    await expect(list.getByRole("listitem")).toHaveCount(4);
  });
});
