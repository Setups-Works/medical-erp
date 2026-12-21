import { expect, test } from "@playwright/test";
import { signUpThroughForm } from "./fixtures";

/** Stock audit (/inventory/audit, INV-09) on the MSW mocks: start a count, enter a short and a matching quantity, see the differences with their value, post it. Fake data only. */
test.describe("stock audit", () => {
  test("start a count, enter quantities, see the differences, post", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto("/inventory/audit/");
    await expect(page.getByRole("heading", { level: 1, name: "Stock audit" })).toBeVisible();
    await expect(page.getByText("No counts yet.")).toBeVisible();
    await page.getByTestId("new-count").click();
    await page.getByTestId("count-start").click();
    await expect(page.getByTestId("count-form")).toContainText("Choose the branch.");
    await page.getByTestId("count-branch").click();
    await page.getByRole("option", { name: "Main shop" }).click();
    await page.getByTestId("count-start").click();
    await expect(page.getByTestId("count-detail")).toContainText("0 of 2 counted");

    const inputs = page.getByTestId("count-input");
    await inputs.nth(0).fill("7");
    await inputs.nth(1).fill("20");
    await page.getByTestId("count-save").click();
    await expect(page.getByTestId("count-summary")).toContainText("2 of 2 counted · 1 differ · difference in value ₹-90.00");
    await expect(page.getByTestId("count-variance").first()).toContainText("Difference -3");
    await expect(page.getByTestId("count-variance").nth(1)).toContainText("Matches");
    await page.getByTestId("count-post").click();
    await page.getByRole("button", { name: "Post", exact: true }).click();
    await expect(page.getByTestId("count-detail")).toContainText("Posted");
    await expect(page.getByTestId("count-save")).toHaveCount(0);
  });

  test("a wrong quantity is refused before anything is sent", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto("/inventory/audit/");
    await page.getByTestId("new-count").click();
    await page.getByTestId("count-branch").click();
    await page.getByRole("option", { name: "Main shop" }).click();
    await page.getByTestId("count-start").click();
    await page.getByTestId("count-input").first().fill("1.2345");
    await page.getByTestId("count-save").click();
    await expect(page.getByTestId("count-variance").first()).toContainText("up to 3 decimals");
  });
});
