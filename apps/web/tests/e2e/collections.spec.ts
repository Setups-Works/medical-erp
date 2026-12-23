import { expect, test, type Page } from "@playwright/test";
import { signUpThroughForm } from "./fixtures";

/**
 * Collection tagging (WHS-21, /wholesale/collections) on the MSW mocks: tag bills of a customer to a collector on a
 * numbered sheet, note collections (more than what is left is refused), remove one, see assigned against collected, close
 * the sheet and tag the freed bill again. Customers, collectors and bills are synthetic.
 */
async function newSheet(page: Page, bills: number) {
  await page.getByTestId("col-new").click();
  await page.getByTestId("col-salesman").click();
  await page.getByRole("option", { name: /Ravi Kumar/ }).click();
  await page.getByTestId("col-customer-picker-search").fill("Demo");
  await page.getByTestId("col-customer-picker-results").getByRole("button", { name: /Demo Regular Customer/ }).click();
  const boxes = page.getByTestId("col-open-bill").getByRole("checkbox");
  for (let i = 0; i < bills; i++) await boxes.nth(i).check();
  await page.getByTestId("col-create").click();
}

test.describe("Collection tagging", () => {
  test("tag bills, note collections, compare with the report, close and tag again", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto("/wholesale/collections/");
    await expect(page.getByTestId("col-empty")).toBeVisible();

    // A sheet needs a collector and at least one bill.
    await page.getByTestId("col-new").click();
    await page.getByTestId("col-create").click();
    await expect(page.getByText("Choose who will collect.")).toBeVisible();
    await page.keyboard.press("Escape");

    await newSheet(page, 2);
    await expect(page.getByTestId("col-drawer")).toBeVisible();
    await expect(page.getByTestId("col-lines").getByTestId("col-line")).toHaveCount(2);
    await expect(page.getByTestId("col-remaining")).toContainText("800.00");

    // Note a collection: more than what is left is refused, then a valid one.
    await page.getByTestId("col-note").first().click();
    await page.getByTestId("col-amount").fill("500.01");
    await page.getByTestId("col-action-submit").click();
    await expect(page.getByText(/At most 500.00 is left/)).toBeVisible();
    await page.getByTestId("col-amount").fill("200");
    await page.getByTestId("col-reference").fill("UPI-77");
    await page.getByTestId("col-action-submit").click();
    await expect(page.getByTestId("col-collected")).toContainText("200.00");
    await expect(page.getByTestId("col-entries").getByTestId("col-entry")).toHaveCount(1);
    await expect(page.getByTestId("col-cancel")).toHaveCount(0);

    // Remove it, then note it again.
    await page.getByTestId("col-remove-entry").click();
    await expect(page.getByTestId("col-no-entries")).toBeVisible();
    await page.getByTestId("col-note").first().click();
    await page.getByTestId("col-amount").fill("200");
    await page.getByTestId("col-action-submit").click();
    await expect(page.getByTestId("col-collected")).toContainText("200.00");

    // The report compares assigned with collected.
    await page.keyboard.press("Escape");
    await expect(page.getByTestId("col-drawer")).toBeHidden();
    await page.getByRole("radio", { name: "Assigned vs collected" }).click();
    await expect(page.getByTestId("col-report-total")).toContainText(/collected ₹200\.00/);
    await expect(page.getByTestId("col-report-row")).toContainText("Ravi Kumar");
    await page.getByRole("radio", { name: "Sheets" }).click();

    // Close the sheet: its bills are free to tag on a new one.
    await page.getByTestId("col-row").first().click();
    await page.getByTestId("col-close").click();
    await page.getByTestId("col-action-submit").click();
    await expect(page.getByTestId("col-row").first()).toContainText("Closed");
    await newSheet(page, 1);
    await expect(page.getByTestId("col-lines").getByTestId("col-line")).toHaveCount(1);
  });

  test("a bill on an open sheet can't be tagged twice, and an untouched sheet can be cancelled", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto("/wholesale/collections/");
    await newSheet(page, 1);
    await expect(page.getByTestId("col-drawer")).toBeVisible();
    await page.keyboard.press("Escape");
    await expect(page.getByTestId("col-drawer")).toBeHidden();

    await page.getByTestId("col-new").click();
    await page.getByTestId("col-customer-picker-search").fill("Demo");
    await page.getByTestId("col-customer-picker-results").getByRole("button", { name: /Demo Regular Customer/ }).click();
    await expect(page.getByTestId("col-open-bill").first()).toContainText("COL/");
    await expect(page.getByTestId("col-open-bill").first().getByRole("checkbox")).toBeDisabled();
    await page.keyboard.press("Escape");

    await page.getByTestId("col-row").first().click();
    await page.getByTestId("col-cancel").click();
    await page.getByTestId("col-action-submit").click();
    await expect(page.getByText("Give a reason.")).toBeVisible();
    await page.getByTestId("col-cancel-reason").fill("Wrong round");
    await page.getByTestId("col-action-submit").click();
    await expect(page.getByTestId("col-row").first()).toContainText("Cancelled");
  });
});
