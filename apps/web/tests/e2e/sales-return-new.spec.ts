import { expect, test, type Page } from "@playwright/test";
import { signUpThroughForm } from "./fixtures";

/**
 * Create sales return (RET-01, POS-12, /sales/returns/new) on the MSW mocks: the honest empty state while counter billing is
 * not built, finding a posted invoice, the lines with sold / already returned / can return, quantity checks in the Zod words,
 * the exact-decimal estimate, restock choices from the API, saving a draft (return number, plain "draft only" words), the
 * API's refusal shown under the line, a retry with the same Idempotency-Key, and the keyboard. Invoices and names are made up.
 */
const setFlag = (page: Page, value: string | null) =>
  page.evaluate((v) => (v === null ? sessionStorage.removeItem("meno.mock.salesreturns") : sessionStorage.setItem("meno.mock.salesreturns", v)), value);

const openInvoice = async (page: Page, docNo = "INV/26-27/2001") => {
  await page.goto("/sales/returns/new/");
  await expect(page.getByRole("heading", { level: 1, name: "Create sales return" })).toBeVisible();
  await page.getByTestId("srn-invoice-picker-results").getByRole("button", { name: new RegExp(docNo.replaceAll("/", "\\/")) }).click();
  await expect(page.getByTestId("srn-form")).toBeVisible();
};
/**
 * MSW answers inside the page, so Playwright's route() never sees these calls: wrap fetch instead. The first save
 * answers with `problem` (when given), every save's Idempotency-Key is recorded in window.__saveKeys.
 */
const watchSaves = (page: Page, problem?: { status: number; body: Record<string, unknown> }) =>
  page.evaluate((refusal) => {
    const real = window.fetch.bind(window);
    const w = window as unknown as { __saveKeys: (string | null)[] };
    w.__saveKeys = [];
    let refused = !refusal;
    window.fetch = (input, init) => {
      const url = typeof input === "string" ? input : input instanceof Request ? input.url : String(input);
      const method = (init?.method ?? (input instanceof Request ? input.method : "GET")).toUpperCase();
      if (method === "POST" && /\/api\/v1\/sales-returns$/.test(url)) {
        w.__saveKeys.push(new Headers(init?.headers).get("Idempotency-Key"));
        if (!refused && refusal) {
          refused = true;
          return Promise.resolve(new Response(JSON.stringify(refusal.body), { status: refusal.status, headers: { "Content-Type": "application/problem+json" } }));
        }
      }
      return real(input, init);
    };
  }, problem);
const line = (page: Page, n: number) => page.getByTestId("srn-line").nth(n);

test.describe("create sales return", () => {
  test("with no posted invoices it says so, and that the shop does not take returns without a bill", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto("/sales/returns/new/");
    await expect(page.getByText("No posted sales invoices yet. Invoices appear once counter billing is live.")).toBeVisible();
    await expect(page.getByTestId("srn-nobill-note")).toContainText("doesn’t take medicines back without the bill");
    await page.goto("/sales/returns/new/?nobill=1");
    await expect(page.getByTestId("srn-nobill-off")).toBeVisible();
  });

  test("once the shop allows it, a sealed medicine comes back without the bill, with no GST", async ({ page }) => {
    await signUpThroughForm(page);
    // The owner's setting, through the API the settings page uses.
    await page.goto("/admin/");
    const allow = page.getByTestId("setting-returns.no_bill_allowed");
    await expect(allow).not.toBeChecked();
    await allow.check();
    await page.getByTestId("save-settings").click();
    await expect(page.getByText("Settings saved.")).toBeVisible();

    await page.goto("/sales/returns/new/");
    await page.getByTestId("srn-nobill").click();
    await expect(page.getByTestId("nbr-form")).toBeVisible();
    expect(await page.evaluate(() => document.documentElement.scrollWidth <= document.documentElement.clientWidth)).toBe(true);

    // Nothing filled in: every rule speaks.
    await page.getByRole("button", { name: "Save as draft" }).click();
    await expect(page.getByText("Write who brought it back: there is no bill to show it.")).toBeVisible();
    await expect(page.getByText("Without the bill, only a sealed pack can come back.")).toBeVisible();
    await expect(page.getByTestId("nbr-lines-error")).toContainText("Add at least one line");

    // A prescription medicine is refused with its reason.
    await page.getByTestId("nbr-picker-search").fill("Example Syrup");
    await page.getByTestId("nbr-picker-results").getByRole("button", { name: /Example Syrup/ }).first().click();
    await expect(page.getByTestId("nbr-pick-error")).toContainText("Ask for the bill");
    await expect(page.getByTestId("nbr-line")).toHaveCount(0);

    await page.getByTestId("nbr-picker-search").fill("Sample Tab");
    // The old matches stay until the new ones arrive: pick by name.
    await page.getByTestId("nbr-picker-results").getByRole("button", { name: /Sample Tab/ }).first().click();
    await page.getByTestId("nbr-qty").fill("9");
    await page.getByTestId("nbr-customer").fill("Test Customer");
    await page.getByRole("combobox", { name: /^Reason/ }).click();
    await page.getByRole("option").first().click();
    await page.getByTestId("nbr-sealed").check();
    await page.getByRole("button", { name: "Save as draft" }).click();
    await expect(page.getByText("Only 8 can come back without the bill.")).toBeVisible();
    await page.getByTestId("nbr-qty").fill("2");
    await expect(page.getByTestId("nbr-total")).toHaveText("₹22.40");
    await page.getByRole("button", { name: "Save as draft" }).click();

    await expect(page.getByTestId("sr-nobill")).toHaveText("Without a bill");
    await expect(page.getByTestId("sr-customer")).toHaveText("Test Customer");
    await expect(page.getByTestId("sr-net")).toHaveText("₹22.40");
    // It can't be edited: there is no invoice to open.
    await expect(page.getByTestId("sr-edit")).toHaveCount(0);
  });

  test("the list's New sales return button opens the form", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto("/sales/returns/");
    await page.getByTestId("sr-header-actions").getByRole("link", { name: "New sales return" }).click();
    await expect(page).toHaveURL(/\/sales\/returns\/new\/?$/);
  });

  test("search finds an invoice by number or customer and shows its lines with what can still be returned", async ({ page }) => {
    await signUpThroughForm(page);
    await setFlag(page, "invoices");
    await page.goto("/sales/returns/new/");
    const search = page.getByTestId("srn-invoice-picker-search");
    await search.fill("example");
    await expect(page.getByTestId("srn-invoice-picker-results")).toContainText("INV/26-27/2002");
    await expect(page.getByTestId("srn-invoice-picker-results")).not.toContainText("INV/26-27/2001");
    await search.fill("2001");
    await expect(page.getByTestId("srn-invoice-picker-results")).toContainText("INV/26-27/2001");
    await search.press("Enter");
    await expect(page.getByTestId("srn-invoice")).toContainText("INV/26-27/2001");
    await expect(page.getByTestId("srn-lines").getByTestId("srn-line-figures").first()).toContainText("Sold 10 · Already returned 2 · Can return 8");
    await expect(line(page, 2).getByTestId("srn-qty")).toBeDisabled();
    await expect(line(page, 2)).toContainText("Nothing left to return");
    await expect(page.getByTestId("srn-draft-note")).toContainText("Stock and the credit note are not touched");
  });

  test("quantities are checked in plain words and the estimate is exact decimal maths", async ({ page }) => {
    await signUpThroughForm(page);
    await setFlag(page, "invoices");
    await openInvoice(page);
    await line(page, 0).getByTestId("srn-qty").fill("9");
    await line(page, 1).getByTestId("srn-qty").fill("1.00001");
    await page.getByRole("button", { name: "Save as draft" }).click();
    await expect(line(page, 0)).toContainText("Only 8 can still be returned.");
    await expect(line(page, 1)).toContainText("up to 4 decimals");
    await expect(page.getByTestId("srn-draft-note")).toBeVisible();
    await line(page, 0).getByTestId("srn-qty").fill("2");
    await line(page, 1).getByTestId("srn-qty").fill("1.5");
    // 2 x 10.00 + 12% = 22.40; 1.5 x 45.50 + 5% = 71.6625
    await expect(line(page, 0).getByTestId("srn-amount")).toContainText("22.40");
    await expect(page.getByTestId("srn-total")).toContainText("94.06");
    await expect(page.getByTestId("srn-estimate-note")).toContainText("Final amounts are set when the return is posted");
  });

  test("a return needs a line and a reason", async ({ page }) => {
    await signUpThroughForm(page);
    await setFlag(page, "invoices");
    await openInvoice(page);
    await page.getByRole("button", { name: "Save as draft" }).click();
    await expect(page.getByTestId("srn-lines-error")).toContainText("Add at least one line to the return.");
    await expect(page.getByText("Choose a reason from the list.")).toBeVisible();
  });

  test("saving shows the draft number and says stock and the credit note are untouched", async ({ page }) => {
    await signUpThroughForm(page);
    await setFlag(page, "invoices");
    await openInvoice(page);
    await line(page, 0).getByTestId("srn-qty").fill("2");
    await line(page, 0).getByRole("combobox", { name: /Stock for/ }).click();
    await page.getByRole("option", { name: "Goes back to stock" }).click();
    await page.getByRole("combobox", { name: /Reason/ }).click();
    await page.getByRole("option", { name: "Damaged" }).click();
    await page.getByTestId("srn-notes").fill("Box was crushed.");
    await page.getByRole("button", { name: "Save as draft" }).click();
    await expect(page.getByTestId("srn-saved")).toBeVisible();
    await expect(page.getByTestId("srn-saved-no")).toContainText("SR/26-27/");
    await expect(page.getByTestId("srn-saved")).toContainText("Stock has not moved and no credit note is raised");
    await page.getByTestId("srn-saved-link").click();
    await expect(page).toHaveURL(/\/sales\/returns\/?$/);
  });

  test("a saved draft can be changed under the same number, and a stale one can't", async ({ page }) => {
    await signUpThroughForm(page);
    await setFlag(page, "invoices");
    await openInvoice(page);
    await line(page, 0).getByTestId("srn-qty").fill("8");
    await page.getByRole("combobox", { name: /Reason/ }).click();
    await page.getByRole("option", { name: "Damaged" }).click();
    await page.getByRole("button", { name: "Save as draft" }).click();
    const no = (await page.getByTestId("srn-saved-no").textContent()) ?? "";
    await page.getByTestId("srn-open").click();
    await page.getByTestId("sr-edit").click();
    await expect(page.getByRole("heading", { level: 1, name: `Edit ${no}` })).toBeVisible();
    // Its own 8 are free again: what it says is what is left without this draft.
    await expect(line(page, 0).getByTestId("srn-qty")).toHaveValue("8");
    await expect(line(page, 0).getByTestId("srn-line-figures")).toContainText("Already returned 2 · Can return 8");
    await expect(page.getByRole("button", { name: "Change invoice" })).toHaveCount(0);
    await line(page, 0).getByTestId("srn-qty").fill("9");
    await page.getByRole("button", { name: "Save changes" }).click();
    await expect(line(page, 0)).toContainText("Only 8 can still be returned.");
    await line(page, 0).getByTestId("srn-qty").fill("3");
    await line(page, 1).getByTestId("srn-qty").fill("1");
    // Someone else saves first: nothing is overwritten and what was typed stays.
    await page.evaluate(() => {
      const all = JSON.parse(sessionStorage.getItem("meno.mock-sales-returns.v1") ?? "{}") as Record<string, { returns: { version: number }[] }>;
      for (const t of Object.values(all)) t.returns[0]!.version = 1;
      sessionStorage.setItem("meno.mock-sales-returns.v1", JSON.stringify(all));
    });
    await page.getByRole("button", { name: "Save changes" }).click();
    await expect(page.getByTestId("srn-form")).toContainText("Someone else changed this");
    await expect(line(page, 0).getByTestId("srn-qty")).toHaveValue("3");
    await page.reload();
    await line(page, 0).getByTestId("srn-qty").fill("3");
    await line(page, 1).getByTestId("srn-qty").fill("1");
    await page.getByRole("button", { name: "Save changes" }).click();
    await expect(page.getByTestId("sr-title")).toHaveText(no);
    await expect(page.getByTestId("sr-line")).toHaveCount(2);
    await expect(page.getByTestId("sr-lines")).toContainText("Example Syrup 100 ml");
  });

  test("an exchange: the returned goods pay for the new bill and only the difference is taken", async ({ page }) => {
    await signUpThroughForm(page);
    await setFlag(page, "invoices");
    await page.goto("/sales/returns/new/?exchange=1");
    await expect(page.getByRole("heading", { level: 1, name: "Exchange goods" })).toBeVisible();
    await page.getByTestId("srn-invoice-picker-results").getByRole("button", { name: /2001/ }).click();
    await line(page, 0).getByTestId("srn-qty").fill("2");
    await line(page, 0).getByRole("combobox", { name: /Stock for/ }).click();
    await page.getByRole("option", { name: "Goes back to stock" }).click();
    await page.getByRole("combobox", { name: /Reason/ }).click();
    await page.getByRole("option", { name: "Damaged" }).click();
    await page.getByRole("button", { name: "Save as draft" }).click();
    await page.getByTestId("srn-open").click();

    // The settlement is already "exchange", so it is one click and a confirmation.
    await page.getByTestId("sr-post-submit").click();
    await expect(page.getByRole("dialog")).toContainText("kept for the customer's next bill");
    await page.getByRole("dialog").getByRole("button", { name: "Post return" }).click();
    await expect(page.getByTestId("sr-exchange-left")).toHaveText("₹22.40");
    await expect(page.getByTestId("sr-exchange-code")).toHaveText(/^[A-HJ-NP-Z2-9]{4}-[A-HJ-NP-Z2-9]{4}-[A-HJ-NP-Z2-9]{4}$/);
    await page.getByTestId("sr-exchange-bill").click();

    await expect(page.getByTestId("pos-exchange-left")).toHaveText("₹22.40");
    await expect(page.getByTestId("pos-exchange-use")).toBeDisabled();
    await page.getByTestId("pos-search").fill("acme");
    await page.getByTestId("pos-result").first().click();
    await expect(page.getByTestId("pos-exchange-use")).toHaveText("Use it, then take ₹89.60");
    await page.getByTestId("pos-exchange-use").click();
    const split = page.getByRole("dialog");
    await expect(split.getByTestId("pos-pay-VOUCHER")).toHaveValue("22.40");
    await expect(split.getByTestId("pos-change")).toHaveText("₹89.60");
    await split.getByTestId("pos-pay-CASH").fill("89.60");
    await split.getByTestId("pos-save-bill").click();
    await expect(page.getByRole("dialog")).toContainText("INV/26-27/");
    await expect(page.getByTestId("pos-exchange")).toContainText("has been used");
  });

  test("Ctrl+Enter saves from the quantity box and Esc asks before leaving a started return", async ({ page }) => {
    await signUpThroughForm(page);
    await setFlag(page, "invoices");
    await openInvoice(page);
    await line(page, 1).getByTestId("srn-qty").fill("1");
    await page.keyboard.press("Escape");
    await expect(page.getByRole("dialog")).toContainText("Leave without saving?");
    await page.keyboard.press("Escape");
    await page.getByRole("combobox", { name: /Reason/ }).click();
    await page.getByRole("option", { name: "Wrong item given" }).click();
    await line(page, 1).getByTestId("srn-qty").press("Control+Enter");
    await expect(page.getByTestId("srn-saved")).toBeVisible();
  });

  test("the API's refusal of a quantity shows under that line", async ({ page }) => {
    await signUpThroughForm(page);
    await setFlag(page, "invoices");
    await openInvoice(page, "INV/26-27/2003");
    // Someone returned the goods from another till after this form was opened: the API refuses the quantity.
    await watchSaves(page, { status: 422, body: { status: 422, code: "RETURNS_QTY_EXCEEDS_SOLD", detail: "Example Syrup 100 ml: only 0 can still be returned (sold 1, already returned 1).", field: "lines[0].qty" } });
    await page.getByRole("combobox", { name: /Reason/ }).click();
    await page.getByRole("option", { name: "Expired" }).click();
    await line(page, 0).getByTestId("srn-qty").fill("1");
    await page.getByRole("button", { name: "Save as draft" }).click();
    await expect(line(page, 0)).toContainText("only 0 can still be returned");
    await expect(page.getByTestId("srn-saved")).toHaveCount(0);
  });

  test("a failed save keeps the form and a retry sends the same Idempotency-Key", async ({ page }) => {
    await signUpThroughForm(page);
    await setFlag(page, "invoices");
    await openInvoice(page);
    await watchSaves(page, { status: 500, body: { status: 500, code: "HTTP_500" } });
    await page.getByRole("combobox", { name: /Reason/ }).click();
    await page.getByRole("option", { name: "Damaged" }).click();
    await line(page, 0).getByTestId("srn-qty").fill("1");
    await page.getByRole("button", { name: "Save as draft" }).click();
    await expect(page.getByText("Something went wrong on our side. Try again in a moment.")).toBeVisible();
    await expect(line(page, 0).getByTestId("srn-qty")).toHaveValue("1");
    await page.getByRole("button", { name: "Save as draft" }).click();
    await expect(page.getByTestId("srn-saved")).toBeVisible();
    const keys = await page.evaluate(() => (window as unknown as { __saveKeys: (string | null)[] }).__saveKeys);
    expect(keys).toHaveLength(2);
    expect(keys[0]).toBeTruthy();
    expect(keys[1]).toBe(keys[0]);
  });

  test("the form fits a 375 px phone", async ({ page }) => {
    await page.setViewportSize({ width: 375, height: 812 });
    await signUpThroughForm(page);
    await setFlag(page, "invoices");
    await openInvoice(page);
    const overflow = await page.evaluate(() => document.documentElement.scrollWidth - window.innerWidth);
    expect(overflow).toBeLessThanOrEqual(1);
  });
});
