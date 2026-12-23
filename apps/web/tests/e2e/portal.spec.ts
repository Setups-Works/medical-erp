import { expect, test, type Page } from "@playwright/test";
import { signUpThroughForm } from "./fixtures";

/** Retailer portal (WHS-10) on the MSW mocks: the one-time link, ordering, withdraw, dues, sign in and the distributor's side. */
const PASSWORD = "sample shop 24";

async function open(page: Page) {
  await page.goto("/portal/?link=mock-portal-link");
  await expect(page.getByTestId("portal-shop-code")).toHaveText("K7QM-2XRA-9TBD");
  await page.getByLabel("Password", { exact: false }).first().fill(PASSWORD);
  await page.getByLabel("Type it again", { exact: false }).first().fill(PASSWORD);
  await page.getByRole("button", { name: "Save and start ordering" }).click();
  await expect(page.getByRole("heading", { name: "Sample Wholesale Pharma" })).toBeVisible();
}

async function add(page: Page, name: RegExp) {
  await page.getByTestId("portal-items-search").fill("amox");
  await page.getByTestId("portal-items-results").getByRole("button", { name }).click();
}

const fits = (page: Page) => page.evaluate(() => document.documentElement.scrollWidth <= window.innerWidth);

test.describe("retailer portal", () => {
  test("set a password, order at the shop's own rate, then withdraw", async ({ page }) => {
    await open(page);
    await add(page, /Amoxy Drops/);
    await expect(page.getByText(/has no rate for you yet/).first()).toBeVisible();
    await add(page, /Amoxycillin 500 Capsule/);
    await page.getByTestId("portal-qty").fill("20");
    // 20 at 80 less 10% = 1440, and 10 + 1 gives 2 free.
    await expect(page.getByTestId("portal-total")).toContainText("1,440.00");
    expect(await fits(page)).toBe(true);
    await page.evaluate(() => sessionStorage.setItem("meno.mock.trade", "changed"));
    await page.getByTestId("portal-send").click();
    await expect(page.getByText(/changed since you looked/)).toBeVisible();
    await page.getByTestId("portal-send").click();
    const order = page.getByTestId("portal-order");
    await expect(order).toContainText("Waiting for an answer");
    await page.getByTestId("portal-withdraw").click();
    await page.getByTestId("portal-withdraw-confirm").click();
    await expect(page.getByText("Say why.")).toBeVisible();
    await page.getByTestId("portal-withdraw-reason").fill("Ordered twice");
    await page.getByTestId("portal-withdraw-confirm").click();
    await expect(order).toContainText("Cancelled");
    await expect(order).toContainText("Ordered twice");
  });

  test("outstanding, sign out, a used link, a wrong password and sign in", async ({ page }) => {
    await open(page);
    await page.getByRole("tab", { name: "Outstanding" }).click();
    await expect(page.getByTestId("portal-outstanding")).toContainText("5,400.00");
    await expect(page.getByRole("cell", { name: /INV\/26-27\/00012/ })).toBeVisible();
    expect(await fits(page)).toBe(true);
    await page.getByTestId("portal-sign-out").click();
    await expect(page.getByTestId("portal-sign-in")).toBeVisible();
    await page.goto("/portal/?link=mock-portal-link");
    await expect(page.getByText(/already used or has expired/)).toBeVisible();
    await page.getByRole("link", { name: "sign in with your shop code" }).click();
    const form = page.getByTestId("portal-sign-in");
    await form.getByLabel("Shop code", { exact: false }).fill("k7qm");
    await form.getByRole("button", { name: "Sign in" }).click();
    await expect(form.getByText(/12 letters and numbers/)).toBeVisible();
    await form.getByLabel("Shop code", { exact: false }).fill("k7qm 2xra 9tbd");
    await form.getByLabel("Password", { exact: false }).first().fill("not the one");
    await form.getByRole("button", { name: "Sign in" }).click();
    await expect(form.getByText("The shop code or password isn't right.")).toBeVisible();
    await form.getByLabel("Password", { exact: false }).first().fill(PASSWORD);
    await page.keyboard.press("Enter");
    await expect(page.getByRole("heading", { name: "Sample Wholesale Pharma" })).toBeVisible();
  });

  test("the distributor gives access, changes what they see and ends it", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto("/wholesale/distributor-orders/");
    await page.getByRole("tab", { name: "Retailers" }).click();
    await page.getByTestId("portal-give").click();
    await page.getByTestId("customer-pick-search").fill("example");
    await page.getByTestId("customer-pick-results").getByRole("button").first().click();
    await page.getByTestId("portal-give-submit").click();
    await expect(page.getByTestId("portal-new-link")).toContainText("/portal/?link=");
    await page.getByRole("button", { name: "Done" }).click();
    const list = page.getByTestId("portal-accesses");
    await expect(list).toContainText("Link not used yet");
    await list.getByRole("button", { name: /show only whether there is stock/ }).click();
    await expect(list).toContainText("In stock or not");
    await list.getByRole("button", { name: /^New link for/ }).click();
    await expect(page.getByTestId("portal-new-link")).toBeVisible();
    await page.getByRole("button", { name: "Done" }).click();
    await list.getByRole("button", { name: /^End portal access of/ }).click();
    await page.getByRole("button", { name: "End access" }).click();
    await expect(list).toContainText("Ended");
  });
});
