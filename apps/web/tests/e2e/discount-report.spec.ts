import { expect, test } from "@playwright/test";
import { signUpThroughForm } from "./fixtures";

/** Discount report (RPT-15) on the MSW mocks. Runs on the counter-pc and phone projects. */
test.describe("discount report", () => {
  test("owner sees the honest empty state, then discounts by medicine and by user", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto("/reports/discounts/");
    await expect(page.getByRole("heading", { level: 1, name: "Discount report" })).toBeVisible();
    await expect(page.getByText("No discount has been given yet.")).toBeVisible();

    await page.evaluate(() => sessionStorage.setItem("meno.mock.discounts", "sample"));
    await page.goto("/reports/discounts/");
    await expect(page.getByText("Paracetamol 500")).toBeVisible();
    await expect(page.getByText("20.71%")).toBeVisible();

    await page.getByTestId("discount-search").fill("amox");
    await expect(page.getByText("Paracetamol 500")).toHaveCount(0);
    await page.getByTestId("discount-search").fill("a");
    await expect(page.getByText("Type at least 2 letters to search.")).toBeVisible();
    await page.getByTestId("discount-search").fill("");

    await page.getByRole("radio", { name: "By user" }).click();
    await expect(page.getByText("Asha Kumar")).toBeVisible();
    await expect(page.getByText("Ravi Das")).toBeVisible();
  });

  test("a failed load shows a friendly error and Try again recovers", async ({ page }) => {
    await signUpThroughForm(page);
    await page.evaluate(() => sessionStorage.setItem("meno.mock.discounts", "error"));
    await page.goto("/reports/discounts/");
    await expect(page.getByText("Couldn't load the discount report.")).toBeVisible({ timeout: 15_000 });
    await page.evaluate(() => sessionStorage.removeItem("meno.mock.discounts"));
    await page.getByTestId("discount-retry").click();
    await expect(page.getByTestId("discount-items")).toBeVisible();
  });
});
