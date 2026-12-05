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
  await page.getByTestId("po-medicine-picker-search").fill("amox");
  await page.getByTestId("po-medicine-picker-results").getByRole("button", { name: /Amoxycillin 500 Capsule/ }).click();
  await page.getByTestId("po-qty").first().fill("4");
  await page.getByRole("button", { name: "Create order" }).click();
  await expect(page).toHaveURL(/\/purchase\/orders\/$/);
}

test.describe("purchase order details", () => {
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
    await expect(page.getByTestId("po-receiving")).toContainText("Received quantity for each line is not available yet");
    await expect(page.getByTestId("po-receiving")).not.toContainText(/partly received:|0\.000/);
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
