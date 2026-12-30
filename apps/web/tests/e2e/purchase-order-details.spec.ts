import { expect, test, type Page } from "@playwright/test";
import { signUpThroughForm } from "./fixtures";

/**
 * Purchase order details (/purchase/orders/detail?id=, PUR-13 partly) on the MSW mocks: opened from the list, the lines and
 * subtotal, the honest "Receiving" note (no received quantity or status), issuing and cancelling from the page, a stale
 * answer, an unknown id, and a person without the permission. Suppliers and medicines are synthetic.
 */
const SAMPLE = "/purchase/orders/detail/?id=00000000-0000-4000-8000-000000000c01";

async function createDraft(page: Page) {
  await page.goto("/purchase/orders/new/");
  await page.getByTestId("po-supplier-picker-results").getByRole("button", { name: /Sample Distributors/ }).click();
  await page.getByTestId("pos-edit-save").click();
  await page.getByTestId("pos-search").fill("amox");
  await page.getByTestId("pos-matches").getByRole("button", { name: /Amoxycillin 500 Capsule/ }).click();
  await page.locator('[data-cell="0:0"]').fill("4");
  await page.getByTestId("pos-save").click();
  await expect(page).toHaveURL(/\/purchase\/orders\/$/);
}

test.describe("purchase order details", () => {
  test("an issued order is emailed to the supplier and every attempt is listed", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto(SAMPLE);
    await expect(page.getByTestId("po-title")).toHaveText("HO/26-27/900001");
    await expect(page.getByTestId("po-send")).toHaveCount(0);
    await page.getByTestId("po-page-issue").click();
    await page.getByTestId("confirm-action").click();

    await page.evaluate(() => sessionStorage.setItem("meno.mock.purchaseorders", "mailfail"));
    await page.getByTestId("po-email").click();
    await expect(page.getByText("It goes to orders@sample.test")).toBeVisible();
    await page.getByTestId("confirm-action").click();
    await expect(page.getByText("The order could not be emailed.")).toBeVisible();
    await expect(page.getByTestId("po-emails")).toContainText("Could not be emailed to orders@sample.test");

    await page.evaluate(() => sessionStorage.removeItem("meno.mock.purchaseorders"));
    await page.getByTestId("po-email").click();
    await page.getByTestId("confirm-action").click();
    await expect(page.getByTestId("po-emails")).toContainText("Emailed to orders@sample.test");
    await expect(page.getByTestId("po-email")).toHaveText("Email it again");
    expect(await page.evaluate(() => document.documentElement.scrollWidth <= window.innerWidth)).toBe(true);
  });

  test("opens from the list and shows the order, its lines and an honest receiving note", async ({ page }) => {
    await signUpThroughForm(page);
    await createDraft(page);
    await page.getByTestId("po-page-link").first().click();
    await expect(page).toHaveURL(/\/purchase\/orders\/detail\/\?id=/);
    await expect(page.getByTestId("po-title")).toHaveText(/HO\/\d\d-\d\d\/00000\d/);
    await expect(page.getByText("Draft", { exact: true }).first()).toBeVisible();
    await expect(page.getByTestId("po-summary")).toContainText("Sample Distributors");
    await expect(page.getByTestId("po-line")).toHaveCount(1);
    await expect(page.getByTestId("po-lines")).toContainText("Amoxycillin 500 Capsule");
    await expect(page.getByTestId("po-subtotal")).toContainText(/\d/);
    await expect(page.getByTestId("po-step-created")).toBeVisible();
    await expect(page.getByTestId("po-step-issued")).toHaveCount(0);
    await expect(page.getByTestId("po-receiving")).toContainText("Not issued yet");
    await page.getByTestId("po-supplier-link").click();
    await expect(page).toHaveURL(/\/masters\/suppliers\/detail\/\?id=/);
  });

  test("the drawer links to the full page", async ({ page }) => {
    await signUpThroughForm(page);
    await createDraft(page);
    await page.getByRole("button", { name: /^Open HO\// }).click();
    await page.getByTestId("po-drawer-page-link").click();
    await expect(page).toHaveURL(/\/purchase\/orders\/detail\/\?id=/);
    await expect(page.getByTestId("po-details")).toBeVisible();
  });

  test("issue a draft from the page, then cancel it with a reason", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto(SAMPLE);
    await expect(page.getByTestId("po-title")).toHaveText("HO/26-27/900001");
    await expect(page.getByTestId("po-line")).toHaveCount(2);
    await page.getByTestId("po-page-issue").click();
    await page.getByTestId("confirm-action").click();
    await expect(page.getByTestId("po-step-issued")).toBeVisible();
    await expect(page.getByTestId("po-page-issue")).toHaveCount(0);

    await page.getByTestId("po-page-cancel").click();
    await page.getByTestId("po-cancel-confirm").click();
    await expect(page.getByText("Say why you are cancelling")).toBeVisible();
    await page.getByTestId("po-cancel-reason").fill("Ordered twice by mistake");
    await page.getByTestId("po-cancel-confirm").click();
    await expect(page.getByTestId("po-step-cancelled")).toBeVisible();
    await expect(page.getByTestId("po-summary")).toContainText("Ordered twice by mistake");
    await expect(page.getByTestId("po-page-cancel")).toHaveCount(0);
  });

  test("a stale order says so instead of changing it", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto(SAMPLE);
    await expect(page.getByTestId("po-details")).toBeVisible();
    await page.evaluate(() => sessionStorage.setItem("meno.mock.purchaseorders", "conflict"));
    await page.getByTestId("po-page-issue").click();
    await page.getByTestId("confirm-action").click();
    await expect(page.getByTestId("po-issue-error")).toContainText("Someone else changed this order just now");
  });

  test("an unknown order shows the friendly not-found message", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto("/purchase/orders/detail/?id=00000000-0000-4000-8000-0000000000ff");
    await expect(page.getByTestId("po-not-found")).toContainText("This purchase order doesn't exist");
    await page.getByRole("link", { name: "Back to purchase orders" }).click();
    await expect(page).toHaveURL(/\/purchase\/orders\/$/);
  });

  test("a person without the permission is turned away", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto("/invite?token=demo-invite");
    await page.getByLabel("Your name").fill("Test Cashier");
    await page.getByLabel("Mobile").fill("9876543299");
    await page.getByLabel(/^Password/).fill("e2e-pass-12345");
    await page.getByLabel("Type it again").fill("e2e-pass-12345");
    await page.getByRole("button", { name: "Join and sign in" }).click();
    await expect(page).toHaveURL(/\/dashboard\/$/);
    await page.goto(SAMPLE);
    await expect(page.getByTestId("po-denied")).toContainText("You don’t have permission to see purchase orders.");
    await expect(page.getByTestId("po-page-issue")).toHaveCount(0);
  });
});
