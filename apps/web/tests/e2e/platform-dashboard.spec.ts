import { expect, test } from "@playwright/test";

/** /platform (PLT-15, DSH-09) on the MSW mocks: staff see the totals and find a business. Runs on counter-pc and phone. */
test.describe("platform dashboard", () => {
  test("staff see the totals and search the businesses", async ({ page }) => {
    await page.goto("/platform/");
    await page.getByTestId("platform-login-email").fill("admin@meno.test");
    await page.getByTestId("platform-login-password").fill("platform-pass-12");
    await page.getByTestId("platform-login-submit").click();
    await expect(page.getByRole("heading", { level: 1, name: "Platform dashboard" })).toBeVisible();
    await expect(page.getByTestId("platform-tiles")).toContainText("Businesses");
    await expect(page.getByTestId("business-row")).toHaveCount(3);
    await expect(page.getByTestId("business-row").first()).toContainText("Sample Medicals");
    await expect(page.getByTestId("business-row").first()).toContainText("4 users · 2 branches");
    await expect(page.getByTestId("business-row").first()).toContainText("Set-up complete");

    await page.getByTestId("business-search").fill("demo");
    await expect(page.getByTestId("business-row")).toHaveCount(1);
    await expect(page.getByTestId("business-row")).toContainText("Set-up 2 of 6");
    await page.getByTestId("business-search").fill("nothing-like-this");
    await expect(page.getByText("No business matches.")).toBeVisible();
  });
});
