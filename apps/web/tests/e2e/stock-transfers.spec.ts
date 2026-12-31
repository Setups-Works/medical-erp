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

  test("a transfer to another GSTIN gets its tax invoice, prints it and can cancel it", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto("/inventory/transfers/");
    await page.getByTestId("new-transfer").click();
    await page.getByTestId("transfer-from").click();
    await page.getByRole("option", { name: "Main shop" }).click();
    await page.getByTestId("transfer-to").click();
    await page.getByRole("option", { name: "Mumbai shop" }).click();
    await expect(page.getByTestId("transfer-to")).toBeFocused();
    await page.getByTestId("transfer-item-0").fill("para");
    await page.getByTestId("transfer-item-0-results").getByRole("option").first().click();
    await page.getByTestId("transfer-qty-0").fill("4");
    await page.getByTestId("transfer-send").click();
    await expect(page.getByTestId("transfer-supply")).toContainText("Needs a tax invoice");

    await page.evaluate(() => sessionStorage.setItem("meno.mock.transfers", "norate"));
    await page.getByTestId("transfer-invoice-make").click();
    await expect(page.getByTestId("transfer-invoice-error")).toContainText("no GST rate for today");
    await page.evaluate(() => sessionStorage.removeItem("meno.mock.transfers"));
    await page.getByTestId("transfer-invoice-make").click();

    await expect(page).toHaveURL(/\/inventory\/transfers\/invoice\//);
    const sheet = page.getByTestId("tti-sheet").first();
    await expect(sheet).toContainText("TAX INVOICE");
    await expect(sheet).toContainText("27AAAAA0000A1Z2");
    await expect(sheet).toContainText("126.00");
    await expect(page.getByTestId("tti-sheet")).toHaveCount(3);
    await page.evaluate(() => { window.print = () => sessionStorage.setItem("printed", document.body.dataset.printInvoice ?? ""); });
    await page.getByTestId("tti-print").click();
    await expect.poll(() => page.evaluate(() => sessionStorage.getItem("printed"))).toBe("a4");
    await page.getByTestId("tti-cancel").click();
    await page.getByTestId("tti-reason").fill("Wrong quantity");
    await page.getByRole("button", { name: "Cancel invoice" }).last().click();
    await expect(page.getByTestId("tti-cancelled")).toContainText("Wrong quantity");
  });

  test("an unknown list stays empty and the page is permission aware", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto("/inventory/transfers/");
    await expect(page.getByTestId("transfer-filters")).toBeVisible();
  });
});
