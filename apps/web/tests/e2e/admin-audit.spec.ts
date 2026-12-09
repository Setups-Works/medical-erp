import { expect, test } from "@playwright/test";
import { OWNER, signUpThroughForm } from "./fixtures";

/**
 * Audit logs (/admin/audit, PLT-12) on the MSW mocks: the same trail as the audit report, under Administration, with a
 * filter for the area of the product. The mock builds a few synthetic entries from the mock tenant's people.
 */
test.describe("audit logs", () => {
  test("owner filters the trail by area and reads before and after", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto("/admin/audit/");
    await expect(page.getByRole("heading", { name: "Audit logs" })).toBeVisible();
    const list = page.getByTestId("audit-list");
    await expect(list.getByText(`${OWNER.name} signed in`)).toBeVisible();
    await expect(list.getByRole("listitem")).toHaveCount(4);

    await page.getByRole("combobox", { name: "Area" }).click();
    await page.getByRole("option", { name: "Business set-up" }).click();
    await expect(list.getByRole("listitem")).toHaveCount(3);
    await expect(list.getByText(`${OWNER.name} signed in`)).toBeHidden();

    await list.getByText("Changed 1 setting").click();
    const entry = page.getByTestId("audit-entry");
    await expect(entry.getByRole("row", { name: /Stock near expiry days.*90.*60/ })).toBeVisible();
    await page.keyboard.press("Escape");
    await expect(entry).toBeHidden();

    await page.getByRole("combobox", { name: "Area" }).click();
    await page.getByRole("option", { name: "People and access" }).click();
    await expect(list.getByRole("listitem")).toHaveCount(1);
    await page.getByRole("button", { name: "Clear filters" }).click();
    await expect(list.getByRole("listitem")).toHaveCount(4);
  });
});
