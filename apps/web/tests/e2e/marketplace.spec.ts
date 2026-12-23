import { expect, test, type Page } from "@playwright/test";
import { signUpThroughForm } from "./fixtures";

/** Distributor marketplace (PUR-18) on the MSW mocks: load a price list, compare with a live distributor, order from both. */
const flag = (page: Page, v: string) => page.evaluate((x) => sessionStorage.setItem("meno.mock.trade", x), v);
const CSV = ["Item Name,Packing,Rate,Disc,Scheme,Stock", "Amoxycillin 500 Capsule,strip of 10,70.00,0,,500", "Amoxy Forte Tab,strip of 10,55.00,5,10+1,Available", "Broken Line,strip of 10,call us,,,"].join("\n");

async function linkDistributor(page: Page) {
  await page.goto("/wholesale/distributor-orders/");
  await page.getByRole("tab", { name: "Distributors" }).click();
  await page.getByTestId("trade-join").click();
  await page.getByTestId("trade-code").fill("k7qm 2xra 9tbd");
  await page.getByTestId("trade-supplier-search").fill("sample");
  await page.getByTestId("trade-supplier-results").getByRole("button", { name: /Sample Distributors/ }).click();
  await page.getByTestId("trade-join-submit").click();
  await expect(page.getByText("Sample Wholesale Pharma").first()).toBeVisible();
}

/** Without a reload: the mock distributor link lives in the page. The router works the same on a phone, where the menu is closed. */
async function openMarketplace(page: Page) {
  await page.evaluate(() => (window as unknown as { next: { router: { push: (href: string) => void } } }).next.router.push("/purchase/marketplace/"));
  await expect(page.getByTestId("marketplace")).toBeVisible({ timeout: 30_000 });
}

async function loadList(page: Page) {
  await page.getByRole("tab", { name: "Price lists" }).click();
  await page.getByTestId("lists-load").click();
  await page.getByTestId("list-supplier-search").fill("demo");
  await page.getByTestId("list-supplier-results").getByRole("button", { name: /Demo Pharma Traders/ }).click();
  await page.getByTestId("list-file").setInputFiles({ name: "rates.csv", mimeType: "text/csv", buffer: Buffer.from(CSV) });
  await expect(page.getByTestId("list-bad")).toContainText("1 of 3 lines can't be read");
  await expect(page.getByTestId("list-save")).toHaveText("Load 2 lines");
  await page.getByTestId("list-save").click();
  await expect(page.getByTestId("lists-table")).toContainText("Demo Pharma Traders");
}

async function search(page: Page, text: string) {
  await page.getByRole("tab", { name: "Compare and order" }).click();
  await page.getByTestId("market-search").fill(text);
}

test.describe("distributor marketplace", () => {
  test("compare a live distributor with a price list and order from the best for the quantity", async ({ page }) => {
    await signUpThroughForm(page);
    await linkDistributor(page);
    await openMarketplace(page);
    await loadList(page);
    await search(page, "amoxycillin");
    const card = page.getByTestId("market-item").filter({ hasText: "Amoxycillin 500 Capsule" });
    await expect(card.getByTestId("market-offer")).toHaveCount(2);
    await expect(card.getByTestId("market-offer").first()).toContainText("Demo Pharma Traders");
    await card.getByTestId("market-add").click();
    await expect(page.getByTestId("market-total")).toContainText("70.00");
    // 20 packs: 72 with 10 + 1 is 1,440 for 22 packs, cheaper each than 70 without a scheme.
    await page.getByTestId("market-qty").fill("20");
    await expect(page.getByTestId("market-total")).toContainText("1,440.00");
    await expect(page.getByTestId("market-totals")).toContainText("Sample Wholesale Pharma");
    await flag(page, "changed");
    await page.getByTestId("market-order").click();
    await expect(page.getByText(/changed since you looked/)).toBeVisible();
    await expect(page.getByTestId("market-order")).toBeEnabled();
    await page.getByTestId("market-order").click();
    await expect(page.getByTestId("market-placed")).toContainText("SO/26-27/00001");
    await expect(page.getByTestId("market-basket")).toHaveCount(0);
  });

  test("match a line, order from two distributors, and retry only the one that failed", async ({ page }) => {
    await signUpThroughForm(page);
    await linkDistributor(page);
    await openMarketplace(page);
    await loadList(page);
    await page.getByTestId("list-lines").getByTestId("list-match").first().click();
    await page.getByTestId("offer-match-search").fill("para");
    await page.getByTestId("offer-match-results").getByRole("button").first().click();
    await expect(page.getByText("Every line is matched to a medicine.")).toBeVisible();
    await search(page, "amox");
    await page.getByRole("button", { name: "Order Amoxycillin 500 Capsule from Sample Wholesale Pharma" }).click();
    await page.getByTestId("market-item").filter({ hasText: "Amoxy Forte Tab" }).getByTestId("market-choose").click();
    await flag(page, "fail");
    await expect(page.getByTestId("market-order")).toHaveText("Place 2 orders");
    await page.getByTestId("market-order").click();
    await expect(page.getByTestId("market-placed")).toContainText("1 of 2 orders couldn't be placed");
    await expect(page.getByTestId("market-qty")).toHaveCount(1);
    await flag(page, "ok");
    await page.getByTestId("market-order").click();
    await expect(page.getByTestId("market-placed")).toContainText("Ready to send");
    await expect(page.getByTestId("market-basket")).toHaveCount(0);
  });

  test("the basket works from the keyboard and refuses a wrong quantity", async ({ page }) => {
    await signUpThroughForm(page);
    await linkDistributor(page);
    await openMarketplace(page);
    await page.keyboard.press("/");
    await expect(page.getByTestId("market-search")).toBeFocused();
    await page.keyboard.type("amoxycillin");
    await page.getByTestId("market-add").focus();
    await page.keyboard.press("Enter");
    await expect(page.getByTestId("market-qty")).toBeFocused();
    await page.keyboard.type("0");
    await expect(page.getByTestId("market-lines").getByRole("alert")).toBeVisible();
    await expect(page.getByTestId("market-order")).toBeDisabled();
    await page.getByTestId("market-qty").fill("3");
    await page.keyboard.press("Enter");
    await expect(page.getByTestId("market-search")).toBeFocused();
    await expect(page.getByTestId("market-total")).toContainText("216.00");
  });
});
