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

/** Chooses the supplier in the start dialog and starts the order. */
async function pickSupplier(page: Page, name = "Sample Distributors") {
  await page.getByTestId("po-supplier-picker-results").getByRole("button", { name: new RegExp(name) }).click();
  await expect(page.getByTestId("po-supplier")).toContainText(name);
  await page.getByTestId("pos-edit-save").click();
  await expect(page.getByTestId("pos-supplier")).toHaveText(name);
}

async function addMedicine(page: Page, search: string, name: RegExp) {
  await page.getByTestId("pos-search").fill(search);
  await page.getByTestId("pos-matches").getByRole("button", { name }).click();
  // The cursor goes back to the search one frame later; typing before that would land there.
  await expect(page.getByTestId("pos-search")).toBeFocused();
}

/** The quantity / rate box of line `i` (0-based). */
const qty = (page: Page, i = 0) => page.locator(`[data-cell="${i}:0"]`);
const rate = (page: Page, i = 0) => page.locator(`[data-cell="${i}:1"]`);

/** Creates a draft with one line through the form; returns to the list. */
async function createDraft(page: Page) {
  await page.getByTestId("po-new").click();
  await pickSupplier(page);
  await addMedicine(page, "amox", /Amoxycillin 500 Capsule/);
  await qty(page).fill("4");
  await page.getByTestId("pos-save").click();
  await expect(page).toHaveURL(/\/purchase\/orders\/$/);
}

test.describe("purchase orders", () => {
  test("an empty list says so and offers a new order", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto("/purchase/orders/");
    await expect(page.getByRole("heading", { level: 1, name: "Purchase orders" })).toBeVisible();
    await expect(page.getByText("No purchase orders yet.")).toBeVisible();
    await expect(page.getByTestId("po-send-note")).toContainText("by email or on WhatsApp");
    await page.getByTestId("po-new").click();
    await expect(page).toHaveURL(/\/purchase\/orders\/new\/$/);
    await expect(page.getByTestId("po-pos")).toBeVisible();
    await expect(page.getByRole("dialog", { name: "New purchase order" })).toBeVisible();
  });

  test("create an order with two medicines, see it as a draft, issue it, then cancel another with a reason", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto("/purchase/orders/");
    await page.getByTestId("po-new").click();

    await pickSupplier(page);
    await addMedicine(page, "amox", /Amoxycillin 500 Capsule/);
    // The agreed rate of this supplier is filled in; a new line starts at quantity 1.
    await expect(rate(page)).toHaveValue("98.5");
    await qty(page).fill("10");
    await addMedicine(page, "paracetamol 650", /Paracetamol 650 Tablet/);
    // No agreed rate for this one: the rate starts empty.
    await expect(rate(page, 1)).toHaveValue("");
    await qty(page, 1).fill("2.5");
    await rate(page, 1).fill("12.5");
    await expect(page.getByTestId("pos-line").first()).toContainText("₹985.00");
    await expect(page.getByTestId("pos-line").nth(1)).toContainText("₹31.25");
    await expect(page.getByTestId("pos-total")).toHaveText("₹1,016.25");

    // The same medicine again adds one to its quantity instead of a second line.
    await addMedicine(page, "amox", /Amoxycillin 500 Capsule/);
    await expect(page.getByTestId("pos-line")).toHaveCount(2);
    await expect(qty(page)).toHaveValue("11");
    await qty(page).fill("10");

    await page.getByTestId("po-notes").fill("Deliver before noon");
    await page.getByTestId("pos-save").click();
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
    // The "created" messages cover the row on this small screen, and they stay while the pointer is on them.
    await page.mouse.move(0, 0);
    await expect(page.locator("[data-sonner-toast]")).toHaveCount(0);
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
    const search = page.getByTestId("pos-search");
    await search.fill("amox");
    await expect(page.getByTestId("pos-matches")).toContainText("Amoxycillin 500 Capsule");
    await search.press("Enter");
    // Enter adds the top match and the search keeps the focus; Enter in the quantity goes to the rate, then back to the search.
    await expect(search).toBeFocused();
    await expect(page.getByTestId("pos-line")).toHaveCount(1);
    await qty(page).focus();
    await page.keyboard.press("Enter");
    await expect(rate(page)).toBeFocused();
    await page.keyboard.press("Enter");
    await expect(search).toBeFocused();
    // Ctrl+Delete removes the line.
    await qty(page).focus();
    await page.keyboard.press("Control+Delete");
    await expect(page.getByTestId("pos-line")).toHaveCount(0);
  });

  test("a scanned barcode adds its medicine; the same code typed slowly is looked up on Enter", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto("/purchase/orders/new/");
    await pickSupplier(page);
    const search = page.getByTestId("pos-search");
    // A scanner sends the code in a few milliseconds and ends with Enter: the box clears and the line is added.
    await search.pressSequentially("8901234567890", { delay: 0 });
    await search.press("Enter");
    await expect(page.getByTestId("pos-line")).toHaveCount(1);
    await expect(search).toHaveValue("");
    // The same code typed with pauses is not a scan, but with no medicine matching it is still tried as a barcode.
    await search.pressSequentially("8901234567890", { delay: 80 });
    await search.press("Enter");
    await expect(qty(page)).toHaveValue("2");
    await expect(search).toHaveValue("");
  });

  test("an empty order says what is missing, and a bad quantity names its medicine", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto("/purchase/orders/new/");
    // Starting without a supplier says so and stays in the dialog.
    await page.getByTestId("pos-edit-save").click();
    await expect(page.getByRole("dialog").getByText("Choose the supplier.")).toBeVisible();
    await pickSupplier(page);
    await page.getByTestId("pos-save").click();
    await expect(page.getByTestId("pos-error")).toHaveText("Add at least one medicine to the order.");
    await addMedicine(page, "amox", /Amoxycillin 500 Capsule/);
    await qty(page).fill("0");
    await page.getByTestId("pos-save").click();
    await expect(page.getByTestId("pos-error")).toContainText("Amoxycillin 500 Capsule: Enter a quantity above 0");
    await qty(page).fill("1.2345");
    await page.getByTestId("pos-save").click();
    await expect(page.getByTestId("pos-error")).toContainText("up to 3 decimals");
  });

  test("with two branches the branch must be chosen", async ({ page }) => {
    await signUpThroughForm(page);
    await setFlag(page, "branches");
    await page.goto("/purchase/orders/new/");
    await page.getByTestId("po-supplier-picker-results").getByRole("button", { name: /Sample Distributors/ }).click();
    // Starting without a branch says so and stays in the dialog.
    await page.getByTestId("pos-edit-save").click();
    await expect(page.getByRole("dialog").getByText("Choose a branch.")).toBeVisible();
    await page.getByRole("combobox", { name: /branch/ }).click();
    await page.getByRole("option", { name: /City branch/ }).click();
    await page.getByTestId("pos-edit-save").click();
    await addMedicine(page, "amox", /Amoxycillin 500 Capsule/);
    await qty(page).fill("1");
    await rate(page).fill("98.5");
    await page.getByTestId("pos-save").click();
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
    await qty(page).fill("1");
    await rate(page).fill("98.5");
    await page.getByTestId("pos-save").click();
    await expect(page.getByTestId("po-series-error")).toContainText("Numbering for purchase orders isn't set up for this branch and year.");
    await expect(page).toHaveURL(/\/purchase\/orders\/new\/$/);
    // The numbers are created beside the order, so nothing typed is lost.
    await page.getByRole("button", { name: "Create numbers" }).click();
    await expect(page.getByRole("dialog", { name: "Create numbers" })).toBeVisible();
    await page.keyboard.press("Escape");
    await expect(qty(page)).toHaveValue("1");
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
    await expect(page.getByTestId("po-denied")).toContainText("You don’t have permission to create or change purchase orders.");
  });
});
