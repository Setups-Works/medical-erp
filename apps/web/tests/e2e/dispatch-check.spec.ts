import { expect, test, type Page } from "@playwright/test";
import { signUpThroughForm } from "./fixtures";

/**
 * Dispatch checking (WHS-19) on the MSW mocks: a packed challan is picked, a short scan, an unknown code and an unknown
 * batch are answered in words, the rest is scanned until everything matches, and only then the check completes. Customers
 * and medicines are synthetic.
 */
async function packedChallan(page: Page) {
  await page.goto("/sales/orders/new/");
  await page.getByTestId("so-customer-picker-results").getByRole("button", { name: /Example Medicals/ }).click();
  await page.getByRole("combobox", { name: /Came in by/ }).click();
  await page.getByRole("option", { name: "Phone" }).click();
  await page.getByTestId("so-start").click();
  await page.getByTestId("so-medicine-picker-search").fill("amox");
  await page.getByTestId("so-medicine-picker-results").getByRole("button", { name: /Amoxycillin 500 Capsule/ }).click();
  await page.getByTestId("so-qty").first().fill("4");
  await page.getByTestId("so-rate").first().fill("10");
  await page.getByTestId("so-discount").first().fill("");
  await page.getByRole("button", { name: "Save order" }).click();
  await expect(page).toHaveURL(/\/sales\/orders\/$/);
  await page.getByTestId("so-confirm").first().click();
  await page.getByRole("button", { name: "Confirm order" }).click();
  await expect(page.getByText(/confirmed\./)).toBeVisible();
  await page.goto("/sales/challans/new/");
  await page.getByRole("combobox", { name: /Sales order/ }).click();
  await page.getByRole("option").first().click();
  await page.getByTestId("dc-start").click();
  await page.getByTestId("dc-qty-0").fill("4");
  await page.getByRole("button", { name: "Save challan" }).click();
  await expect(page).toHaveURL(/\/sales\/challans\/$/);
}

test.describe("dispatch checking", () => {
  test("scan against the challan, see the mismatch, then complete", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto("/wholesale/dispatch/check/");
    await expect(page.getByRole("heading", { level: 1, name: "Dispatch checking" })).toBeVisible();
    await expect(page.getByTestId("dchk-empty")).toBeVisible();
    await packedChallan(page);

    await page.goto("/wholesale/dispatch/check/");
    await page.getByTestId("dchk-pick").first().click();
    await page.getByTestId("dchk-start").click();
    await expect(page.getByTestId("dchk-panel")).toBeVisible();
    await expect(page.getByTestId("dchk-complete")).toBeDisabled();

    await page.getByTestId("dchk-code").fill("Amoxycillin");
    await page.getByTestId("dchk-batch").fill("BAD");
    await page.getByTestId("dchk-scan").click();
    await expect(page.getByTestId("dchk-alert")).toContainText("no batch BAD");
    await page.getByTestId("dchk-batch").fill("B1");
    await page.getByTestId("dchk-qty").fill("3");
    await page.getByTestId("dchk-scan").click();
    await expect(page.getByTestId("dchk-alert")).toContainText("3.000 of 4.000");
    await expect(page.getByTestId("dchk-rows")).toContainText("Short");
    await expect(page.getByTestId("dchk-complete")).toBeDisabled();

    await page.getByTestId("dchk-code").fill("Nothing");
    await page.getByTestId("dchk-scan").click();
    await expect(page.getByTestId("dchk-alert")).toContainText("No medicine has this barcode");

    await page.getByTestId("dchk-code").fill("Amoxycillin");
    await page.getByTestId("dchk-qty").fill("1");
    await page.getByTestId("dchk-scan").click();
    await expect(page.getByTestId("dchk-rows")).toContainText("Matches");
    await expect(page.getByTestId("dchk-checkers")).toBeVisible();
    await page.getByTestId("dchk-complete").click();
    await expect(page.getByText("Check completed.")).toBeVisible();
    await expect(page.getByText("Checked", { exact: true })).toBeVisible();
  });
});
