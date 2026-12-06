import { expect, test } from "@playwright/test";
import { signUpThroughForm } from "./fixtures";

/**
 * Unit conversion (CAT-17) on the MSW mocks: the owner chains box -> strip -> tablet, sees the total, is refused a loop,
 * a second conversion for the same unit and a fraction into a whole-number unit, changes a factor and removes one. A
 * billing operator (view only) gets the access notice. Runs on the counter-pc and phone projects. Fake data only.
 */
async function add(page: import("@playwright/test").Page, from: string, to: string, factor: string) {
  await page.getByTestId("add-conversion").click();
  await page.getByRole("combobox", { name: "Larger unit" }).click();
  await page.getByRole("option", { name: new RegExp(`^${from} \\(`) }).click();
  await page.getByRole("combobox", { name: "Smaller unit" }).click();
  await page.getByRole("option", { name: new RegExp(`^${to} \\(`) }).click();
  await page.getByTestId("conversion-factor").fill(factor);
  await page.getByTestId("conversion-save").click();
}

test.describe("unit conversions", () => {
  test("owner builds a chain and the total follows", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto("/masters/units/conversions/");
    await expect(page.getByRole("heading", { level: 1, name: "Unit conversion" })).toBeVisible();
    await expect(page.getByText("No conversions yet.")).toBeVisible();

    await add(page, "Box", "Strip", "10");
    await expect(page.getByTestId("conversion-row")).toHaveCount(1);
    await add(page, "Strip", "Tablet", "10");
    await expect(page.getByTestId("conversion-row")).toHaveCount(2);
    const chain = page.getByTestId("conversion-chain");
    await expect(chain).toHaveCount(1);
    await expect(chain).toContainText("Box → Strip → Tablet");
    await expect(chain).toContainText("1 Box = 100 Tablet");

    // A second conversion for Box, a loop and a fraction into a whole-number unit are each refused with a clear reason.
    await add(page, "Box", "Bottle", "5");
    await expect(page.getByText("Box already has a conversion. Change or remove it first.")).toBeVisible();
    await page.keyboard.press("Escape");
    await add(page, "Tablet", "Box", "5");
    await expect(page.getByText("Box already holds Tablet, so this would go in a circle.").or(page.getByText("Box already has a conversion", { exact: false }))).toBeVisible();
    await page.keyboard.press("Escape");
    await add(page, "Bottle", "Strip", "2.5");
    await expect(page.getByText("Strip is counted in whole numbers, so the factor must be a whole number.")).toBeVisible();
    await page.getByTestId("conversion-factor").fill("1");
    await page.getByTestId("conversion-save").click();
    await expect(page.getByText("Enter a number above 1, with up to 3 decimals.")).toBeVisible();
    await page.keyboard.press("Escape");

    // Change a factor: the chain total follows.
    await page.getByRole("button", { name: "Change the factor for Strip to Tablet" }).click();
    await page.getByTestId("factor-input").fill("12");
    await page.getByTestId("factor-save").click();
    await expect(chain).toContainText("1 Box = 120 Tablet");

    // Remove one after confirming.
    await page.getByRole("button", { name: "Remove the conversion Strip to Tablet" }).click();
    await page.getByRole("button", { name: "Remove", exact: true }).click();
    await expect(page.getByTestId("conversion-row")).toHaveCount(1);
  });

  test("the Units page links to conversions", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto("/masters/units/");
    await page.getByTestId("open-conversions").click();
    await expect(page).toHaveURL(/\/masters\/units\/conversions\/$/);
    await expect(page.getByTestId("conversions")).toBeVisible();
  });

  test("a failed load shows the error and Try again recovers", async ({ page }) => {
    await signUpThroughForm(page);
    await page.evaluate(() => sessionStorage.setItem("meno.mock.conversions", "error"));
    await page.goto("/masters/units/conversions/");
    await expect(page.getByTestId("conversions-retry")).toBeVisible({ timeout: 15_000 });
    await page.evaluate(() => sessionStorage.removeItem("meno.mock.conversions"));
    await page.getByTestId("conversions-retry").click();
    await expect(page.getByText("No conversions yet.")).toBeVisible();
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
    await page.goto("/masters/units/conversions/");
    await expect(page.getByTestId("conversions-denied")).toBeVisible();
    await expect(page.getByTestId("add-conversion")).toHaveCount(0);
  });
});
