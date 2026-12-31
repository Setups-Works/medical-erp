import { expect, test } from "@playwright/test";
import { signUpThroughForm } from "./fixtures";

/** Offers and coupons (/crm/offers, CRM-05, PRC-15) and the coupon at the counter, on the MSW mocks. Fake data only. */
test("an offer with a code is added, changed and switched off", async ({ page }) => {
  await signUpThroughForm(page);
  await page.goto("/crm/offers/");
  await expect(page.getByRole("heading", { level: 1, name: "Offers and coupons" })).toBeVisible();
  await expect(page.getByText("No offers yet.")).toBeVisible();
  await expect(page.getByTestId("offer-note")).toContainText("Prescription medicines get no offers");

  await page.getByTestId("offer-add").click();
  await page.getByTestId("offer-save").click();
  await expect(page.getByText("Enter a name, up to 100 characters.")).toBeVisible();
  await page.getByTestId("offer-name").fill("Festival ten percent");
  await page.getByTestId("offer-value").fill("101");
  await page.getByTestId("offer-save").click();
  await expect(page.getByText("Enter a percentage above 0, up to 100.")).toBeVisible();
  await page.getByTestId("offer-value").fill("10");
  await page.getByTestId("offer-couponCode").fill("fest10");
  // Enter only moves on from here (it saves from the last field), so save with the button.
  await page.getByTestId("offer-save").click();
  await expect(page.getByTestId("offer-form")).toHaveCount(0);
  await expect(page.getByText("10% off medicines").first()).toBeVisible();
  await expect(page.getByText("FEST10").first()).toBeVisible();
  expect(await page.evaluate(() => document.documentElement.scrollWidth - document.documentElement.clientWidth)).toBeLessThanOrEqual(0);

  // The same code can't be on two offers.
  await page.getByTestId("offer-add").click();
  await page.getByTestId("offer-name").fill("Second");
  await page.getByTestId("offer-value").fill("5");
  await page.getByTestId("offer-couponCode").fill("FEST10");
  await page.getByTestId("offer-save").click();
  await expect(page.getByText("Another offer that is on already uses this code.").first()).toBeVisible();
  await page.getByRole("button", { name: "Cancel" }).click();

  // Switch it off.
  await page.getByRole("button", { name: /Festival ten percent/ }).click();
  await expect(page.getByTestId("offer-couponCode")).toHaveValue("FEST10");
  await page.getByTestId("offer-active").uncheck();
  await page.getByTestId("offer-save").click();
  await expect(page.getByTestId("offer-form")).toHaveCount(0);
  await page.getByRole("radio", { name: "Running" }).click();
  await expect(page.getByText("No offer matches.")).toBeVisible();
  await page.getByRole("tab", { name: "What they gave" }).click();
  await expect(page.getByTestId("offer-usage")).toContainText("No offer was used between these days.");
});

test("a combo needs two medicines with their packs", async ({ page }) => {
  await signUpThroughForm(page);
  await page.goto("/crm/offers/");
  await page.getByTestId("offer-add").click();
  await page.getByTestId("offer-name").fill("Together");
  await page.getByTestId("offer-form").getByRole("combobox", { name: "Kind" }).click();
  await page.getByRole("option", { name: "Combo" }).click();
  await page.getByTestId("offer-value").fill("5");
  await page.getByTestId("offer-save").click();
  await expect(page.getByText("Choose at least two medicines for a combo.")).toBeVisible();
});

test("the counter explains a code it can't use", async ({ page }) => {
  await signUpThroughForm(page);
  await page.goto("/sales/pos/");
  await page.getByTestId("pos-search").fill("acme");
  await page.getByRole("list", { name: "Matching medicines" }).getByRole("button").first().click();
  await expect(page.getByTestId("pos-line")).toHaveCount(1);
  await page.getByTestId("pos-coupon").fill("NOPE");
  await page.getByTestId("pos-coupon").press("Enter");
  await expect(page.getByTestId("pos-coupon-problem")).toHaveText("There is no offer with this code.");
  await page.getByTestId("pos-coupon").fill("");
  await page.getByRole("button", { name: "Remove", exact: true }).click();
  await expect(page.getByTestId("pos-coupon-problem")).toHaveCount(0);
});

test("the counter takes an offer off by itself and the page counts it", async ({ page }) => {
  await signUpThroughForm(page);
  await page.goto("/crm/offers/");
  await page.getByTestId("offer-add").click();
  await page.getByTestId("offer-name").fill("Ten off");
  await page.getByTestId("offer-value").fill("10");
  await page.getByTestId("offer-save").click();
  await expect(page.getByTestId("offer-form")).toHaveCount(0);

  // The mocks live in this page load, so move inside the app instead of loading the address.
  const go = (to: string) => page.evaluate((path) => (window as unknown as { next: { router: { push: (p: string) => void } } }).next.router.push(path), to);
  await go("/sales/pos/");
  await page.getByTestId("pos-search").fill("acme");
  await page.getByRole("list", { name: "Matching medicines" }).getByRole("button").first().click();
  await expect(page.getByTestId("pos-offers")).toContainText("Ten off");
  await expect(page.getByTestId("pos-total-offerDiscount")).toContainText("₹");
  const [before, off] = await Promise.all(["pos-total-subTotal", "pos-total-offerDiscount"].map((id) => page.getByTestId(id).innerText()));
  const paise = (text: string | undefined) => Math.round(Number((text ?? "").replace(/[^0-9.]/g, "")) * 100);
  expect(paise(off)).toBe(Math.round(paise(before) / 10));
});
