import { expect, test } from "@playwright/test";
import { OWNER, signUpThroughForm } from "./fixtures";

/**
 * Activity timeline happy path (DSH-07) on the MSW mocks: the owner sees the recent activity as one-line rows,
 * narrows by area and by person, a failed load recovers with Try again, and a billing operator (not one of OW BM AU)
 * gets the access notice. Runs on the counter-pc and phone projects. Fake data only.
 */
test.describe("activity timeline", () => {
  test("owner sees recent activity and filters by area and person", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto("/activity/");
    await expect(page.getByRole("heading", { level: 1, name: "Activity timeline" })).toBeVisible();

    const rows = page.getByTestId("activity-row");
    await expect(rows.first()).toBeVisible();
    const all = await rows.count();
    expect(all).toBeGreaterThan(1);
    await expect(page.getByTestId("activity-list").getByText(`${OWNER.name} signed in`)).toBeVisible();

    await page.getByRole("combobox", { name: "Area" }).click();
    await page.getByRole("option", { name: "Inventory" }).click();
    await expect(page.getByText("No activity matches these filters.")).toBeVisible();

    await page.getByRole("button", { name: "Clear filters" }).click();
    await expect(rows).toHaveCount(all);

    await page.getByRole("combobox", { name: "Branch" }).click();
    await page.getByRole("option", { name: "Head office" }).click();
    await expect(page.getByText("work from before branches were recorded")).toBeVisible();
    await expect(page.getByTestId("activity-list").getByText(`${OWNER.name} signed in`)).toHaveCount(0);
    await page.getByRole("button", { name: "Clear filters" }).click();
    await expect(rows).toHaveCount(all);

    await page.getByRole("combobox", { name: "Person" }).click();
    await page.getByRole("option", { name: OWNER.name }).click();
    await expect(rows).toHaveCount(all);
  });

  test("a failed load shows the error and Try again recovers", async ({ page }) => {
    await signUpThroughForm(page);
    await page.evaluate(() => sessionStorage.setItem("meno.mock.activity", "error"));
    await page.goto("/activity/");
    // The query retries a server error twice (about 3 s) before the error shows.
    await expect(page.getByTestId("activity-retry")).toBeVisible({ timeout: 15_000 });
    await page.evaluate(() => sessionStorage.removeItem("meno.mock.activity"));
    await page.getByTestId("activity-retry").click();
    await expect(page.getByTestId("activity-list")).toBeVisible();
  });

  test("a billing operator gets the access notice", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto("/invite?token=demo-invite");
    await page.getByLabel("Your name").fill("Test Cashier");
    await page.getByLabel("Mobile").fill("9876543299");
    await page.getByLabel(/^Password/).fill("e2e-pass-12345");
    await page.getByLabel("Type it again").fill("e2e-pass-12345");
    await page.getByRole("button", { name: "Join and sign in" }).click();
    await expect(page).toHaveURL(/\/dashboard\/$/);
    await page.goto("/activity/");
    await expect(page.getByTestId("activity-denied")).toBeVisible();
    await expect(page.getByTestId("activity-row")).toHaveCount(0);
  });
});
