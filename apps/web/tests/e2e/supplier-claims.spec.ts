import { expect, test, type Locator, type Page } from "@playwright/test";
import { signUpThroughForm } from "./fixtures";

/**
 * Supplier claims (RET-04) on the MSW mocks: the empty list, raising an expiry claim with a batch, sending it, recording
 * the credit note (with its checks), marking a claim refused, cancelling an open claim, the keyboard, the rules marked
 * on the form, a missing number series, a failed load with retry, a person without the permission, and the phone and
 * counter-PC widths. Suppliers and medicines are synthetic. A claim moves no stock and posts no voucher.
 */
const list = (page: Page) => page.locator('[data-testid="clm-table"], [data-testid="clm-list"]');
const setFlag = (page: Page, value: string | null) => page.evaluate((v) => (v === null ? sessionStorage.removeItem("meno.mock.claims") : sessionStorage.setItem("meno.mock.claims", v)), value);

const MONTHS = ["January", "February", "March", "April", "May", "June", "July", "August", "September", "October", "November", "December"];
/** Today shifted by whole months, on a day that exists in every month (1 to 28), or today's own day for 0 months. */
function shifted(monthsAhead: number, day: number) {
  const n = new Date();
  const d = new Date(n.getFullYear(), n.getMonth() + monthsAhead, day);
  return `${d.getDate()} ${MONTHS[d.getMonth()]} ${d.getFullYear()}`;
}

/** Opens a date box and walks the calendar (it opens on today's month) to the wanted month, then picks the day. */
async function pickDate(page: Page, box: Locator, monthsAhead: number, day: number) {
  await box.getByRole("button").click();
  await pickInOpenCalendar(page, monthsAhead, day);
}

async function pickInOpenCalendar(page: Page, monthsAhead: number, day: number) {
  const next = page.getByRole("button", { name: monthsAhead > 0 ? "Next month" : "Previous month" });
  for (let i = 0; i < Math.abs(monthsAhead); i++) await next.click();
  await page.getByRole("button", { name: shifted(monthsAhead, day), exact: true }).click();
}

const lineAt = (page: Page, i: number) => page.getByTestId("clm-line").nth(i);
const expiryBox = (line: Locator) => line.locator("[data-kind=date]");

async function pickSupplier(page: Page, name = "Sample Distributors") {
  await page.getByTestId("clm-supplier-picker-results").getByRole("button", { name: new RegExp(name) }).click();
  await expect(page.getByTestId("clm-supplier-name")).toHaveText(name);
}

async function addMedicine(page: Page, search: string, name: RegExp) {
  await page.getByTestId("clm-medicine-picker-search").fill(search);
  await page.getByTestId("clm-medicine-picker-results").getByRole("button", { name }).click();
}

type LineValues = { batch: string; expiryMonths: number; qty: string; rate: string; note?: string };
async function fillLine(page: Page, i: number, v: LineValues) {
  const line = lineAt(page, i);
  await line.getByTestId("clm-batch").fill(v.batch);
  await pickDate(page, expiryBox(line), v.expiryMonths, 15);
  await line.getByTestId("clm-qty").fill(v.qty);
  await line.getByTestId("clm-rate").fill(v.rate);
  if (v.note) await line.getByTestId("clm-line-note").fill(v.note);
}

const save = (page: Page) => page.getByRole("button", { name: "Save claim" }).click();

/** Raises a one-batch expiry claim through the form and returns to the list. */
async function raiseClaim(page: Page, v: Partial<LineValues> = {}) {
  await page.getByTestId("clm-new").click();
  await pickSupplier(page);
  await page.getByRole("combobox", { name: /Claim for/ }).click();
  await page.getByRole("option", { name: "Expiry" }).click();
  await addMedicine(page, "amox", /Amoxycillin 500 Capsule/);
  await fillLine(page, 0, { batch: "B101", expiryMonths: -1, qty: "10", rate: "12.5", ...v });
  await save(page);
  await expect(page).toHaveURL(/\/purchase\/claims\/$/);
}

test.describe("supplier claims", () => {
  test("an empty list says so, offers a new claim and says nothing moves yet", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto("/purchase/claims/");
    await expect(page.getByRole("heading", { level: 1, name: "Supplier return claims" })).toBeVisible();
    await expect(page.getByText("No supplier claims yet.")).toBeVisible();
    await expect(page.getByTestId("clm-not-built")).toContainText("Stock is not changed and no voucher is posted");
    await page.getByTestId("clm-new").click();
    await expect(page).toHaveURL(/\/purchase\/claims\/new\/$/);
    await expect(page.getByRole("heading", { level: 1, name: "New supplier claim" })).toBeVisible();
    await expect(page.getByTestId("clm-lines-empty")).toBeVisible();
  });

  test("raise a claim, send it, record the credit note and see it settled", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto("/purchase/claims/");
    await page.getByTestId("clm-new").click();
    await pickSupplier(page);
    await page.getByRole("combobox", { name: /Claim for/ }).click();
    await page.getByRole("option", { name: "Expiry" }).click();
    await page.getByTestId("clm-notes").fill("Lot recalled by the maker");
    await addMedicine(page, "amox", /Amoxycillin 500 Capsule/);
    await fillLine(page, 0, { batch: "B101", expiryMonths: -1, qty: "10", rate: "12.5", note: "box dented" });
    await expect(lineAt(page, 0).getByTestId("clm-line-amount")).toHaveText("₹125.00");
    await expect(lineAt(page, 0)).toContainText("Expired");
    await addMedicine(page, "paracetamol 650", /Paracetamol 650 Tablet/);
    await fillLine(page, 1, { batch: "P7", expiryMonths: 3, qty: "2.5", rate: "4" });
    await expect(page.getByTestId("clm-total")).toHaveText("₹135.00");
    await save(page);

    await expect(page).toHaveURL(/\/purchase\/claims\/$/);
    await expect(page.getByText(/Claim CLM\/\d\d-\d\d\/00001 raised\./)).toBeVisible();
    await expect(list(page)).toContainText("Sample Distributors");
    await expect(list(page)).toContainText("Open");
    await expect(list(page)).toContainText("₹135.00");

    await page.getByRole("button", { name: /Open CLM\// }).click();
    const drawer = page.getByTestId("clm-drawer");
    await expect(drawer).toContainText("Amoxycillin 500 Capsule");
    await expect(drawer).toContainText("B101");
    await expect(drawer).toContainText("box dented");
    await expect(drawer).toContainText("Lot recalled by the maker");
    await expect(page.getByTestId("clm-drawer-total")).toHaveText("₹135.00");
    await expect(page.getByTestId("clm-drawer-settle")).toHaveCount(0);

    // Send it: it now waits for the supplier's answer.
    await page.getByTestId("clm-drawer-send").click();
    await expect(page.getByText(/Claim CLM\/.*\/00001 marked as sent\./)).toBeVisible();
    await expect(drawer).toContainText("Sent to supplier");
    await expect(page.getByTestId("clm-drawer-send")).toHaveCount(0);
    await expect(page.getByTestId("clm-drawer-cancel")).toHaveCount(0);

    // The credit note: every field is checked, the credit may be less than the claim.
    await page.getByTestId("clm-drawer-settle").click();
    await page.getByTestId("clm-settle-confirm").click();
    await expect(page.getByText("Enter the credit note number.")).toBeVisible();
    await expect(page.getByText("Enter the date on the credit note.")).toBeVisible();
    await page.getByTestId("clm-credit-no").fill("CN-77");
    await page.getByTestId("clm-credit-amount").fill("100.5");
    await page.getByRole("dialog").getByRole("button", { name: "Credit note date" }).click();
    await pickInOpenCalendar(page, 0, new Date().getDate());
    await page.getByTestId("clm-settle-confirm").click();
    await expect(page.getByText(/Credit note recorded for claim CLM\/.*\/00001\./)).toBeVisible();
    await expect(drawer).toContainText("Credit note received");
    await expect(drawer).toContainText("CN-77");
    await expect(drawer).toContainText("₹100.50");
    await expect(page.getByTestId("clm-drawer-settle")).toHaveCount(0);
    await page.keyboard.press("Escape");
    await expect(drawer).toBeHidden();
    await expect(list(page)).toContainText("Credit note received");
    // The list keeps showing what was claimed; the credit received is in the drawer.
    await expect(list(page)).toContainText("₹135.00");
  });

  test("an open claim can be cancelled with a reason, a sent one can be marked refused", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto("/purchase/claims/");
    await raiseClaim(page);
    await raiseClaim(page, { batch: "B202" });

    // The newest claim (00002) is cancelled: a reason is required.
    await page.getByRole("button", { name: /Open CLM\/.*\/00002/ }).click();
    await page.getByTestId("clm-drawer-cancel").click();
    await page.getByTestId("clm-reason-confirm").click();
    await expect(page.getByText("Say why you are cancelling this claim.")).toBeVisible();
    await page.getByTestId("clm-reason").fill("Raised on the wrong supplier");
    await page.getByTestId("clm-reason-confirm").click();
    await expect(page.getByText(/Claim CLM\/.*\/00002 cancelled\./)).toBeVisible();
    await expect(page.getByTestId("clm-drawer")).toContainText("Raised on the wrong supplier");
    await expect(page.getByTestId("clm-drawer-cancel")).toHaveCount(0);
    await expect(page.getByTestId("clm-drawer-send")).toHaveCount(0);
    await page.keyboard.press("Escape");

    // The first claim is sent, then the supplier refuses it.
    await page.getByRole("button", { name: /Open CLM\/.*\/00001/ }).click();
    await page.getByTestId("clm-drawer-send").click();
    await expect(page.getByTestId("clm-drawer")).toContainText("Sent to supplier");
    await page.getByTestId("clm-drawer-reject").click();
    await page.getByTestId("clm-reason").fill("Outside the return window");
    await page.getByTestId("clm-reason-confirm").click();
    await expect(page.getByText(/Claim CLM\/.*\/00001 marked as refused\./)).toBeVisible();
    await expect(page.getByTestId("clm-drawer")).toContainText("Refused");
    await expect(page.getByTestId("clm-drawer")).toContainText("Outside the return window");
    await expect(page.getByTestId("clm-drawer-reject")).toHaveCount(0);
  });

  test("an open claim can be changed under the same number", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto("/purchase/claims/");
    await raiseClaim(page);
    await page.getByRole("button", { name: /Open CLM\// }).click();
    await page.getByTestId("clm-drawer-edit").click();
    await expect(page.getByRole("heading", { level: 1, name: /Edit claim CLM\/.*\/00001/ })).toBeVisible();
    await expect(page.getByTestId("clm-supplier-name")).toBeVisible();
    await lineAt(page, 0).getByTestId("clm-qty").fill("3");
    await lineAt(page, 0).getByTestId("clm-rate").fill("7");
    await page.getByTestId("clm-notes").fill("Counted again");
    await expect(page.getByTestId("clm-total")).toHaveText("₹21.00");
    await page.getByRole("button", { name: "Save changes" }).click();
    await expect(page.getByText(/Claim CLM\/.*\/00001 changed\./)).toBeVisible();
    await expect(list(page)).toContainText("₹21.00");
    await page.getByRole("button", { name: /Open CLM\// }).click();
    await expect(page.getByTestId("clm-drawer")).toContainText("Counted again");
    await page.getByTestId("clm-drawer-send").click();
    await expect(page.getByTestId("clm-drawer-edit")).toHaveCount(0);
  });

  test("a stale answer is explained and the claim reloaded", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto("/purchase/claims/");
    await raiseClaim(page);
    await page.getByRole("button", { name: /Open CLM\// }).click();
    await setFlag(page, "conflict");
    await page.getByTestId("clm-drawer-cancel").click();
    await page.getByTestId("clm-reason").fill("Not needed");
    await page.getByTestId("clm-reason-confirm").click();
    await expect(page.getByTestId("clm-dialog-error")).toContainText("Someone else changed this claim just now");
    await expect(page.getByTestId("clm-dialog-reload")).toBeVisible();
  });

  test("status, type and text filters narrow the list", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto("/purchase/claims/");
    await raiseClaim(page);
    await page.getByRole("radio", { name: "Refused" }).click();
    await expect(page.getByText("No claims match.")).toBeVisible();
    await page.getByRole("radio", { name: "Open" }).click();
    await expect(page.getByRole("button", { name: /Open CLM\// })).toBeVisible();
    await page.getByRole("radio", { name: "All" }).click();
    await page.getByRole("combobox", { name: /Claim for/ }).click();
    await page.getByRole("option", { name: "Breakage" }).click();
    await expect(page.getByText("No claims match.")).toBeVisible();
    await page.getByRole("combobox", { name: /Claim for/ }).click();
    await page.getByRole("option", { name: "Any type" }).click();
    await page.getByTestId("clm-search").fill("zzzz");
    await expect(page.getByText("No claims match.")).toBeVisible();
    await page.getByTestId("clm-search").fill("sample");
    await expect(page.getByRole("button", { name: /Open CLM\// })).toBeVisible();
  });

  test("the lines grid works from the keyboard", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto("/purchase/claims/new/");
    await pickSupplier(page);
    const search = page.getByTestId("clm-medicine-picker-search");
    await search.fill("amox");
    await expect(page.getByTestId("clm-medicine-picker-results")).toContainText("Amoxycillin 500 Capsule");
    await search.press("Enter");
    const line = lineAt(page, 0);
    await expect(line.getByTestId("clm-batch")).toBeFocused();
    await page.keyboard.type("B1");
    await page.keyboard.press("Enter");
    await expect(expiryBox(line).getByRole("button")).toBeFocused();
    await page.keyboard.press("Shift+Enter");
    await expect(line.getByTestId("clm-batch")).toBeFocused();
    await line.getByTestId("clm-qty").focus();
    await page.keyboard.type("5");
    await page.keyboard.press("Enter");
    await expect(line.getByTestId("clm-rate")).toBeFocused();
    await line.getByTestId("clm-line-note").focus();
    await page.keyboard.press("Enter");
    await expect(search).toBeFocused();
    await line.getByTestId("clm-qty").focus();
    await page.keyboard.press("Control+Delete");
    await expect(page.getByTestId("clm-line")).toHaveCount(0);
  });

  test("an empty form says what is missing, and each rule is marked on its line", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto("/purchase/claims/new/");
    await save(page);
    await expect(page.getByText("Choose a supplier.")).toBeVisible();
    await expect(page.getByText("Choose what the claim is for.")).toBeVisible();
    await expect(page.getByTestId("clm-lines-error")).toHaveText("Add at least one batch to the claim.");

    await pickSupplier(page);
    await addMedicine(page, "amox", /Amoxycillin 500 Capsule/);
    await save(page);
    const first = lineAt(page, 0);
    await expect(first).toContainText("Enter the batch number, up to 30 characters.");
    await expect(first).toContainText("Enter the expiry date.");
    await expect(first).toContainText("Enter a quantity above 0 and below 100000, with up to 3 decimals.");
    await expect(first).toContainText("Enter a rate above 0 and below 1000000, with up to 4 decimals.");

    await first.getByTestId("clm-qty").fill("0");
    await first.getByTestId("clm-rate").fill("1.12345");
    await save(page);
    await expect(first).toContainText("Enter a quantity above 0");
    await expect(first).toContainText("up to 4 decimals");

    // The same medicine, batch and expiry twice is marked on the second line.
    await addMedicine(page, "amox", /Amoxycillin 500 Capsule/);
    await fillLine(page, 0, { batch: "B1", expiryMonths: -1, qty: "1", rate: "1" });
    await fillLine(page, 1, { batch: "b1", expiryMonths: -1, qty: "2", rate: "1" });
    await save(page);
    await expect(lineAt(page, 1)).toContainText("already on the claim");
  });

  test("a missing number series is explained and nothing is saved", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto("/purchase/claims/");
    await setFlag(page, "noseries");
    await page.getByTestId("clm-new").click();
    await pickSupplier(page);
    await page.getByRole("combobox", { name: /Claim for/ }).click();
    await page.getByRole("option", { name: "Breakage" }).click();
    await addMedicine(page, "amox", /Amoxycillin 500 Capsule/);
    await fillLine(page, 0, { batch: "B101", expiryMonths: 6, qty: "1", rate: "1" });
    await save(page);
    await expect(page.getByTestId("clm-series-error")).toContainText("Numbering for supplier claims isn't set up");
    await expect(page.getByTestId("clm-series-link")).toBeVisible();
    await expect(page).toHaveURL(/\/purchase\/claims\/new\/$/);
  });

  test("a failed load says so and Try again recovers", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto("/purchase/claims/");
    await setFlag(page, "error");
    await page.reload();
    await expect(page.getByTestId("clm-retry")).toBeVisible();
    await setFlag(page, null);
    await page.getByTestId("clm-retry").click();
    await expect(page.getByText("No supplier claims yet.")).toBeVisible();
  });

  test("a person without the permission sees a friendly message", async ({ page }) => {
    await page.goto("/invite?token=demo-invite");
    await page.getByLabel("Your name").fill("Test Cashier");
    await page.getByLabel("Mobile").fill("9876543299");
    await page.getByLabel(/^Password/).fill("e2e-pass-12345");
    await page.getByLabel("Type it again").fill("e2e-pass-12345");
    await page.getByRole("button", { name: "Join and sign in" }).click();
    await expect(page).toHaveURL(/\/dashboard\/$/);
    await page.goto("/purchase/claims/");
    await expect(page.getByTestId("clm-denied")).toContainText("You don’t have permission to see supplier claims.");
    await page.goto("/purchase/claims/new/");
    await expect(page.getByTestId("clm-denied")).toContainText("You don’t have permission to raise supplier claims.");
  });

  for (const [name, size] of [["phone", { width: 375, height: 800 }], ["counter PC", { width: 1280, height: 800 }]] as const) {
    test(`fits on a ${name} without sideways scrolling`, async ({ page }) => {
      await page.setViewportSize(size);
      await signUpThroughForm(page);
      await page.goto("/purchase/claims/");
      await raiseClaim(page);
      await expect(page.getByRole("button", { name: /Open CLM\// })).toBeVisible();
      const overflow = async () => page.evaluate(() => document.documentElement.scrollWidth > document.documentElement.clientWidth);
      expect(await overflow()).toBe(false);
      await page.getByTestId("clm-new").click();
      await pickSupplier(page);
      await addMedicine(page, "amox", /Amoxycillin 500 Capsule/);
      await expect(page.getByTestId("clm-line")).toBeVisible();
      expect(await overflow()).toBe(false);
    });
  }
});
