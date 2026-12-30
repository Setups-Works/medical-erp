import { expect, test, type Page } from "@playwright/test";
import { signUpThroughForm } from "./fixtures";

/**
 * Customer claims (WHS-13, /wholesale/claims and the Retailers view of /purchase/claims) on the MSW mocks: the empty
 * list, recording a short-supply claim, resolving it with a credit note (with its checks), refusing and cancelling,
 * a stale answer, the filters, the keyboard, the rules marked on the form, a missing number series, a failed load with
 * retry, a person without the permission, the switch on Return claims tracking, and the phone and counter-PC widths.
 * Customers and medicines are synthetic. A claim moves no stock and posts no credit note.
 */
const list = (page: Page) => page.locator('[data-testid="ccl-table"], [data-testid="ccl-list"]');
const setFlag = (page: Page, value: string | null) => page.evaluate((v) => (v === null ? sessionStorage.removeItem("meno.mock.customerclaims") : sessionStorage.setItem("meno.mock.customerclaims", v)), value);

const MONTHS = ["January", "February", "March", "April", "May", "June", "July", "August", "September", "October", "November", "December"];
const todayLabel = () => {
  const n = new Date();
  return `${n.getDate()} ${MONTHS[n.getMonth()]} ${n.getFullYear()}`;
};

const lineAt = (page: Page, i: number) => page.getByTestId("ccl-line").nth(i);

async function pickCustomer(page: Page, name = "Example Medicals") {
  await page.getByTestId("ccl-customer-picker-results").getByRole("button", { name: new RegExp(name) }).click();
  await expect(page.getByTestId("ccl-customer-name")).toHaveText(name);
}

async function addMedicine(page: Page, search: string, name: RegExp) {
  await page.getByTestId("ccl-medicine-picker-search").fill(search);
  await page.getByTestId("ccl-medicine-picker-results").getByRole("button", { name }).click();
}

type LineValues = { batch?: string; qty: string; rate: string; note?: string };
async function fillLine(page: Page, i: number, v: LineValues) {
  const line = lineAt(page, i);
  if (v.batch) await line.getByTestId("ccl-batch").fill(v.batch);
  await line.getByTestId("ccl-qty").fill(v.qty);
  await line.getByTestId("ccl-rate").fill(v.rate);
  if (v.note) await line.getByTestId("ccl-line-note").fill(v.note);
}

const save = (page: Page) => page.getByRole("button", { name: "Save claim" }).click();

/** Records a one-line short-supply claim through the form and returns to the list. */
async function recordClaim(page: Page, v: Partial<LineValues> = {}) {
  await page.getByTestId("ccl-new").click();
  await pickCustomer(page);
  await page.getByRole("combobox", { name: /Claim for/ }).click();
  await page.getByRole("option", { name: "Short supply" }).click();
  // The closed list hands the focus back to its box; typing in the search before that would lose it.
  await expect(page.getByRole("combobox", { name: /Claim for/ })).toBeFocused();
  await addMedicine(page, "amox", /Amoxycillin 500 Capsule/);
  await fillLine(page, 0, { batch: "B101", qty: "10", rate: "12.5", ...v });
  await save(page);
  await expect(page).toHaveURL(/\/wholesale\/claims\/$/);
}

test.describe("customer claims", () => {
  test("an empty list says so, offers a new claim and says nothing moves yet", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto("/wholesale/claims/");
    await expect(page.getByRole("heading", { level: 1, name: "Customer claims" })).toBeVisible();
    await expect(page.getByText("No customer claims yet.")).toBeVisible();
    await expect(page.getByTestId("ccl-not-built")).toContainText("Stock is not changed and no credit note is posted");
    await page.getByTestId("ccl-new").click();
    await expect(page).toHaveURL(/\/wholesale\/claims\/new\/$/);
    await expect(page.getByRole("heading", { level: 1, name: "New customer claim" })).toBeVisible();
    await expect(page.getByTestId("ccl-lines-empty")).toBeVisible();
  });

  test("record a claim, resolve it with the credit note and see it resolved", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto("/wholesale/claims/");
    await page.getByTestId("ccl-new").click();
    await pickCustomer(page);
    await page.getByRole("combobox", { name: /Claim for/ }).click();
    await page.getByRole("option", { name: "Short supply" }).click();
    await page.getByTestId("ccl-invoice-ref").fill("INV-88");
    await page.getByTestId("ccl-notes").fill("Two boxes missing at delivery");
    await addMedicine(page, "amox", /Amoxycillin 500 Capsule/);
    await fillLine(page, 0, { batch: "B101", qty: "10", rate: "12.5", note: "box dented" });
    await expect(lineAt(page, 0).getByTestId("ccl-line-amount")).toHaveText("₹125.00");
    await addMedicine(page, "paracetamol 650", /Paracetamol 650 Tablet/);
    // No batch on this one: a short supply is not always about one batch.
    await fillLine(page, 1, { qty: "2.5", rate: "4" });
    await expect(page.getByTestId("ccl-total")).toHaveText("₹135.00");
    await save(page);

    await expect(page).toHaveURL(/\/wholesale\/claims\/$/);
    await expect(page.getByText(/Claim CCL\/\d\d-\d\d\/00001 recorded\./)).toBeVisible();
    await expect(list(page)).toContainText("Example Medicals");
    await expect(list(page)).toContainText("Open");
    await expect(list(page)).toContainText("INV-88");
    await expect(list(page)).toContainText("₹135.00");

    await page.getByRole("button", { name: /Open CCL\// }).click();
    const drawer = page.getByTestId("ccl-drawer");
    await expect(drawer).toContainText("Amoxycillin 500 Capsule");
    await expect(drawer).toContainText("B101");
    await expect(drawer).toContainText("box dented");
    await expect(drawer).toContainText("Two boxes missing at delivery");
    await expect(page.getByTestId("ccl-drawer-total")).toHaveText("₹135.00");

    // The credit note: every field is checked, the credit may be less than the claim.
    await page.getByTestId("ccl-drawer-resolve").click();
    await page.getByTestId("ccl-resolve-confirm").click();
    await expect(page.getByText("Enter the credit note number.")).toBeVisible();
    await expect(page.getByText("Enter the date on the credit note.")).toBeVisible();
    await page.getByTestId("ccl-credit-no").fill("CN-77");
    await page.getByTestId("ccl-credit-amount").fill("100.5");
    await page.getByRole("dialog").getByRole("button", { name: "Credit note date" }).click();
    await page.getByRole("button", { name: todayLabel(), exact: true }).click();
    await page.getByTestId("ccl-resolve-confirm").click();
    await expect(page.getByText(/Claim CCL\/.*\/00001 resolved with its credit note\./)).toBeVisible();
    await expect(drawer).toContainText("Resolved by credit note");
    await expect(drawer).toContainText("CN-77");
    await expect(drawer).toContainText("₹100.50");
    await expect(page.getByTestId("ccl-drawer-resolve")).toHaveCount(0);
    await expect(page.getByTestId("ccl-drawer-cancel")).toHaveCount(0);
    await page.keyboard.press("Escape");
    await expect(drawer).toBeHidden();
    await expect(list(page)).toContainText("Resolved by credit note");
    await expect(list(page)).toContainText("₹100.50");
  });

  test("an open claim can be refused or cancelled, each with a reason", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto("/wholesale/claims/");
    await recordClaim(page);
    await recordClaim(page, { batch: "B202" });

    await page.getByRole("button", { name: /Open CCL\/.*\/00002/ }).click();
    await page.getByTestId("ccl-drawer-cancel").click();
    await page.getByTestId("ccl-reason-confirm").click();
    await expect(page.getByText("Say why you are cancelling this claim.")).toBeVisible();
    await page.getByTestId("ccl-reason").fill("Recorded for the wrong customer");
    await page.getByTestId("ccl-reason-confirm").click();
    await expect(page.getByText(/Claim CCL\/.*\/00002 cancelled\./)).toBeVisible();
    await expect(page.getByTestId("ccl-drawer")).toContainText("Recorded for the wrong customer");
    await expect(page.getByTestId("ccl-drawer-cancel")).toHaveCount(0);
    await page.keyboard.press("Escape");

    await page.getByRole("button", { name: /Open CCL\/.*\/00001/ }).click();
    await page.getByTestId("ccl-drawer-reject").click();
    await page.getByTestId("ccl-reason").fill("Goods were fine at delivery");
    await page.getByTestId("ccl-reason-confirm").click();
    await expect(page.getByText(/Claim CCL\/.*\/00001 marked as refused\./)).toBeVisible();
    await expect(page.getByTestId("ccl-drawer")).toContainText("Refused");
    await expect(page.getByTestId("ccl-drawer")).toContainText("Goods were fine at delivery");
    await expect(page.getByTestId("ccl-drawer-reject")).toHaveCount(0);
  });

  test("an open claim can be changed under the same number", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto("/wholesale/claims/");
    await recordClaim(page);
    await page.getByRole("button", { name: /Open CCL\// }).click();
    await page.getByTestId("ccl-drawer-edit").click();
    await expect(page.getByRole("heading", { level: 1, name: /Edit claim CCL\/.*\/00001/ })).toBeVisible();
    await expect(page.getByTestId("ccl-customer-name")).toBeVisible();
    await lineAt(page, 0).getByTestId("ccl-qty").fill("3");
    await lineAt(page, 0).getByTestId("ccl-rate").fill("7");
    await page.getByTestId("ccl-notes").fill("Counted again");
    await expect(page.getByTestId("ccl-total")).toHaveText("₹21.00");
    await page.getByRole("button", { name: "Save changes" }).click();
    await expect(page.getByText(/Claim CCL\/.*\/00001 changed\./)).toBeVisible();
    await expect(list(page)).toContainText("₹21.00");
    await page.getByRole("button", { name: /Open CCL\// }).click();
    await expect(page.getByTestId("ccl-drawer")).toContainText("Counted again");
  });

  test("a stale answer is explained and the claim reloaded", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto("/wholesale/claims/");
    await recordClaim(page);
    await page.getByRole("button", { name: /Open CCL\// }).click();
    await setFlag(page, "conflict");
    await page.getByTestId("ccl-drawer-cancel").click();
    await page.getByTestId("ccl-reason").fill("Not needed");
    await page.getByTestId("ccl-reason-confirm").click();
    await expect(page.getByTestId("ccl-dialog-error")).toContainText("Someone else changed this claim just now");
    await expect(page.getByTestId("ccl-dialog-reload")).toBeVisible();
  });

  test("status, type and text filters narrow the list", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto("/wholesale/claims/");
    await recordClaim(page);
    await page.getByRole("radio", { name: "Refused" }).click();
    await expect(page.getByText("No claims match.")).toBeVisible();
    await page.getByRole("radio", { name: "Open" }).click();
    await expect(page.getByRole("button", { name: /Open CCL\// })).toBeVisible();
    await page.getByRole("radio", { name: "All" }).click();
    await page.getByRole("combobox", { name: /Claim for/ }).click();
    await page.getByRole("option", { name: "Rate difference" }).click();
    await expect(page.getByText("No claims match.")).toBeVisible();
    await page.getByRole("combobox", { name: /Claim for/ }).click();
    await page.getByRole("option", { name: "Any type" }).click();
    await page.getByTestId("ccl-search").fill("zzzz");
    await expect(page.getByText("No claims match.")).toBeVisible();
    await page.getByTestId("ccl-search").fill("example");
    await expect(page.getByRole("button", { name: /Open CCL\// })).toBeVisible();
  });

  test("the lines grid works from the keyboard", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto("/wholesale/claims/new/");
    await pickCustomer(page);
    const search = page.getByTestId("ccl-medicine-picker-search");
    await search.fill("amox");
    await expect(page.getByTestId("ccl-medicine-picker-results")).toContainText("Amoxycillin 500 Capsule");
    await search.press("Enter");
    const line = lineAt(page, 0);
    await expect(line.getByTestId("ccl-batch")).toBeFocused();
    await page.keyboard.type("B1");
    await page.keyboard.press("Enter");
    await expect(line.getByTestId("ccl-qty")).toBeFocused();
    await page.keyboard.type("5");
    await page.keyboard.press("Enter");
    await expect(line.getByTestId("ccl-rate")).toBeFocused();
    await page.keyboard.press("Shift+Enter");
    await expect(line.getByTestId("ccl-qty")).toBeFocused();
    await line.getByTestId("ccl-line-note").focus();
    await page.keyboard.press("Enter");
    await expect(search).toBeFocused();
    await line.getByTestId("ccl-qty").focus();
    await page.keyboard.press("Control+Delete");
    await expect(page.getByTestId("ccl-line")).toHaveCount(0);
  });

  test("an empty form says what is missing, and each rule is marked on its line", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto("/wholesale/claims/new/");
    await save(page);
    await expect(page.getByText("Choose a customer.")).toBeVisible();
    await expect(page.getByText("Choose what the claim is for.")).toBeVisible();
    await expect(page.getByTestId("ccl-lines-error")).toHaveText("Add at least one medicine to the claim.");

    await pickCustomer(page);
    await addMedicine(page, "amox", /Amoxycillin 500 Capsule/);
    await save(page);
    const first = lineAt(page, 0);
    await expect(first).toContainText("Enter a quantity above 0 and below 100000, with up to 3 decimals.");
    await expect(first).toContainText("Enter a rate above 0 and below 1000000, with up to 4 decimals.");

    await first.getByTestId("ccl-qty").fill("0");
    await first.getByTestId("ccl-rate").fill("1.12345");
    await save(page);
    await expect(first).toContainText("Enter a quantity above 0");
    await expect(first).toContainText("up to 4 decimals");

    // The same medicine with the same batch (here: no batch) twice is marked on the second line.
    await addMedicine(page, "amox", /Amoxycillin 500 Capsule/);
    await fillLine(page, 0, { qty: "1", rate: "1" });
    await fillLine(page, 1, { qty: "2", rate: "1" });
    await save(page);
    await expect(lineAt(page, 1)).toContainText("already on the claim");
  });

  test("expiry and breakage returns are refused until the tenant's policy is on, then recorded with their dates", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto("/wholesale/claims/");
    await page.getByTestId("ccl-new").click();
    await pickCustomer(page);

    // Off by default: the form says so before anything is typed, and the API's answer is the same.
    await page.getByRole("combobox", { name: /Claim for/ }).click();
    await page.getByRole("option", { name: "Expiry return" }).click();
    await expect(page.getByTestId("ccl-policy-off")).toContainText("Expiry returns from retailers are not switched on");
    await page.getByRole("combobox", { name: /Claim for/ }).click();
    await page.getByRole("option", { name: "Breakage return" }).click();
    await expect(page.getByTestId("ccl-policy-off")).toContainText("Breakage returns from retailers are not switched on");

    // On: an expiry return asks for each line's expiry date, a breakage return for the bill date.
    await setFlag(page, "policy");
    await page.reload();
    await pickCustomer(page);
    await page.getByRole("combobox", { name: /Claim for/ }).click();
    await page.getByRole("option", { name: "Expiry return" }).click();
    await expect(page.getByTestId("ccl-policy-expiry")).toContainText("expires within 90 days");
    await addMedicine(page, "amox", /Amoxycillin 500 Capsule/);
    await fillLine(page, 0, { batch: "B101", qty: "4", rate: "10" });
    await save(page);
    await expect(page.getByText("Enter the expiry date of the batch.")).toBeVisible();
    await lineAt(page, 0).getByRole("button", { name: "Expiry date" }).click();
    await page.getByRole("button", { name: todayLabel(), exact: true }).click();
    await save(page);
    await expect(page).toHaveURL(/\/wholesale\/claims\/$/);
    await expect(list(page)).toContainText("Expiry return");
    await page.getByRole("button", { name: /Open CCL\// }).click();
    await expect(page.getByTestId("ccl-drawer-lines")).toContainText("Expiry");
    await expect(page.getByTestId("ccl-drawer-lines")).toContainText(todayLabel().replace(/ (\w{3})\w* /, " $1 "));
    await page.keyboard.press("Escape");

    await page.getByTestId("ccl-new").click();
    await pickCustomer(page);
    await page.getByRole("combobox", { name: /Claim for/ }).click();
    await page.getByRole("option", { name: "Breakage return" }).click();
    await addMedicine(page, "amox", /Amoxycillin 500 Capsule/);
    await fillLine(page, 0, { batch: "B102", qty: "2", rate: "10" });
    await save(page);
    await expect(page.getByText("Enter the date of the retailer's bill.")).toBeVisible();
    await page.getByRole("button", { name: "Their bill date" }).click();
    await page.getByRole("button", { name: todayLabel(), exact: true }).click();
    await save(page);
    await expect(page).toHaveURL(/\/wholesale\/claims\/$/);
    await expect(list(page)).toContainText("Breakage return");
  });

  test("a missing number series is explained and nothing is saved", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto("/wholesale/claims/");
    await setFlag(page, "noseries");
    await page.getByTestId("ccl-new").click();
    await pickCustomer(page);
    await page.getByRole("combobox", { name: /Claim for/ }).click();
    await page.getByRole("option", { name: "Damaged goods" }).click();
    await addMedicine(page, "amox", /Amoxycillin 500 Capsule/);
    await fillLine(page, 0, { batch: "B101", qty: "1", rate: "1" });
    await save(page);
    await expect(page.getByTestId("ccl-series-error")).toContainText("Numbering for customer claims isn't set up");
    await expect(page.getByTestId("ccl-series-link")).toBeVisible();
    await expect(page).toHaveURL(/\/wholesale\/claims\/new\/$/);
  });

  test("a failed load says so and Try again recovers", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto("/wholesale/claims/");
    await setFlag(page, "error");
    await page.reload();
    await expect(page.getByTestId("ccl-retry")).toBeVisible();
    await setFlag(page, null);
    await page.getByTestId("ccl-retry").click();
    await expect(page.getByText("No customer claims yet.")).toBeVisible();
  });

  test("Return claims tracking switches between claims on suppliers and claims from retailers", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto("/wholesale/claims/");
    await recordClaim(page);
    await page.goto("/purchase/claims/");
    await expect(page.getByRole("heading", { level: 1, name: "Supplier return claims" })).toBeVisible();
    await page.getByRole("radio", { name: "Claims from retailers" }).click();
    await expect(page).toHaveURL(/\/purchase\/claims\/\?view=retailers$/);
    await expect(page.getByRole("heading", { level: 1, name: "Customer claims" })).toBeVisible();
    await expect(page.getByRole("button", { name: /Open CCL\// })).toBeVisible();
    await page.getByRole("radio", { name: "Claims on suppliers" }).click();
    await expect(page.getByRole("heading", { level: 1, name: "Supplier return claims" })).toBeVisible();
    await expect(page.getByText("No supplier claims yet.")).toBeVisible();
    // The address opens the retailers view directly.
    await page.goto("/purchase/claims/?view=retailers");
    await expect(page.getByRole("button", { name: /Open CCL\// })).toBeVisible();
  });

  test("a person without the permission sees a friendly message", async ({ page }) => {
    await page.goto("/invite?token=demo-invite");
    await page.getByLabel("Your name").fill("Test Cashier");
    await page.getByLabel("Mobile").fill("9876543299");
    await page.getByLabel(/^Password/).fill("e2e-pass-12345");
    await page.getByLabel("Type it again").fill("e2e-pass-12345");
    await page.getByRole("button", { name: "Join and sign in" }).click();
    await expect(page).toHaveURL(/\/dashboard\/$/);
    await page.goto("/wholesale/claims/");
    await expect(page.getByTestId("ccl-denied")).toContainText("You don’t have permission to see customer claims.");
    await page.goto("/wholesale/claims/new/");
    await expect(page.getByTestId("ccl-denied")).toContainText("You don’t have permission to record customer claims.");
  });

  for (const [name, size] of [["phone", { width: 375, height: 800 }], ["counter PC", { width: 1280, height: 800 }]] as const) {
    test(`fits on a ${name} without sideways scrolling`, async ({ page }) => {
      await page.setViewportSize(size);
      await signUpThroughForm(page);
      await page.goto("/wholesale/claims/");
      await recordClaim(page);
      await expect(page.getByRole("button", { name: /Open CCL\// })).toBeVisible();
      const overflow = async () => page.evaluate(() => document.documentElement.scrollWidth > document.documentElement.clientWidth);
      expect(await overflow()).toBe(false);
      await page.getByTestId("ccl-new").click();
      await pickCustomer(page);
      await addMedicine(page, "amox", /Amoxycillin 500 Capsule/);
      await expect(page.getByTestId("ccl-line")).toBeVisible();
      expect(await overflow()).toBe(false);
    });
  }
});
