import { expect, test, type Page } from "@playwright/test";
import { signUpThroughForm } from "./fixtures";

/** Gift vouchers and flash sales (/crm/vouchers, CRM-09) and both at the counter, on the MSW mocks. Fake data only. */
// The mocks live in the page load, so move inside the app instead of loading the address.
const go = (page: Page, to: string) => page.evaluate((path) => (window as unknown as { next: { router: { push: (p: string) => void } } }).next.router.push(path), to);

async function open(page: Page) {
  await signUpThroughForm(page);
  await page.goto("/crm/vouchers/");
  await expect(page.getByRole("heading", { level: 1, name: "Gift vouchers" })).toBeVisible();
}

async function sell(page: Page, value: string, name: string) {
  await page.getByTestId("voucher-sell").click();
  await page.getByTestId("voucher-value").fill(value);
  await page.getByTestId("voucher-recipient").fill(name);
  await page.getByTestId("voucher-save").click();
  await expect(page.getByTestId("voucher-detail")).toBeVisible();
  return page.getByTestId("voucher-code").innerText();
}

test("a voucher is sold, and refunded while unused", async ({ page }) => {
  await open(page);
  await expect(page.getByText("No vouchers yet.")).toBeVisible();
  await page.getByTestId("voucher-sell").click();
  await page.getByTestId("voucher-value").fill("10001");
  await page.getByTestId("voucher-save").click();
  await expect(page.getByText("Enter an amount above 0, up to 10000, with up to 2 decimals.")).toBeVisible();
  await page.getByRole("button", { name: "Cancel" }).click();

  expect(await sell(page, "500", "Test Friend")).toMatch(/^[A-Z2-9]{4}-[A-Z2-9]{4}-[A-Z2-9]{4}$/);
  await page.getByTestId("voucher-refund").click();
  await page.getByTestId("voucher-change-save").click();
  await expect(page.getByText("Write a reason of 3 to 200 characters.")).toBeVisible();
  await page.getByTestId("voucher-reason").fill("Changed mind");
  await page.getByTestId("voucher-change-save").click();
  await expect(page.getByTestId("voucher-history")).toContainText("Money given back");
  await expect(page.getByTestId("voucher-refund")).toHaveCount(0);
  await page.getByRole("button", { name: "Done" }).click();
  await expect(page.getByTestId("voucher-totals")).toContainText("₹0.00");
  await page.getByRole("radio", { name: "Refunded" }).click();
  await expect(page.getByText("Test Friend").first()).toBeVisible();
  expect(await page.evaluate(() => document.documentElement.scrollWidth - document.documentElement.clientWidth)).toBeLessThanOrEqual(0);
});

test("the counter takes a voucher and says what is left", async ({ page }) => {
  await open(page);
  const code = await sell(page, "1000", "Counter Friend");
  await page.getByRole("button", { name: "Done" }).click();

  await go(page, "/sales/pos/");
  await page.getByTestId("pos-search").fill("acme");
  await page.getByRole("list", { name: "Matching medicines" }).getByRole("button").first().click();
  await expect(page.getByTestId("pos-line")).toHaveCount(1);
  await page.getByTestId("pos-mode-VOUCHER").click();
  await page.getByTestId("pos-voucher-code").fill("AAAA-BBBB-CCCC");
  await expect(page.getByTestId("pos-voucher-problem")).toHaveText("There is no gift voucher with this code.");
  await page.getByTestId("pos-voucher-code").fill(code.toLowerCase());
  await expect(page.getByTestId("pos-voucher-left")).toContainText("₹1,000.00 left");
  await page.getByTestId("pos-pay").click();
  await expect(page.getByText(/INV\/26-27\//).first()).toBeVisible();

  await go(page, "/crm/vouchers/");
  await page.getByRole("button", { name: /Counter Friend/ }).click();
  await expect(page.getByTestId("voucher-history")).toContainText("Paid a bill INV/26-27/");
  await expect(page.getByTestId("voucher-refund")).toHaveCount(0);
});

test("the counter is reminded of a customer's voucher without its code", async ({ page }) => {
  test.skip(test.info().project.name === "phone", "The counter PC flow");
  await open(page);
  await go(page, "/sales/pos/");
  await page.getByTestId("pos-walk-in-more").click();
  await page.getByTestId("pos-walk-in-mobile").fill("9876500044");
  await page.getByRole("button", { name: "Save as customer" }).click();
  await page.getByTestId("pos-new-name").fill("Synthetic Holder");
  await page.getByTestId("pos-new-address").fill("1 Example Street");
  await page.getByTestId("pos-new-pin").fill("600001");
  await page.getByTestId("pos-new-city").fill("Example City");
  const state = page.getByTestId("pos-new-customer").getByRole("combobox", { name: /^State/ });
  if (await state.getByText("Choose the state").isVisible()) {
    await state.click();
    await page.getByRole("option").first().click();
  }
  await page.getByTestId("pos-new-save").click();
  await expect(page.getByTestId("pos-customer-name")).toHaveText("Synthetic Holder");
  await expect(page.getByTestId("pos-voucher-reminder")).toHaveCount(0);

  await go(page, "/crm/vouchers/");
  await page.getByTestId("voucher-sell").click();
  await page.getByTestId("voucher-value").fill("750");
  await page.getByTestId("pos-customer-picker-search").fill("Holder");
  await page.getByTestId("pos-customer-picker-results").getByRole("button").first().click();
  await page.getByTestId("voucher-save").click();
  const code = await page.getByTestId("voucher-code").innerText();
  await page.getByRole("button", { name: "Done" }).click();

  await go(page, "/sales/pos/");
  await page.getByRole("button", { name: /Walk-in customer/ }).click();
  await page.getByTestId("pos-customer-picker-search").fill("Holder");
  await page.getByTestId("pos-customer-picker-results").getByRole("button").first().click();
  const reminder = page.getByTestId("pos-voucher-reminder");
  await expect(reminder).toContainText("₹750.00 left");
  await expect(reminder).not.toContainText(code.slice(0, 9));
});

test("a flash sale needs a price for each medicine and an end after its start", async ({ page }) => {
  await open(page);
  await page.getByRole("tab", { name: "Flash sales" }).click();
  await expect(page.getByText("No flash sales yet.")).toBeVisible();
  await page.getByTestId("flash-add").click();
  await page.getByTestId("flash-name").fill("Morning prices");
  await page.getByTestId("flash-fromTime").fill("18:00");
  await page.getByTestId("flash-toTime").fill("09:00");
  await page.getByTestId("flash-save").click();
  await expect(page.getByText("Choose at least one medicine.")).toBeVisible();
  await page.getByTestId("flash-items-item-search").fill("para");
  await page.getByTestId("flash-items-item-results").getByRole("button").first().click();
  await page.getByTestId("flash-save").click();
  await expect(page.getByText("The end must be after the start.")).toBeVisible();
  await expect(page.getByText(/Enter the price of a pack for every medicine/)).toBeVisible();
  await page.getByLabel(/^Price of /).fill("20");
  await page.getByTestId("flash-fromTime").fill("00:00");
  await page.getByTestId("flash-toTime").fill("23:59");
  await page.getByTestId("flash-save").click();
  await expect(page.getByTestId("flash-form")).toHaveCount(0);
  await expect(page.getByText("Morning prices").first()).toBeVisible();
  await expect(page.getByText(/at ₹20/).first()).toBeVisible();
});
