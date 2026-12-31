import { expect, test, type Page } from "@playwright/test";
import { signUpThroughForm } from "./fixtures";

/**
 * Sales orders (WHS-01) on the MSW mocks: the empty list, creating an order end to end (customer, source, two medicines,
 * a free quantity and a discount, the subtotal, a repeated medicine refused, the customer's discount cap), the order in the
 * list as a draft, confirming it, the credit limit refusing a second one, cancelling with a reason, the pending filter,
 * a stale answer, the numbering-not-set-up message, validation, a failed load and a person without the permission.
 * Customers and medicines are synthetic.
 */
const list = (page: Page) => page.locator('[data-testid="so-table"], [data-testid="so-list"]');
const setFlag = (page: Page, value: string | null) =>
  page.evaluate((v) => (v === null ? sessionStorage.removeItem("meno.mock.salesorders") : sessionStorage.setItem("meno.mock.salesorders", v)), value);

async function pickCustomer(page: Page, name = "Example Medicals") {
  await page.getByTestId("so-customer-picker-results").getByRole("button", { name: new RegExp(name) }).click();
  await expect(page.getByTestId("so-customer-name")).toHaveText(name);
}

async function chooseSource(page: Page, label = "Phone") {
  await page.getByRole("combobox", { name: /Came in by/ }).click();
  await page.getByRole("option", { name: label }).click();
  // The closing list hands the focus back to its box; typing before that would lose the focus halfway.
  await expect(page.getByRole("combobox", { name: /Came in by/ })).toBeFocused();
}

/** Leaves the first dialog (who the order is for) for the billing screen. */
async function start(page: Page) {
  await page.getByTestId("so-start").click();
  await expect(page.getByTestId("so-details")).toBeHidden();
}

async function addMedicine(page: Page, search: string, name: RegExp) {
  await page.getByTestId("so-medicine-picker-search").fill(search);
  await page.getByTestId("so-medicine-picker-results").getByRole("button", { name }).click();
}

const qty = (page: Page, i = 0) => page.getByTestId("so-qty").nth(i);
const free = (page: Page, i = 0) => page.getByTestId("so-free").nth(i);
const rate = (page: Page, i = 0) => page.getByTestId("so-rate").nth(i);
const discount = (page: Page, i = 0) => page.getByTestId("so-discount").nth(i);

/** Creates a draft with one line (qty 4 at 100 = 400 before any discount) and returns to the list. */
async function createDraft(page: Page, customer = "Example Medicals", quantity = "4") {
  await page.getByTestId("so-new").click();
  await pickCustomer(page, customer);
  await chooseSource(page);
  await start(page);
  await addMedicine(page, "amox", /Amoxycillin 500 Capsule/);
  await qty(page).fill(quantity);
  await rate(page).fill("100");
  await discount(page).fill("");
  await page.getByRole("button", { name: "Save order" }).click();
  await expect(page).toHaveURL(/\/sales\/orders\/$/);
}

test.describe("sales orders", () => {
  test("an empty list says so and offers a new order", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto("/sales/orders/");
    await expect(page.getByRole("heading", { level: 1, name: "Sales orders" })).toBeVisible();
    await expect(page.getByText("No sales orders yet.")).toBeVisible();
    await expect(page.getByTestId("so-how")).toContainText("Open a draft to change it");
    await page.getByTestId("so-new").click();
    await expect(page).toHaveURL(/\/sales\/orders\/new\/$/);
    await expect(page.getByTestId("so-form")).toBeVisible();
  });

  test("create an order with a free quantity and a discount, see it as a draft, confirm it", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto("/sales/orders/");
    await page.getByTestId("so-new").click();
    await pickCustomer(page);
    // The customer's credit position and discount cap show at once.
    await expect(page.getByTestId("so-terms")).toContainText("Credit limit");
    await expect(page.getByTestId("so-terms")).toContainText("10.00 %");
    await chooseSource(page, "WhatsApp");
    await start(page);

    await addMedicine(page, "amox", /Amoxycillin 500 Capsule/);
    // The discount starts at the customer's own default (5 %); the rate is typed.
    await expect(discount(page)).toHaveValue("5");
    await qty(page).fill("2");
    await free(page).fill("1");
    await rate(page).fill("100");
    await expect(page.getByTestId("so-amount").first()).toHaveText("₹190.00");
    await addMedicine(page, "paracetamol 650", /Paracetamol 650 Tablet/);
    await qty(page, 1).fill("3");
    await rate(page, 1).fill("10");
    await discount(page, 1).fill("0");
    await expect(page.getByTestId("so-subtotal")).toHaveText("₹220.00");

    // The same medicine again is refused, not added as a second line.
    await page.getByTestId("so-medicine-picker-search").fill("amox");
    await page.getByTestId("so-medicine-picker-results").getByRole("button", { name: /Amoxycillin 500 Capsule/ }).click();
    await expect(page.getByTestId("so-add-error")).toContainText("already on the order");
    await expect(page.getByTestId("so-line")).toHaveCount(2);

    await page.getByTestId("so-notes").fill("Deliver before noon");
    await page.getByRole("button", { name: "Save order" }).click();
    await expect(page).toHaveURL(/\/sales\/orders\/$/);
    await expect(page.getByText(/Sales order SO\/\d\d-\d\d\/00001 created as a draft\./)).toBeVisible();

    const open = page.getByRole("button", { name: /Open SO\/.*\/00001/ });
    await expect(open).toBeVisible();
    await expect(list(page).getByText("Draft", { exact: true })).toBeVisible();
    await expect(page.getByText("Example Medicals").first()).toBeVisible();

    await open.click();
    const drawer = page.getByTestId("so-drawer");
    await expect(drawer).toContainText("Amoxycillin 500 Capsule");
    await expect(drawer).toContainText("Paracetamol 650 Tablet");
    await expect(drawer).toContainText("Deliver before noon");
    await expect(page.getByTestId("so-drawer-subtotal")).toHaveText("₹220.00");
    await page.keyboard.press("Escape");
    await expect(drawer).toBeHidden();

    await page.getByRole("button", { name: /^Confirm SO\// }).click();
    await page.getByTestId("confirm-action").click();
    await expect(list(page).getByText("Confirmed", { exact: true })).toBeVisible();
    await expect(page.getByRole("button", { name: /^Confirm SO\// })).toHaveCount(0);
  });

  test("a draft is changed from its drawer; a stale one and a confirmed one are refused", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto("/sales/orders/");
    await createDraft(page);
    await page.getByRole("button", { name: /Open SO\// }).click();
    await page.getByTestId("so-drawer-edit").click();
    await expect(page).toHaveURL(/\/sales\/orders\/edit\/\?id=/);
    await expect(page.getByRole("heading", { level: 1 })).toContainText("Change SO/");
    await expect(page.getByTestId("so-party-name")).toHaveText("Example Medicals");
    await expect(qty(page)).toHaveValue("4");
    await expect(rate(page)).toHaveValue("100");
    await qty(page).fill("6");
    await page.getByTestId("so-notes").fill("Two more strips");
    await expect(page.getByTestId("so-subtotal")).toContainText("600.00");
    await setFlag(page, "conflict");
    await page.getByRole("button", { name: "Save changes" }).click();
    await expect(page.getByTestId("so-form")).toContainText("Someone else changed this order just now, so your changes were not saved.");
    await expect(qty(page)).toHaveValue("6");
    await setFlag(page, null);
    await page.getByRole("button", { name: "Save changes" }).click();
    await expect(page).toHaveURL(/\/sales\/orders\/$/);
    await page.getByRole("button", { name: /Open SO\// }).click();
    await expect(page.getByTestId("so-drawer-subtotal")).toContainText("600.00");
    await expect(page.getByTestId("so-drawer")).toContainText("Two more strips");
    // Once it is confirmed there is no Change button, and the address says why.
    await page.getByTestId("so-drawer-edit").click();
    await expect(page.getByTestId("so-form")).toBeVisible();
    const url = page.url();
    await page.goto("/sales/orders/");
    await page.getByRole("button", { name: /^Confirm SO\// }).click();
    await page.getByTestId("confirm-action").click();
    await expect(list(page).getByText("Confirmed", { exact: true })).toBeVisible();
    await page.goto(url);
    await expect(page.getByTestId("so-edit-closed")).toContainText("Only a draft order can be changed.");
    await page.goto("/sales/orders/edit/?id=00000000-0000-4000-8000-0000000000ff");
    await expect(page.getByTestId("so-edit-missing")).toBeVisible();
  });

  test("the credit limit refuses a second confirm, and cancelling gives the credit back", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto("/sales/orders/");
    await createDraft(page, "Example Medicals", "8"); // 800 of a 1,000 limit
    await createDraft(page, "Example Medicals", "3"); // 300 more is over it
    await page.getByRole("button", { name: /^Confirm SO\/.*\/00001/ }).click();
    await page.getByTestId("confirm-action").click();
    await expect(page.getByRole("button", { name: /^Confirm SO\/.*\/00001/ })).toHaveCount(0);

    await page.getByRole("button", { name: /^Confirm SO\/.*\/00002/ }).click();
    await page.getByTestId("confirm-action").click();
    await expect(page.getByTestId("so-confirm-error")).toContainText("over their credit limit");
    await page.keyboard.press("Escape");

    // Cancel the first one (a reason is needed), then the second fits.
    await page.getByRole("button", { name: /^Cancel SO\/.*\/00001/ }).click();
    await page.getByTestId("so-cancel-confirm").click();
    await expect(page.getByText("Say why you are cancelling this order.")).toBeVisible();
    await page.getByTestId("so-cancel-reason").fill("Customer changed their mind");
    await page.getByTestId("so-cancel-confirm").click();
    await expect(list(page).getByText("Cancelled", { exact: true })).toBeVisible();
    await page.getByRole("button", { name: /^Confirm SO\/.*\/00002/ }).click();
    await page.getByTestId("confirm-action").click();
    await expect(page.getByRole("button", { name: /^Confirm SO\/.*\/00002/ })).toHaveCount(0);
    await page.getByRole("button", { name: /Open SO\/.*\/00001/ }).click();
    await expect(page.getByTestId("so-drawer")).toContainText("Customer changed their mind");
  });

  test("the customer's discount cap is enforced on the form", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto("/sales/orders/new/");
    await pickCustomer(page);
    await chooseSource(page);
    await start(page);
    await addMedicine(page, "amox", /Amoxycillin 500 Capsule/);
    await qty(page).fill("1");
    await rate(page).fill("100");
    await discount(page).fill("12");
    await page.getByRole("button", { name: "Save order" }).click();
    await expect(page.getByTestId("so-line-error")).toContainText("can't go above 10.00 %");
    await expect(page).toHaveURL(/\/sales\/orders\/new\/$/);
  });

  test("status and text filters narrow the list, and ?status=pending opens the confirmed ones", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto("/sales/orders/");
    await createDraft(page, "Demo Regular Customer");
    await page.getByRole("button", { name: /^Confirm SO\// }).click();
    await page.getByTestId("confirm-action").click();
    await expect(list(page).getByText("Confirmed", { exact: true })).toBeVisible();
    await page.getByRole("radio", { name: "Draft" }).click();
    await expect(page.getByText("No sales orders match.")).toBeVisible();
    await page.getByRole("radio", { name: "Confirmed" }).click();
    await expect(page.getByRole("button", { name: /Open SO\// })).toBeVisible();
    await page.getByRole("radio", { name: "All" }).click();
    await page.getByTestId("so-search").fill("zzzz");
    await expect(page.getByText("No sales orders match.")).toBeVisible();
    await page.getByTestId("so-search").fill("regular");
    await expect(page.getByRole("button", { name: /Open SO\// })).toBeVisible();

    await page.goto("/sales/orders/?status=pending");
    await expect(page.getByRole("heading", { level: 1, name: "Pending orders" })).toBeVisible();
    await expect(page.getByRole("button", { name: "Pick list" })).toBeVisible();
  });

  test("the lines are typed without the mouse: Enter through the cells, back to the search, F3 and Ctrl+Delete", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto("/sales/orders/new/");
    await pickCustomer(page);
    await chooseSource(page);
    await start(page);
    await expect(page.getByTestId("so-medicine-picker-search")).toBeFocused();
    await addMedicine(page, "amox", /Amoxycillin 500 Capsule/);
    await expect(qty(page)).toBeFocused();
    await page.keyboard.type("10");
    await page.keyboard.press("Enter");
    await expect(page.getByTestId("so-free")).toBeFocused();
    await page.keyboard.press("Enter");
    await page.keyboard.type("42.50");
    await page.keyboard.press("Enter");
    await expect(page.getByTestId("so-discount")).toBeFocused();
    await page.keyboard.press("Enter");
    await expect(page.getByTestId("so-medicine-picker-search")).toBeFocused();
    // 10 × 42.50 less the customer's usual 5 %.
    await expect(page.getByTestId("so-subtotal")).toHaveText("₹403.75");
    await qty(page).focus();
    await page.keyboard.press("Control+Delete");
    await expect(page.getByTestId("so-line")).toHaveCount(0);
    await page.keyboard.press("F3");
    await expect(page.getByTestId("so-details")).toBeVisible();
    await page.getByTestId("so-customer-change").click();
    await expect(page.getByTestId("so-customer-picker-search")).toBeFocused();
  });

  test("an empty order, a bad quantity and a missing source say what is wrong", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto("/sales/orders/new/");
    await page.getByTestId("so-start").click();
    await expect(page.getByText("Choose a customer.")).toBeVisible();
    await expect(page.getByText("Choose how the order came in.")).toBeVisible();
    await pickCustomer(page, "Demo Regular Customer");
    await chooseSource(page);
    await start(page);
    await page.getByRole("button", { name: "Save order" }).click();
    await expect(page.getByTestId("so-lines-error")).toContainText("Add at least one medicine");
    await addMedicine(page, "amox", /Amoxycillin 500 Capsule/);
    await qty(page).fill("0");
    await rate(page).fill("10");
    await page.getByRole("button", { name: "Save order" }).click();
    await expect(page.getByTestId("so-line-error")).toContainText("Enter a quantity above 0");
  });

  test("with two branches the branch must be chosen", async ({ page }) => {
    await signUpThroughForm(page);
    await setFlag(page, "branches");
    await page.goto("/sales/orders/new/");
    await pickCustomer(page, "Demo Regular Customer");
    await chooseSource(page);
    await page.getByTestId("so-start").click();
    await expect(page.getByText("Choose the branch this order is for.")).toBeVisible();
    await page.getByRole("combobox", { name: /Branch/ }).click();
    await page.getByRole("option", { name: /City branch/ }).click();
    await start(page);
    await addMedicine(page, "amox", /Amoxycillin 500 Capsule/);
    await qty(page).fill("1");
    await rate(page).fill("98.5");
    await page.getByRole("button", { name: "Save order" }).click();
    await expect(page).toHaveURL(/\/sales\/orders\/$/);
    await expect(page.getByRole("button", { name: /Open SO\// })).toBeVisible();
  });

  test("a stale order says so instead of changing it", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto("/sales/orders/");
    await createDraft(page, "Demo Regular Customer");
    await setFlag(page, "conflict");
    await page.getByRole("button", { name: /^Confirm SO\// }).click();
    await page.getByTestId("confirm-action").click();
    await expect(page.getByTestId("so-confirm-error")).toContainText("Someone else changed this order just now");
  });

  test("when order numbering is not set up, it says what to do", async ({ page }) => {
    await signUpThroughForm(page);
    await setFlag(page, "noseries");
    await page.goto("/sales/orders/new/");
    await pickCustomer(page, "Demo Regular Customer");
    await chooseSource(page);
    await start(page);
    await addMedicine(page, "amox", /Amoxycillin 500 Capsule/);
    await qty(page).fill("1");
    await rate(page).fill("98.5");
    await page.getByRole("button", { name: "Save order" }).click();
    await expect(page.getByTestId("so-series-error")).toContainText("Numbering for sales orders isn't set up for this branch and year.");
    await expect(page).toHaveURL(/\/sales\/orders\/new\/$/);
  });

  test("a failed load shows a friendly error and Try again", async ({ page }) => {
    await signUpThroughForm(page);
    await setFlag(page, "error");
    await page.goto("/sales/orders/");
    await expect(page.getByText("Something went wrong on our side. Try again in a moment.")).toBeVisible();
    await setFlag(page, null);
    await page.getByRole("button", { name: "Try again" }).click();
    await expect(page.getByText("No sales orders yet.")).toBeVisible();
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
    await page.goto("/sales/orders/");
    await expect(page.getByTestId("so-denied")).toContainText("You don’t have permission to see sales orders.");
    await expect(page.getByTestId("so-new")).toHaveCount(0);
    await page.goto("/sales/orders/new/");
    await expect(page.getByTestId("so-denied")).toContainText("You don’t have permission to create sales orders.");
  });
});
