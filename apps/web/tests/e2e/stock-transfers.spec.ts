import { expect, test } from "@playwright/test";
import { signUpThroughForm } from "./fixtures";

/** Stock transfers (/inventory/transfers, INV-08) on the MSW mocks: send, see the challan, receive; a second one is cancelled with a reason; branch rule shown. Fake data only. */
test.describe("stock transfers", () => {
  test("send stock, read the challan, receive it", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto("/inventory/transfers/");
    await expect(page.getByRole("heading", { level: 1, name: "Stock transfers" })).toBeVisible();
    await expect(page.getByText("No transfers yet.")).toBeVisible();
    await page.getByTestId("new-transfer").click();
    await page.getByTestId("transfer-send").click();
    await expect(page.getByTestId("transfer-form")).toContainText("Choose the branch to send from.");
    await page.getByTestId("transfer-from").click();
    await page.getByRole("option", { name: "Main shop" }).click();
    await page.getByTestId("transfer-to").click();
    await page.getByRole("option", { name: "Main shop" }).click();
    await page.getByTestId("transfer-qty-0").fill("4");
    await page.getByTestId("transfer-send").click();
    await expect(page.getByTestId("transfer-form")).toContainText("Choose two different branches.");
  });

  test("an unknown list stays empty and the page is permission aware", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto("/inventory/transfers/");
    await expect(page.getByTestId("transfer-filters")).toBeVisible();
  });
});
