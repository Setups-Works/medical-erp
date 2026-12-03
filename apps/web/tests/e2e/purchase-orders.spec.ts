import { expect, test, type Page } from "@playwright/test";
import { signUpThroughForm } from "./fixtures";

/**
 * Purchase orders (PUR-01) on the MSW mocks: the empty list, creating an order end to end (supplier, two medicines, the
 * agreed rate filled in, the subtotal, a repeated medicine refused), the keyboard path through the lines, the order in
 * the list as a draft, issuing it, cancelling another with a reason, a stale answer, the numbering-not-set-up message,
 * validation, a failed load and a person without the permission. Suppliers, medicines and rates are synthetic.
 */
const ORDER_NO = /HO\/\d\d-\d\d\/00000(\d)/;

const list = (page: Page) => page.locator('[data-testid="po-table"], [data-testid="po-list"]');
const setFlag = (page: Page, value: string | null) =>
  page.evaluate((v) => (v === null ? sessionStorage.removeItem("meno.mock.purchaseorders") : sessionStorage.setItem("meno.mock.purchaseorders", v)), value);

async function pickSupplier(page: Page, name = "Sample Distributors") {
  await page.getByTestId("po-supplier-picker-results").getByRole("button", { name: new RegExp(name) }).click();
  await expect(page.getByTestId("po-supplier-name")).toHaveText(name);
}

async function addMedicine(page: Page, search: string, name: RegExp) {
  await page.getByTestId("po-medicine-picker-search").fill(search);
  await page.getByTestId("po-medicine-picker-results").getByRole("button", { name }).click();
}

/** Creates a draft with one line through the form; returns to the list. */
async function createDraft(page: Page) {
  await page.getByTestId("po-new").click();
  await pickSupplier(page);
  await addMedicine(page, "amox", /Amoxycillin 500 Capsule/);
  await page.getByTestId("po-qty").first().fill("4");
  await page.getByRole("button", { name: "Create order" }).click();
  await expect(page).toHaveURL(/\/purchase\/orders\/$/);
}

test.describe("purchase orders", () => {
  test("an empty list says so and offers a new order", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto("/purchase/orders/");
    await expect(page.getByRole("heading", { level: 1, name: "Purchase orders" })).toBeVisible();
    await expect(page.getByText("No purchase orders yet.")).toBeVisible();
    await expect(page.getByTestId("po-not-built")).toContainText("Not built yet");
    await page.getByTestId("po-new").click();
    await expect(page).toHaveURL(/\/purchase\/orders\/new\/$/);
    await expect(page.getByRole("heading", { level: 1, name: "New purchase order" })).toBeVisible();
  });

  test("create an order with two medicines, see it as a draft, issue it, then cancel another with a reason", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto("/purchase/orders/");
    await page.getByTestId("po-new").click();

    await pickSupplier(page);
    await addMedicine(page, "amox", /Amoxycillin 500 Capsule/);
    // The agreed rate of this supplier is filled in; the quantity is empty until typed.
    await expect(page.getByTestId("po-rate").first()).toHaveValue("98.5");
    await page.getByTestId("po-qty").first().fill("10");
    await addMedicine(page, "paracetamol 650", /Paracetamol 650 Tablet/);
    // No agreed rate for this one: the rate starts empty.
    await expect(page.getByTestId("po-rate").nth(1)).toHaveValue("");
    await page.getByTestId("po-qty").nth(1).fill("2.5");
    await page.getByTestId("po-rate").nth(1).fill("12.5");
    await expect(page.getByTestId("po-amount").first()).toHaveText("₹985.00");
    await expect(page.getByTestId("po-amount").nth(1)).toHaveText("₹31.25");
    await expect(page.getByTestId("po-subtotal")).toHaveText("₹1,016.25");

    // The same medicine twice is refused with a friendly line.
    await page.getByTestId("po-medicine-picker-search").fill("amox");
    await page.getByTestId("po-medicine-picker-results").getByRole("button", { name: /Amoxycillin 500 Capsule/ }).click();
    await expect(page.getByTestId("po-add-error")).toContainText("already on the order");
    await expect(page.getByTestId("po-line")).toHaveCount(2);

    await page.getByTestId("po-notes").fill("Deliver before noon");
    await page.getByRole("button", { name: "Create order" }).click();
    await expect(page).toHaveURL(/\/purchase\/orders\/$/);
    await expect(page.getByText(/Purchase order HO\/\d\d-\d\d\/000001 created as a draft\./)).toBeVisible();

    // It is in the list as a draft; the number counts up per branch and year.
    const open = page.getByRole("button", { name: /Open HO\/.*\/000001/ });
    await expect(open).toBeVisible();
    await expect(list(page).getByText("Draft", { exact: true })).toBeVisible();
    await expect(page.getByText("Sample Distributors").first()).toBeVisible();
    await expect(page.getByText("₹1,016.25").first()).toBeVisible();

    // A row opens the read-only drawer with its lines.
    await open.click();
    const drawer = page.getByTestId("po-drawer");
    await expect(drawer).toContainText("Amoxycillin 500 Capsule");
    await expect(drawer).toContainText("Paracetamol 650 Tablet");
    await expect(drawer).toContainText("Deliver before noon");
    await expect(page.getByTestId("po-drawer-subtotal")).toHaveText("₹1,016.25");
    await page.keyboard.press("Escape");
    await expect(drawer).toBeHidden();

    // Issue it (confirm first; Cancel is focused so Enter never issues by accident).
    await page.getByRole("button", { name: /^Issue HO\// }).click();
    await page.getByTestId("confirm-action").click();
    await expect(list(page).getByText("Issued", { exact: true })).toBeVisible();
    await expect(page.getByRole("button", { name: /^Issue HO\// })).toHaveCount(0);

    // A second order, cancelled with a reason.
    await createDraft(page);
    await expect(page.getByRole("button", { name: /Open HO\/.*\/000002/ })).toBeVisible();
    await page.getByRole("button", { name: /^Cancel HO\/.*\/000002/ }).click();
    await page.getByTestId("po-cancel-confirm").click();
    await expect(page.getByText("Say why you are cancelling this order.")).toBeVisible();
    await page.getByTestId("po-cancel-reason").fill("Ordered from another supplier");
    await page.getByTestId("po-cancel-confirm").click();
    await expect(list(page).getByText("Cancelled", { exact: true })).toBeVisible();
    await page.getByRole("button", { name: /Open HO\/.*\/000002/ }).click();
    await expect(page.getByTestId("po-drawer")).toContainText("Ordered from another supplier");
  });

  test("status and text filters narrow the list", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto("/purchase/orders/");
    await createDraft(page);
    await page.getByRole("button", { name: /^Issue HO\// }).click();
    await page.getByTestId("confirm-action").click();
    await expect(list(page).getByText("Issued", { exact: true })).toBeVisible();
    await page.getByRole("radio", { name: "Draft" }).click();
    await expect(page.getByText("No purchase orders match.")).toBeVisible();
    await page.getByRole("radio", { name: "Issued" }).click();
    await expect(page.getByRole("button", { name: /Open HO\// })).toBeVisible();
    await page.getByRole("radio", { name: "All" }).click();
    await page.getByTestId("po-search").fill("zzzz");
    await expect(page.getByText("No purchase orders match.")).toBeVisible();
    await page.getByTestId("po-search").fill("sample");
    await expect(page.getByRole("button", { name: /Open HO\// })).toBeVisible();
  });

  test("the lines grid works from the keyboard", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto("/purchase/orders/new/");
    await pickSupplier(page);
    const search = page.getByTestId("po-medicine-picker-search");
    await search.fill("amox");
    await expect(page.getByTestId("po-medicine-picker-results")).toContainText("Amoxycillin 500 Capsule");
    await search.press("Enter");
    // The new line's quantity has the focus; Enter goes to the rate, Enter on the last field asks for another medicine.
    await expect(page.getByTestId("po-qty").first()).toBeFocused();
    await page.keyboard.type("5");
    await page.keyboard.press("Enter");
    await expect(page.getByTestId("po-rate").first()).toBeFocused();
    await page.keyboard.press("Enter");
    await expect(search).toBeFocused();
    // Shift+Enter walks back; Ctrl+Delete removes the line.
    await page.getByTestId("po-qty").first().focus();
    await page.keyboard.press("Control+Delete");
    await expect(page.getByTestId("po-line")).toHaveCount(0);
  });

  test("an empty form says what is missing, and a bad quantity is marked on its line", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto("/purchase/orders/new/");
    await page.getByRole("button", { name: "Create order" }).click();
    await expect(page.getByText("Choose a supplier.")).toBeVisible();
    await expect(page.getByTestId("po-lines-error")).toHaveText("Add at least one medicine to the order.");
    await pickSupplier(page);
    await addMedicine(page, "amox", /Amoxycillin 500 Capsule/);
    await page.getByTestId("po-qty").first().fill("0");
    await page.getByRole("button", { name: "Create order" }).click();
    await expect(page.getByTestId("po-line-error")).toContainText("Enter a quantity above 0 and below 100000, with up to 3 decimals.");
    await page.getByTestId("po-qty").first().fill("1.2345");
    await page.getByRole("button", { name: "Create order" }).click();
    await expect(page.getByTestId("po-line-error")).toContainText("up to 3 decimals");
    // Leaving a started order asks first.
    await page.getByRole("button", { name: "Cancel", exact: true }).click();
    await page.getByTestId("confirm-action").click();
    await expect(page).toHaveURL(/\/purchase\/orders\/$/);
  });

  test("with two branches the branch must be chosen", async ({ page }) => {
    await signUpThroughForm(page);
    await setFlag(page, "branches");
    await page.goto("/purchase/orders/new/");
    await pickSupplier(page);
    await addMedicine(page, "amox", /Amoxycillin 500 Capsule/);
    await page.getByTestId("po-qty").first().fill("1");
    await page.getByTestId("po-rate").first().fill("98.5");
    await page.getByRole("button", { name: "Create order" }).click();
    await expect(page.getByText("Choose the branch this order is for.")).toBeVisible();
    await page.getByRole("combobox", { name: /Branch/ }).click();
    await page.getByRole("option", { name: /City branch/ }).click();
    await page.getByRole("button", { name: "Create order" }).click();
    await expect(page).toHaveURL(/\/purchase\/orders\/$/);
    await expect(page.getByRole("button", { name: /Open CB\// })).toBeVisible();
  });

  test("a stale order says so instead of changing it", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto("/purchase/orders/");
    await createDraft(page);
    await setFlag(page, "conflict");
    await page.getByRole("button", { name: /^Issue HO\// }).click();
    await page.getByTestId("confirm-action").click();
    await expect(page.getByTestId("po-issue-error")).toContainText("Someone else changed this order just now");
  });

  test("when order numbering is not set up, it says what to do", async ({ page }) => {
    await signUpThroughForm(page);
    await setFlag(page, "noseries");
    await page.goto("/purchase/orders/new/");
    await pickSupplier(page);
    await addMedicine(page, "amox", /Amoxycillin 500 Capsule/);
    await page.getByTestId("po-qty").first().fill("1");
    await page.getByTestId("po-rate").first().fill("98.5");
    await page.getByRole("button", { name: "Create order" }).click();
    await expect(page.getByTestId("po-series-error")).toContainText("Numbering for purchase orders isn't set up for this branch and year. Ask the business owner to add a Purchase order series under Number series.");
    await expect(page).toHaveURL(/\/purchase\/orders\/new\/$/);
    await page.getByTestId("po-series-link").click();
    await expect(page).toHaveURL(/\/admin\/number-series\/$/);
  });

  test("a failed load shows a friendly error and Try again", async ({ page }) => {
    await signUpThroughForm(page);
    await setFlag(page, "error");
    await page.goto("/purchase/orders/");
    await expect(page.getByText("Something went wrong on our side. Try again in a moment.")).toBeVisible();
    await setFlag(page, null);
    await page.getByRole("button", { name: "Try again" }).click();
    await expect(page.getByText("No purchase orders yet.")).toBeVisible();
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
    await page.goto("/purchase/orders/");
    await expect(page.getByTestId("po-denied")).toContainText("You don’t have permission to see purchase orders.");
    await expect(page.getByTestId("po-new")).toHaveCount(0);
    await page.goto("/purchase/orders/new/");
    await expect(page.getByTestId("po-denied")).toContainText("You don’t have permission to create purchase orders.");
  });
});
