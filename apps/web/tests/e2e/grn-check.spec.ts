import { expect, test, type Locator, type Page } from "@playwright/test";
import { signUpThroughForm } from "./fixtures";

/**
 * GRN check-in (WHS-19, the "Goods received" tab of /wholesale/dispatch/check) on the MSW mocks: a goods received note is
 * recorded, picked on the tab, scanned onto racks (a short scan, an unknown rack, a batch that is not on the note), and
 * the check completes only when everything matches. Suppliers and medicines are synthetic.
 */
const MONTHS = ["January", "February", "March", "April", "May", "June", "July", "August", "September", "October", "November", "December"];

async function pickExpiry(page: Page, box: Locator, monthsAhead: number, day: number) {
  await box.getByRole("button").click();
  const next = page.getByRole("button", { name: "Next month" });
  for (let i = 0; i < monthsAhead; i++) await next.click();
  const d = new Date(new Date().getFullYear(), new Date().getMonth() + monthsAhead, day);
  await page.getByRole("button", { name: `${d.getDate()} ${MONTHS[d.getMonth()]} ${d.getFullYear()}`, exact: true }).click();
}

/** Records a one-line note (Amoxycillin, batch B101, 10 received, 2 damaged: 8 to put on racks). */
async function recordNote(page: Page) {
  await page.goto("/purchase/grn/new/");
  await page.getByTestId("grn-supplier-picker-results").getByRole("button", { name: /Sample Distributors/ }).click();
  await page.getByTestId("grn-medicine-picker-search").fill("amox");
  await page.getByTestId("grn-medicine-picker-results").getByRole("button", { name: /Amoxycillin 500 Capsule/ }).click();
  const line = page.getByTestId("grn-line").first();
  await line.getByTestId("grn-batch").fill("B101");
  await pickExpiry(page, line.locator("[data-kind=date]").filter({ hasText: "Expiry date" }), 24, 15);
  await line.getByTestId("grn-mrp").fill("125.5");
  await line.getByTestId("grn-received").fill("10");
  await line.getByTestId("grn-damaged").fill("2");
  await page.getByRole("button", { name: "Save goods received note" }).click();
  await expect(page).toHaveURL(/\/purchase\/grn\/$/);
}

test.describe("GRN check-in", () => {
  test("scan a goods received note onto racks, see the mismatch, then complete", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto("/wholesale/dispatch/check/");
    await page.getByTestId("dchk-tab-goods").click();
    await expect(page.getByTestId("gchk-empty")).toBeVisible();
    await recordNote(page);

    await page.goto("/wholesale/dispatch/check/");
    await page.getByTestId("dchk-tab-goods").click();
    await page.getByTestId("gchk-pick").first().click();
    await page.getByTestId("gchk-start").click();
    await expect(page.getByTestId("gchk-panel")).toBeVisible();
    await expect(page.getByTestId("gchk-rows")).toContainText("8.000");
    await expect(page.getByTestId("gchk-complete")).toBeDisabled();

    // A rack that is not one of the branch's racks is refused in words.
    await page.getByTestId("gchk-code").fill("Amoxycillin");
    await page.getByTestId("gchk-batch").fill("B101");
    await page.getByTestId("gchk-rack").fill("NOPE");
    await page.getByTestId("gchk-scan").click();
    await expect(page.getByTestId("gchk-alert")).toContainText("not an active rack");

    await page.getByTestId("gchk-rack").fill("a-1");
    await page.getByTestId("gchk-qty").fill("5");
    await page.getByTestId("gchk-scan").click();
    await expect(page.getByTestId("gchk-alert")).toContainText("5.000 of 8.000");
    await expect(page.getByTestId("gchk-rows")).toContainText("Short");
    await expect(page.getByTestId("gchk-complete")).toBeDisabled();

    // A batch that is not on the note is saved so the alert is visible, and blocks completing until it is removed.
    await page.getByTestId("gchk-code").fill("Amoxycillin");
    await page.getByTestId("gchk-batch").fill("ZZ9");
    await page.getByTestId("gchk-qty").fill("1");
    await page.getByTestId("gchk-scan").click();
    await expect(page.getByTestId("gchk-alert")).toContainText("is not on this note");
    await expect(page.getByTestId("gchk-rows")).toContainText("Not on note");
    await page.getByTestId("gchk-scans").getByTestId("gchk-remove").last().click();
    await expect(page.getByTestId("gchk-scans").getByTestId("gchk-remove")).toHaveCount(1);

    await page.getByTestId("gchk-code").fill("Amoxycillin");
    await page.getByTestId("gchk-batch").fill("B101");
    await page.getByTestId("gchk-rack").fill("B-2");
    await page.getByTestId("gchk-qty").fill("3");
    await page.getByTestId("gchk-scan").click();
    await expect(page.getByTestId("gchk-alert")).toContainText("matches the note");
    await expect(page.getByTestId("gchk-rows")).toContainText("A-1, B-2");
    await expect(page.getByTestId("gchk-complete")).toBeEnabled();
    await page.getByTestId("gchk-complete").click();
    await expect(page.getByText("Check completed. The goods are on their racks.")).toBeVisible();
    await expect(page.getByTestId("gchk-form")).toHaveCount(0);
    await expect(page.getByTestId("gchk-panel")).toContainText("Checked");
  });
});
