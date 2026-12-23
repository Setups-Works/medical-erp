import { expect, test } from "@playwright/test";
import { signUpThroughForm } from "./fixtures";

/** Sales targets (WHS-22) on the MSW mocks: set one with an incentive, see it on the leaderboard, change it, remove it. Fake data only. */
test.describe("sales targets", () => {
  test("set, rank, change and remove a target", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto("/wholesale/targets/");
    await expect(page.getByRole("heading", { level: 1, name: "Sales targets" })).toBeVisible();
    await expect(page.getByText("No targets in these dates.")).toBeVisible();

    await page.getByTestId("target-add").click();
    await page.getByTestId("target-save").click();
    await expect(page.getByText("Choose a salesman.", { exact: true })).toBeVisible();
    await page.getByRole("combobox", { name: /^Salesman/ }).click();
    await page.getByRole("option", { name: "Ravi Kumar" }).click();
    await page.getByTestId("target-amount").fill("100000");
    await page.getByRole("combobox", { name: /^Incentive/ }).click();
    await page.getByRole("option", { name: /Percent of all sales/ }).click();
    await page.getByTestId("target-slab-from-0").fill("80");
    await page.getByTestId("target-slab-reward-0").fill("1");
    await page.getByTestId("target-save").click();

    // The mock sells 90% of the target: 1% of 90,000.
    const list = page.getByTestId("target-list");
    await expect(list).toContainText("Ravi Kumar");
    await expect(list).toContainText("90.00%");
    await expect(list).toContainText("₹900.00");
    await page.getByRole("tab", { name: "Leaderboard" }).click();
    await expect(page.getByTestId("target-leaderboard")).toContainText("Ravi Kumar");
    await expect(page.getByTestId("target-incentive-total")).toContainText("₹900.00");

    await page.getByRole("tab", { name: "Targets" }).click();
    await list.getByRole("button", { name: /Ravi Kumar/ }).click();
    await page.getByTestId("target-amount").fill("90000");
    await page.getByTestId("target-save").click();
    await expect(list).toContainText("100.00%");
    await list.getByRole("button", { name: /Ravi Kumar/ }).click();
    await page.getByTestId("target-remove").click();
    await page.getByTestId("confirm-action").click();
    await expect(page.getByText("No targets in these dates.")).toBeVisible();
    expect(await page.evaluate(() => document.documentElement.scrollWidth - document.documentElement.clientWidth)).toBeLessThanOrEqual(0);
  });
});
