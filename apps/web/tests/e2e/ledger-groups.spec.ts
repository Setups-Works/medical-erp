import { expect, test } from "@playwright/test";
import { signUpThroughForm } from "./fixtures";

/** Ledger groups (/finance/account-groups, ACX-14) on the MSW mocks: the tree with its natures and lock badges, search, adding a sub-group and renaming. Fake data only. */
test.describe("ledger groups", () => {
  test("shows the tree, adds a sub-group of your own and renames it", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto("/finance/account-groups/");
    await expect(page.getByRole("heading", { level: 1, name: "Ledger groups" })).toBeVisible();
    const rows = page.getByTestId("group-row");
    await expect(rows.first()).toContainText("Current Assets");
    await expect(rows.first()).toContainText("System");
    await expect(rows.nth(1)).toContainText("Cash-in-hand");

    await page.getByTestId("group-search").fill("zzzz");
    await expect(page.getByTestId("groups-empty")).toBeVisible();
    await page.getByTestId("group-search").fill("");

    await page.getByRole("button", { name: "Add a sub-group to Current Assets" }).click();
    const dialog = page.getByRole("dialog");
    await dialog.getByRole("textbox", { name: "Name" }).fill("Advances");
    await page.keyboard.press("Enter");
    await expect(page.getByTestId("group-row").filter({ hasText: "Advances" })).toBeVisible();
    await expect(page.getByTestId("group-row").filter({ hasText: "Advances" })).toContainText("Yours");

    await page.getByRole("button", { name: "Rename Advances" }).click();
    await page.getByRole("dialog").getByRole("textbox", { name: "Name" }).fill("Staff advances");
    await page.keyboard.press("Enter");
    await expect(page.getByTestId("group-row").filter({ hasText: "Staff advances" })).toBeVisible();

    await page.getByRole("button", { name: "Move Staff advances" }).click();
    await page.getByRole("dialog").getByRole("combobox", { name: "Sits under" }).click();
    await expect(page.getByRole("option", { name: "Staff advances" })).toHaveCount(0);
    await page.getByRole("option", { name: "Cash-in-hand" }).click();
    await page.getByTestId("group-move-save").click();
    await expect(page.getByRole("dialog")).toHaveCount(0);
    await expect(rows.nth(2)).toContainText("Staff advances");
    await expect(page.getByRole("button", { name: "Delete Cash-in-hand" })).toHaveCount(0);
    await page.getByRole("button", { name: "Delete Staff advances" }).click();
    await page.getByTestId("confirm-action").click();
    await expect(page.getByTestId("group-row").filter({ hasText: "Staff advances" })).toHaveCount(0);
    expect(await page.evaluate(() => document.documentElement.scrollWidth - document.documentElement.clientWidth)).toBeLessThanOrEqual(0);
  });
});
