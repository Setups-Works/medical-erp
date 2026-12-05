import { expect, test } from "@playwright/test";
import { signUpThroughForm } from "./fixtures";

/**
 * Purchase import (PUR-04) is an information page: importing a distributor's bill needs purchase invoice entry and batch
 * handling, which are not built. So the page must say so plainly, offer no upload and no mapping, and point to the Import centre.
 */
test.describe("purchase import", () => {
  test("says what it will do, that it is not built yet, and points to the Import centre", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto("/purchase/import/");
    await expect(page.getByRole("heading", { level: 1, name: "Purchase import" })).toBeVisible();
    await expect(page.getByTestId("purchase-import-intro")).toContainText("CSV or Excel");
    await expect(page.getByTestId("purchase-import-intro")).toContainText("remember it for that supplier");
    const callout = page.getByTestId("purchase-import-not-built");
    await expect(callout).toContainText("Not built yet");
    await expect(callout).toContainText("Purchase invoice entry");
    await expect(callout).toContainText("Batch handling");

    // Nothing to upload into and nothing pretending to be mapped.
    await expect(page.locator("input[type=file]")).toHaveCount(0);
    await expect(page.getByRole("button", { name: /upload|choose file|browse/i })).toHaveCount(0);
    await expect(page.getByRole("table")).toHaveCount(0);

    await page.getByTestId("purchase-import-centre-link").click();
    await expect(page).toHaveURL(/\/admin\/imports\/$/);
  });
});
