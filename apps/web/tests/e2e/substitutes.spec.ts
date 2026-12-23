import { expect, test } from "@playwright/test";
import { signUpThroughForm } from "./fixtures";

/**
 * Substitute medicines (CAT-09) on the MSW mocks: a medicine with no twin says so; after the owner gives Metformin the
 * same salt and form as Cetirizine (different spelling and case) each lists the other, and a different schedule is
 * flagged in words; a medicine without a composition is told what to fill in; a failed load recovers with Try again.
 * Runs on the counter-pc and phone projects. Synthetic medicines only.
 */
// The mocks keep edits in memory, so after the first page load every move is a click, never a reload.
async function openSubstitutes(page: import("@playwright/test").Page, name: string, fresh = false) {
  if (fresh) await page.goto("/masters/items/");
  else await page.getByRole("link", { name: "Medicines" }).click();
  await page.getByRole("link", { name }).click();
  await page.getByTestId("item-substitutes-link").click();
  await expect(page.getByRole("heading", { level: 1, name: "Substitute medicines" })).toBeVisible();
}

test.describe("substitute medicines", () => {
  test("no twin, then a twin after the composition matches", async ({ page }) => {
    await signUpThroughForm(page);
    await openSubstitutes(page, "Cetirizine 10 Tablet", true);
    await expect(page.getByTestId("substitutes-medicine")).toHaveText("Cetirizine 10 Tablet");
    await expect(page.getByTestId("substitutes-source")).toContainText("Cetirizine (10mg)");
    await expect(page.getByText("No substitutes found", { exact: false })).toBeVisible();
    await expect(page.getByTestId("substitute-stock")).toHaveCount(0);

    // Give Metformin 500 Tablet the same salt in another spelling; it stays a Tablet, so the two now match.
    await page.goBack();
    await page.goBack();
    await page.getByRole("link", { name: "Metformin 500 Tablet" }).click();
    await page.getByTestId("item-edit-link").click();
    await page.getByLabel("Composition").fill("CETIRIZINE ( 10 MG )");
    await page.keyboard.press("Control+s");
    await expect(page.getByText("Saved.")).toBeVisible();

    await openSubstitutes(page, "Cetirizine 10 Tablet");
    const rows = page.getByTestId("substitute-row");
    await expect(page.getByTestId("substitute-stock").first()).toBeVisible();
    await expect(rows).toHaveCount(1);
    await expect(rows.first()).toContainText("Metformin 500 Tablet");
    await expect(page.getByTestId("schedule-differs")).toContainText("schedule is different");
    await rows.first().getByRole("link", { name: "Metformin 500 Tablet" }).click();
    await expect(page.getByRole("heading", { name: "Metformin 500 Tablet" })).toBeVisible();
  });

  test("a medicine with no composition is told what to fill in", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto("/masters/items/");
    await page.getByRole("link", { name: "Pantoprazole 40 Tablet" }).click();
    await page.getByTestId("item-edit-link").click();
    await page.getByLabel("Composition").fill("");
    await page.keyboard.press("Control+s");
    await expect(page.getByText("Saved.")).toBeVisible();
    await openSubstitutes(page, "Pantoprazole 40 Tablet");
    await expect(page.getByTestId("substitutes-unavailable")).toContainText("no composition recorded");
  });

  test("Esc goes back and a failed load recovers with Try again", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto("/masters/items/");
    await page.getByRole("link", { name: "Cetirizine 10 Tablet" }).click();
    await page.evaluate(() => sessionStorage.setItem("meno.mock.substitutes", "error"));
    await page.getByTestId("item-substitutes-link").click();
    await expect(page.getByText("Couldn’t load the substitutes.")).toBeVisible({ timeout: 15_000 });
    await page.evaluate(() => sessionStorage.removeItem("meno.mock.substitutes"));
    await page.getByTestId("substitutes-retry").click();
    await expect(page.getByTestId("substitutes")).toBeVisible();
    await page.keyboard.press("Escape");
    await expect(page).toHaveURL(/\/masters\/items\/detail\/\?id=/);
  });
});
