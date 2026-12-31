import { expect, test, type Locator, type Page } from "@playwright/test";
import { signUpThroughForm } from "./fixtures";

/**
 * Goods received notes (PUR-03) on the MSW mocks: the empty list, recording a note with two medicines (a damaged
 * quantity, expiry dates), seeing it in the list and the drawer, validation of the quantity / date / duplicate-batch
 * rules, the Expired badge, cancelling with a reason, a stale answer, the numbering-not-set-up message, a failed load
 * and a person without the permission. Suppliers and medicines are synthetic. A note takes no stock.
 */
const list = (page: Page) => page.locator('[data-testid="grn-table"], [data-testid="grn-list"]');
const setFlag = (page: Page, value: string | null) => page.evaluate((v) => (v === null ? sessionStorage.removeItem("meno.mock.grn") : sessionStorage.setItem("meno.mock.grn", v)), value);

const MONTHS = ["January", "February", "March", "April", "May", "June", "July", "August", "September", "October", "November", "December"];
/** Today shifted by whole months, kept to a day that exists in every month (1 to 28); a day of the current month is `monthsAhead` 0. */
function shifted(monthsAhead: number, day: number) {
  const n = new Date();
  const d = new Date(n.getFullYear(), n.getMonth() + monthsAhead, day);
  return { d, label: `${d.getDate()} ${MONTHS[d.getMonth()]} ${d.getFullYear()}` };
}

/** Opens a date box and walks the calendar (it opens on today's month) to the wanted month, then picks the day. */
async function pickDate(page: Page, box: Locator, monthsAhead: number, day: number, openAt = 0) {
  await box.getByRole("button").click();
  // The calendar opens on the box's current date when it has one, else on today's month.
  const steps = monthsAhead - openAt;
  const next = page.getByRole("button", { name: steps > 0 ? "Next month" : "Previous month" });
  for (let i = 0; i < Math.abs(steps); i++) await next.click();
  await page.getByRole("button", { name: shifted(monthsAhead, day).label, exact: true }).click();
}

const lineAt = (page: Page, i: number) => page.getByTestId("grn-line").nth(i);
const dateBox = (line: Locator, label: string) => line.locator("[data-kind=date]").filter({ hasText: label });

async function pickSupplier(page: Page, name = "Sample Distributors") {
  await page.getByTestId("grn-supplier-picker-results").getByRole("button", { name: new RegExp(name) }).click();
  await expect(page.getByTestId("grn-supplier-name")).toHaveText(name);
}

async function addMedicine(page: Page, search: string, name: RegExp) {
  await page.getByTestId("grn-medicine-picker-search").fill(search);
  await page.getByTestId("grn-medicine-picker-results").getByRole("button", { name }).click();
}

type LineValues = { batch: string; expiryMonths: number; mrp: string; received: string; free?: string; short?: string; excess?: string; damaged?: string; mfgMonths?: number };
async function fillLine(page: Page, i: number, v: LineValues) {
  const line = lineAt(page, i);
  await line.getByTestId("grn-batch").fill(v.batch);
  if (v.mfgMonths !== undefined) await pickDate(page, dateBox(line, "Mfg date"), v.mfgMonths, 1);
  await pickDate(page, dateBox(line, "Expiry date"), v.expiryMonths, 15);
  await line.getByTestId("grn-mrp").fill(v.mrp);
  await line.getByTestId("grn-received").fill(v.received);
  if (v.free) await line.getByTestId("grn-free").fill(v.free);
  if (v.short) await line.getByTestId("grn-short").fill(v.short);
  if (v.excess) await line.getByTestId("grn-excess").fill(v.excess);
  if (v.damaged) await line.getByTestId("grn-damaged").fill(v.damaged);
}

const save = (page: Page) => page.getByRole("button", { name: "Save goods received note" }).click();

/** Records a one-line note through the form and returns to the list. */
async function createNote(page: Page, v: Partial<LineValues> = {}) {
  await page.getByTestId("grn-new").click();
  await pickSupplier(page);
  await addMedicine(page, "amox", /Amoxycillin 500 Capsule/);
  await fillLine(page, 0, { batch: "B101", expiryMonths: 24, mrp: "125.5", received: "10", ...v });
  await save(page);
  await expect(page).toHaveURL(/\/purchase\/grn\/$/);
}

test.describe("goods received notes", () => {
  test("an empty list says so, offers a new note and says how goods reach stock", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto("/purchase/grn/");
    await expect(page.getByRole("heading", { level: 1, name: "Goods received" })).toBeVisible();
    await expect(page.getByText("No goods received notes yet.")).toBeVisible();
    await expect(page.getByTestId("grn-stock-note")).toContainText("post the invoice into stock");
    await page.getByTestId("grn-new").click();
    await expect(page).toHaveURL(/\/purchase\/grn\/new\/$/);
    await expect(page.getByRole("heading", { level: 1, name: "New goods received note" })).toBeVisible();
    await expect(page.getByTestId("grn-lines-empty")).toBeVisible();
  });

  test("record a note with two medicines, see it in the list and the drawer, then cancel it with a reason", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto("/purchase/grn/");
    await page.getByTestId("grn-new").click();
    await pickSupplier(page);
    await page.getByTestId("grn-challan-no").fill("CH-4521");
    await page.getByTestId("grn-notes").fill("Delivered by van");

    await addMedicine(page, "amox", /Amoxycillin 500 Capsule/);
    await fillLine(page, 0, { batch: "B101", mfgMonths: 0, expiryMonths: 24, mrp: "125.5", received: "10", damaged: "2" });
    await addMedicine(page, "paracetamol 650", /Paracetamol 650 Tablet/);
    await fillLine(page, 1, { batch: "P7", expiryMonths: 12, mrp: "30", received: "5.5", free: "1", short: "0.5" });
    await expect(page.getByTestId("grn-total-received")).toHaveText("15.5");
    await expect(page.getByTestId("grn-total-damaged")).toHaveText("2");
    await expect(page.getByTestId("grn-expired")).toHaveCount(0);

    await save(page);
    await expect(page).toHaveURL(/\/purchase\/grn\/$/);
    await expect(page.getByText(/Goods received note HO\/\d\d-\d\d\/000001 recorded\./)).toBeVisible();

    const open = page.getByRole("button", { name: /Open HO\/.*\/000001/ });
    await expect(open).toBeVisible();
    await expect(list(page).getByText("Draft", { exact: true })).toBeVisible();
    await expect(list(page)).toContainText("Sample Distributors");
    await expect(list(page)).toContainText("CH-4521");
    await expect(list(page)).toContainText("15.5");

    await open.click();
    const drawer = page.getByTestId("grn-drawer");
    await expect(drawer).toContainText("Amoxycillin 500 Capsule");
    await expect(drawer).toContainText("Paracetamol 650 Tablet");
    await expect(drawer).toContainText("B101");
    await expect(drawer).toContainText("₹125.50");
    await expect(drawer).toContainText("Delivered by van");
    await expect(page.getByTestId("grn-drawer-received")).toHaveText("15.5");
    await expect(page.getByTestId("grn-drawer-damaged")).toHaveText("2");
    await expect(drawer).toContainText("A note doesn't change stock by itself.");
    await expect(page.getByTestId("grn-drawer-expired")).toHaveCount(0);

    // Cancel from the drawer: a reason is required, then the note stays as Cancelled with the reason.
    await page.getByTestId("grn-drawer-cancel").click();
    await page.getByTestId("grn-cancel-confirm").click();
    await expect(page.getByText("Say why you are cancelling this goods received note.")).toBeVisible();
    await page.getByTestId("grn-cancel-reason").fill("Wrong supplier");
    await page.getByTestId("grn-cancel-confirm").click();
    await expect(page.getByText(/Goods received note HO\/.*\/000001 cancelled\./)).toBeVisible();
    // The drawer stays open and now shows the cancelled note with its reason and no Cancel button.
    await expect(page.getByTestId("grn-drawer")).toContainText("Wrong supplier");
    await expect(page.getByTestId("grn-drawer-cancel")).toHaveCount(0);
    await page.keyboard.press("Escape");
    await expect(page.getByTestId("grn-drawer")).toBeHidden();
    await expect(list(page).getByText("Cancelled", { exact: true })).toBeVisible();
    await expect(page.getByRole("button", { name: /^Cancel HO\// })).toHaveCount(0);
  });

  test("a note becomes a purchase invoice with its good quantities, which is then posted into stock", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto("/purchase/grn/");
    await createNote(page, { received: "10", damaged: "2" });
    await page.getByTestId("grn-invoice").click();
    await expect(page).toHaveURL(/\/purchase\/invoices\/new\/\?grn=/);
    await expect(page.getByRole("dialog").getByTestId("purchase-from-grn")).toContainText("Filled from goods received note HO/");
    await expect(page.getByRole("dialog").getByTestId("purchase-supplier-name")).toHaveText("Sample Distributors");
    await page.getByTestId("purchase-number").fill("SI-GRN-1");
    await page.getByTestId("purchase-start").click();
    await expect(page.getByTestId("line-0-batchNo")).toHaveValue("B101");
    await expect(page.getByTestId("line-0-qty")).toHaveValue("8");
    await expect(page.getByTestId("line-0-freeQty")).toHaveValue("0");
    await expect(page.getByTestId("line-0-mrp")).toHaveValue("125.5");
    const { d } = shifted(24, 15);
    await expect(page.getByTestId("line-0-expiry")).toHaveValue(`${String(d.getMonth() + 1).padStart(2, "0")}/${d.getFullYear()}`);

    await page.getByTestId("line-0-rate").fill("100");
    await page.getByTestId("purchase-save").click();
    await expect(page.getByTestId("purchase-status")).toHaveText("DRAFT");
    await expect(page.getByTestId("purchase-draft-note")).toContainText("Not in stock yet.");
    await page.getByTestId("purchase-post").click();
    await expect(page.getByTestId("purchase-status")).toHaveText("POSTED");
    await expect(page.getByTestId("purchase-draft-note")).toHaveCount(0);
  });

  test("status, text and date filters narrow the list", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto("/purchase/grn/");
    await createNote(page, { batch: "B1" });
    await page.getByRole("radio", { name: "Cancelled" }).click();
    await expect(page.getByText("No goods received notes match.")).toBeVisible();
    await page.getByRole("radio", { name: "Draft" }).click();
    await expect(page.getByRole("button", { name: /Open HO\// })).toBeVisible();
    await page.getByRole("radio", { name: "All" }).click();
    await page.getByTestId("grn-search").fill("zzzz");
    await expect(page.getByText("No goods received notes match.")).toBeVisible();
    await page.getByTestId("grn-search").fill("sample");
    await expect(page.getByRole("button", { name: /Open HO\// })).toBeVisible();
  });

  test("the lines grid works from the keyboard", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto("/purchase/grn/new/");
    await pickSupplier(page);
    const search = page.getByTestId("grn-medicine-picker-search");
    await search.fill("amox");
    await expect(page.getByTestId("grn-medicine-picker-results")).toContainText("Amoxycillin 500 Capsule");
    await search.press("Enter");
    // The new line's batch box has the focus; Enter goes on to the manufacturing date box, Shift+Enter comes back.
    const line = lineAt(page, 0);
    await expect(line.getByTestId("grn-batch")).toBeFocused();
    await page.keyboard.type("B1");
    await page.keyboard.press("Enter");
    await expect(dateBox(line, "Mfg date").getByRole("button")).toBeFocused();
    await page.keyboard.press("Shift+Enter");
    await expect(line.getByTestId("grn-batch")).toBeFocused();
    // Quantities: Enter walks received, free, short, excess, damaged, note; Enter on the note asks for another medicine.
    await line.getByTestId("grn-mrp").focus();
    await page.keyboard.press("Enter");
    await expect(line.getByTestId("grn-received")).toBeFocused();
    await page.keyboard.type("5");
    await page.keyboard.press("Enter");
    await expect(line.getByTestId("grn-free")).toBeFocused();
    await line.getByTestId("grn-line-note").focus();
    await page.keyboard.press("Enter");
    await expect(search).toBeFocused();
    // Ctrl+Delete removes the line.
    await line.getByTestId("grn-received").focus();
    await page.keyboard.press("Control+Delete");
    await expect(page.getByTestId("grn-line")).toHaveCount(0);
  });

  test("an empty form says what is missing, and each quantity, date and batch rule is marked on its line", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto("/purchase/grn/new/");
    await save(page);
    await expect(page.getByText("Choose a supplier.")).toBeVisible();
    await expect(page.getByTestId("grn-lines-error")).toHaveText("Add at least one medicine to the goods received note.");

    await pickSupplier(page);
    await addMedicine(page, "amox", /Amoxycillin 500 Capsule/);
    // Nothing arrived, bad MRP, missing batch and expiry.
    await save(page);
    const first = lineAt(page, 0);
    await expect(first).toContainText("Enter the batch number, up to 30 characters.");
    await expect(first).toContainText("Enter the expiry date.");
    await expect(first).toContainText("Enter an MRP above 0 and below 1000000, with up to 4 decimals.");

    await fillLine(page, 0, { batch: "B1", expiryMonths: 24, mrp: "125.5", received: "10", damaged: "11" });
    await save(page);
    await expect(first).toContainText("Damaged quantity can't be more than the quantity received.");

    await first.getByTestId("grn-damaged").fill("2");
    await first.getByTestId("grn-short").fill("1");
    await first.getByTestId("grn-excess").fill("1");
    await save(page);
    await expect(first).toContainText("A medicine can be short or excess, not both. Clear one of them.");
    await first.getByTestId("grn-excess").fill("");

    // The same medicine, batch and expiry twice is refused; another batch of the same medicine is fine.
    await addMedicine(page, "amox", /Amoxycillin 500 Capsule/);
    await fillLine(page, 1, { batch: "b1", expiryMonths: 24, mrp: "125.5", received: "3" });
    await save(page);
    await expect(lineAt(page, 1)).toContainText("This medicine with the same batch and expiry is already on the note.");
    await lineAt(page, 1).getByTestId("grn-batch").fill("B2");
    await expect(lineAt(page, 1)).not.toContainText("already on the note");

    // Expiry before the manufacturing date: pick a past expiry, then a manufacturing date after it.
    await pickDate(page, dateBox(lineAt(page, 1), "Expiry date"), -3, 15, 24);
    await pickDate(page, dateBox(lineAt(page, 1), "Mfg date"), 0, 1);
    await save(page);
    await expect(lineAt(page, 1)).toContainText("The expiry date must be after the manufacturing date.");
    await expect(page).toHaveURL(/\/purchase\/grn\/new\/$/);

    // Leaving a started note asks first.
    await page.getByRole("button", { name: "Cancel", exact: true }).click();
    await page.getByTestId("confirm-action").click();
    await expect(page).toHaveURL(/\/purchase\/grn\/$/);
  });

  test("an already expired batch is allowed but flagged on the line, in the list drawer", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto("/purchase/grn/");
    await page.getByTestId("grn-new").click();
    await pickSupplier(page);
    await addMedicine(page, "amox", /Amoxycillin 500 Capsule/);
    await fillLine(page, 0, { batch: "OLD1", expiryMonths: -14, mrp: "10", received: "4" });
    await expect(page.getByTestId("grn-expired")).toBeVisible();
    await expect(page.getByTestId("grn-expired")).toHaveText("Expired");
    await save(page);
    await expect(page).toHaveURL(/\/purchase\/grn\/$/);
    await page.getByRole("button", { name: /Open HO\// }).click();
    await expect(page.getByTestId("grn-drawer-expired")).toHaveText("Expired");
  });

  test("with two branches the branch must be chosen", async ({ page }) => {
    await signUpThroughForm(page);
    await setFlag(page, "branches");
    await page.goto("/purchase/grn/new/");
    await pickSupplier(page);
    await addMedicine(page, "amox", /Amoxycillin 500 Capsule/);
    await fillLine(page, 0, { batch: "B1", expiryMonths: 24, mrp: "10", received: "1" });
    await save(page);
    await expect(page.getByText("Choose the branch the goods arrived at.")).toBeVisible();
    await page.getByRole("combobox", { name: /Branch/ }).click();
    await page.getByRole("option", { name: /City branch/ }).click();
    await save(page);
    await expect(page).toHaveURL(/\/purchase\/grn\/$/);
    await expect(page.getByRole("button", { name: /Open CB\// })).toBeVisible();
  });

  test("a draft note can be changed under the same number", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto("/purchase/grn/");
    await createNote(page);
    await page.getByRole("button", { name: /^Open / }).first().click();
    const drawer = page.getByTestId("grn-drawer");
    await expect(drawer).toBeVisible();
    await page.getByTestId("grn-drawer-edit").click();
    await expect(page.getByRole("heading", { level: 1, name: /^Edit .*000001$/ })).toBeVisible();
    await expect(page.getByTestId("grn-supplier-name")).toBeVisible();
    await page.getByTestId("grn-challan-no").fill("CH-42");
    await page.locator('[data-testid="grn-received"]').first().fill("7");
    await expect(page.getByTestId("grn-total-received")).toHaveText("7");
    await page.getByRole("button", { name: "Save changes" }).click();
    await expect(page.getByText(/Goods received note .*000001 changed\./)).toBeVisible();
    await page.getByRole("button", { name: /^Open / }).first().click();
    await expect(drawer).toContainText("CH-42");
  });

  test("a stale note says so instead of cancelling it", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto("/purchase/grn/");
    await createNote(page);
    await setFlag(page, "conflict");
    await page.getByRole("button", { name: /^Cancel HO\// }).click();
    await page.getByTestId("grn-cancel-reason").fill("Entered twice");
    await page.getByTestId("grn-cancel-confirm").click();
    await expect(page.getByTestId("grn-cancel-error")).toContainText("Someone else changed this goods received note just now");
    await page.getByTestId("grn-cancel-reload").click();
    await expect(page.getByTestId("grn-cancel-form")).toHaveCount(0);
  });

  test("when numbering is not set up, it says what to do", async ({ page }) => {
    await signUpThroughForm(page);
    await setFlag(page, "noseries");
    await page.goto("/purchase/grn/new/");
    await pickSupplier(page);
    await addMedicine(page, "amox", /Amoxycillin 500 Capsule/);
    await fillLine(page, 0, { batch: "B1", expiryMonths: 24, mrp: "10", received: "1" });
    await save(page);
    await expect(page.getByTestId("grn-series-error")).toContainText("Numbering for goods received notes isn't set up for this branch and year.");
    await expect(page).toHaveURL(/\/purchase\/grn\/new\/$/);
    await page.getByTestId("grn-series-link").click();
    await expect(page.getByRole("dialog", { name: "Create numbers" })).toBeVisible();
    await expect(page).toHaveURL(/\/purchase\/grn\/new\/$/);
  });

  test("a failed load shows a friendly error and Try again", async ({ page }) => {
    await signUpThroughForm(page);
    await setFlag(page, "error");
    await page.goto("/purchase/grn/");
    await expect(page.getByText("Something went wrong on our side. Try again in a moment.")).toBeVisible();
    await setFlag(page, null);
    await page.getByRole("button", { name: "Try again" }).click();
    await expect(page.getByText("No goods received notes yet.")).toBeVisible();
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
    await page.goto("/purchase/grn/");
    await expect(page.getByTestId("grn-denied")).toContainText("You don’t have permission to see goods received notes.");
    await expect(page.getByTestId("grn-new")).toHaveCount(0);
    await page.goto("/purchase/grn/new/");
    await expect(page.getByTestId("grn-denied")).toContainText("You don’t have permission to record goods received.");
  });
});
