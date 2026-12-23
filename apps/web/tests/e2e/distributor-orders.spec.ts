import { expect, test, type Page } from "@playwright/test";
import { signUpThroughForm } from "./fixtures";

/** Distributor orders (MKT-03) on the MSW mocks: link, order with a scheme, match, a changed price, a waiting order, withdraw, invite. */
const flag = (page: Page, v: string) => page.evaluate((x) => sessionStorage.setItem("meno.mock.trade", x), v);

async function link(page: Page) {
  await signUpThroughForm(page);
  await page.goto("/wholesale/distributor-orders/");
  await page.getByRole("tab", { name: "Distributors" }).click();
  await page.getByTestId("trade-join").click();
  await page.getByTestId("trade-code").fill("k7qm 2xra 9tbd");
  await page.getByTestId("trade-supplier-search").fill("sample");
  await page.getByTestId("trade-supplier-results").getByRole("button", { name: /Sample Distributors/ }).click();
  await page.getByTestId("trade-join-submit").click();
  await expect(page.getByText("Sample Wholesale Pharma").first()).toBeVisible();
}

async function add(page: Page, name: RegExp) {
  await page.getByTestId("trade-items-search").fill("amox");
  await page.getByTestId("trade-items-results").getByRole("button", { name }).click();
}

test.describe("distributor orders", () => {
  test("order at the live rate and scheme, then withdraw", async ({ page }) => {
    await link(page);
    await page.getByTestId("trade-new").click();
    await add(page, /Amoxycillin 500 Capsule/);
    await page.getByTestId("trade-qty").fill("20");
    // 20 at 80 less 10% = 1440, and 10 + 1 gives 2 free.
    await expect(page.getByTestId("trade-total")).toContainText("1,440.00");
    await expect(page.getByTestId("trade-lines").getByRole("cell", { name: "2", exact: true })).toBeVisible();
    await flag(page, "changed");
    await page.getByTestId("trade-send").click();
    await expect(page.getByText(/changed since you looked/)).toBeVisible();
    await page.getByTestId("trade-send").click();
    await expect(page.getByTestId("trade-drawer")).toContainText("SO/26-27/00001");
    await page.getByTestId("trade-withdraw").click();
    await page.getByTestId("trade-withdraw-confirm").click();
    await expect(page.getByText("Say why.")).toBeVisible();
    await page.getByTestId("trade-withdraw-reason").fill("Ordered twice");
    await page.getByTestId("trade-withdraw-confirm").click();
    await expect(page.getByTestId("trade-drawer")).toContainText("Withdrawn");
  });

  test("an unmatched medicine is matched first; one without a rate can't be added", async ({ page }) => {
    await link(page);
    await page.getByTestId("trade-new").click();
    await add(page, /Amoxy Drops/);
    await expect(page.getByText(/has no rate for you/)).toBeVisible();
    await add(page, /Amoxy Plus 625/);
    await page.getByTestId("trade-match-add").click();
    await expect(page.getByText("Yours: Amoxy Plus 625")).toBeVisible();
    await expect(page.getByTestId("trade-send")).toBeEnabled();
  });

  test("an order the distributor can't take waits and is sent again", async ({ page }) => {
    await link(page);
    await flag(page, "down");
    await page.getByTestId("trade-new").click();
    await add(page, /Amoxycillin 500 Capsule/);
    await expect(page.getByTestId("trade-send")).toBeEnabled();
    await page.getByTestId("trade-send").click();
    await expect(page.getByTestId("trade-drawer")).toContainText("Not sent yet");
    await flag(page, "up");
    await page.getByTestId("trade-send-again").click();
    await expect(page.getByTestId("trade-drawer")).toContainText("SO/26-27/00001");
  });

  test("invite a retailer and cancel the code", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto("/wholesale/distributor-orders/");
    await page.getByRole("tab", { name: "Retailers" }).click();
    await page.getByTestId("trade-invite").click();
    await page.getByTestId("customer-pick-search").fill("example");
    await page.getByTestId("customer-pick-results").getByRole("button", { name: /Example Medicals/ }).click();
    await page.getByTestId("trade-invite-submit").click();
    await expect(page.getByTestId("trade-new-code")).toHaveText("ABCD-EFGH-JKMN");
    await page.getByRole("button", { name: "Done" }).click();
    await page.getByRole("button", { name: "Cancel code" }).click();
    await page.getByRole("dialog").getByRole("button", { name: "Cancel code" }).click();
    await expect(page.getByText("Ended")).toBeVisible();
  });
});
