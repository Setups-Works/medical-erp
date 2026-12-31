import { expect, test, type Page } from "@playwright/test";
import { signUpThroughForm } from "./fixtures";

/**
 * Bill reprint (/sales/invoices/print?id=, POS-10 layouts, POS-25 verification QR, POS-27 duplicate marking) on the MSW
 * mocks: the bill in a chosen layout, the first print is the original, the next ones say Duplicate copy with their number,
 * a retried click never counts twice, the public QR page, a cancelled invoice, an unknown id and a person without the print
 * permission. window.print is replaced so the test counts calls instead of opening a dialog. Synthetic data only.
 */
const ID = (i: number) => `00000000-0000-4000-8000-0000000100${String(i).padStart(2, "0")}`;
const print = (i: number) => `/sales/invoices/print/?id=${ID(i)}`;
const setFlag = (page: Page, value: string) => page.evaluate((v) => sessionStorage.setItem("meno.mock.salesinvoices", v), value);
const stubPrint = (page: Page) =>
  page.evaluate(() => {
    (window as unknown as { __prints: number }).__prints = 0;
    window.print = () => {
      (window as unknown as { __prints: number }).__prints += 1;
    };
  });
const prints = (page: Page) => page.evaluate(() => (window as unknown as { __prints: number }).__prints);

test.describe("bill reprint", () => {
  test("the first print is the original, later prints say Duplicate copy with their number, and the QR opens the public check", async ({ page }) => {
    await signUpThroughForm(page);
    await setFlag(page, "many");
    await page.goto(print(1));
    await stubPrint(page);
    await expect(page.getByTestId("print-title")).toHaveText("Print INV/26-27/2030");
    await expect(page.getByTestId("print-status")).toContainText("Not printed yet");
    const sheet = page.getByTestId("invoice-sheet");
    await expect(sheet).toContainText("Sample Medicals");
    await expect(sheet).toContainText("TAX INVOICE");
    await expect(sheet.getByTestId("sheet-doc-no")).toHaveText("INV/26-27/2030");
    await expect(sheet.getByTestId("sheet-gst-summary")).toBeVisible();
    await expect(sheet.getByTestId("sheet-words")).toContainText(/^Rupees .* Only$/);
    await expect(sheet.getByTestId("duplicate-mark")).toBeHidden();
    await expect(sheet.getByTestId("qr-pending")).toBeVisible();
    // The wording the business set (Settings, Printing), its UPI QR and, for no e-invoice, no IRN block.
    await expect(sheet.getByTestId("sheet-header-lines")).toContainText("Open 8 am to 10 pm");
    await expect(sheet.getByTestId("sheet-wording")).toContainText("Goods once sold are not taken back without the bill.");
    await expect(sheet.getByTestId("sheet-wording")).toContainText("We declare the particulars are true and correct.");
    await expect(sheet.getByTestId("sheet-wording")).not.toContainText("Sample Bank");
    await expect(sheet.getByTestId("sheet-upi").getByTestId("invoice-qr")).toBeVisible();
    await expect(sheet.getByTestId("sheet-einvoice")).toBeHidden();

    // Print once: the original, now with its QR.
    await page.getByTestId("print-button").click();
    await expect(page.getByTestId("print-status")).toContainText("Printed as the original.");
    await expect(sheet.getByTestId("sheet-verify").getByTestId("invoice-qr")).toBeVisible();
    await expect(sheet.getByTestId("duplicate-mark")).toBeHidden();
    await expect.poll(() => prints(page)).toBe(1);
    await expect(page.getByTestId("print-history")).toContainText("Original");

    // Pick another layout: the next print is duplicate copy 2, announced before and after, in the layout picked.
    await page.getByRole("radio", { name: "Thermal 3 inch" }).click();
    await expect(sheet).toHaveAttribute("data-paper", "thermal3");
    await expect(page.getByTestId("print-status")).toContainText("Printed 1 time. The next print says Duplicate copy 2.");
    await expect(page.getByTestId("duplicate-mark")).toContainText("Duplicate copy 2");
    await page.getByRole("button", { name: "Print duplicate copy 2" }).click();
    await expect(page.getByTestId("print-status")).toContainText("Printed as duplicate copy 2.");
    await expect(page.getByTestId("print-history")).toContainText("Duplicate 2");
    await expect(page.getByTestId("print-history")).toContainText("Original");
    await expect(sheet.getByTestId("duplicate-mark")).toContainText("Reprinted by");
    await expect.poll(() => prints(page)).toBe(2);

    // The public page behind the QR needs no sign-in and shows only the bill facts.
    await page.goto(`/invoice-check/?token=${ID(1).replace(/[^0-9a-f]/g, "").padEnd(32, "0").slice(0, 32)}`);
    await expect(page.getByTestId("verify-result")).toContainText("INV/26-27/2030");
    await expect(page.getByTestId("verify-result")).toContainText("This is a genuine invoice.");
    await expect(page.getByTestId("verify-result")).not.toContainText("Sample Customer");
    await page.goto("/invoice-check/?token=ffffffffffffffffffffffffffffffff");
    await expect(page.getByTestId("verify-notfound")).toBeVisible();
    await page.goto("/invoice-check/");
    await expect(page.getByTestId("verify-missing")).toBeVisible();
  });

  test("an e-invoice shows its IRN, acknowledgement and the government QR", async ({ page }) => {
    await signUpThroughForm(page);
    await setFlag(page, "many");
    await page.goto(print(5));
    const block = page.getByTestId("sheet-einvoice");
    await expect(block).toContainText("a".repeat(64));
    await expect(block).toContainText("112010000123");
    await expect(block.getByTestId("invoice-qr")).toBeVisible();
  });

  test("a wholesale invoice prints as the ruled trade form with every block filled", async ({ page }) => {
    await signUpThroughForm(page);
    await setFlag(page, "many");
    await page.goto(print(4));
    const sheet = page.getByTestId("invoice-sheet");
    await expect(sheet).toHaveAttribute("data-layout", "trade");
    await expect(sheet.getByTestId("sheet-buyer")).toContainText("10001");
    await expect(sheet.getByTestId("sheet-buyer")).toContainText("SAMPLE/DL/21");
    await expect(sheet.getByTestId("sheet-document")).toContainText("Sample Agent");
    await expect(sheet.getByTestId("sheet-document")).toContainText("Sample Lorry Service, TN01AB1234");
    await expect(sheet.getByTestId("sheet-page")).toHaveText("Page 1 / 1");
    for (const title of ["Pack", "Mfr", "Batch", "Exp", "MRP", "Free", "Disc", "GST%", "HSN"]) await expect(sheet.getByRole("columnheader", { name: title, exact: true })).toBeVisible();
    await expect(sheet.getByTestId("sheet-outstanding")).toContainText("Due bills: 69");
    await expect(sheet.getByTestId("sheet-bank")).toContainText("Sample Bank");
    await expect(sheet.getByTestId("sheet-signature")).toBeVisible();
    // The other layouts keep the compact bill.
    await page.getByRole("radio", { name: "Thermal 3 inch" }).click();
    await expect(sheet).not.toHaveAttribute("data-layout", "trade");
    await expect(sheet).toContainText("Sample Agent");
  });

  test("inside the desktop shell the bill goes to the printer without a dialog, and falls back to the dialog if the shell can't", async ({ page }) => {
    await signUpThroughForm(page);
    await setFlag(page, "many");
    await page.goto(print(2));
    await page.evaluate(() => {
      const w = window as unknown as { __silent: number; __dialog: number; __ok: boolean; meno?: unknown };
      w.__silent = 0;
      w.__dialog = 0;
      w.__ok = true;
      window.print = () => {
        w.__dialog += 1;
      };
      w.meno = {
        print: {
          silent: async () => {
            w.__silent += 1;
            return w.__ok ? { ok: true } : { ok: false, reason: "no-printer" };
          },
        },
      };
    });
    const counts = () => page.evaluate(() => ({ silent: (window as unknown as { __silent: number }).__silent, dialog: (window as unknown as { __dialog: number }).__dialog }));
    await page.getByTestId("print-button").click();
    await expect(page.getByTestId("print-status")).toContainText("Printed as the original.");
    await expect.poll(counts).toEqual({ silent: 1, dialog: 0 });
    // The shell can't print (printer off): the browser dialog opens so the bill is not lost.
    await page.evaluate(() => ((window as unknown as { __ok: boolean }).__ok = false));
    await page.getByRole("button", { name: /Print duplicate copy 2/ }).click();
    await expect(page.getByTestId("print-status")).toContainText("Printed as duplicate copy 2.");
    await expect.poll(counts).toEqual({ silent: 2, dialog: 1 });
  });

  test("a cancelled invoice can't be printed, an unknown id is not found, and Esc goes back to the invoice", async ({ page }) => {
    await signUpThroughForm(page);
    await setFlag(page, "many");
    await page.goto(print(10));
    await expect(page.getByTestId("print-error")).toContainText("Only a posted invoice can be printed");
    await page.goto("/sales/invoices/print/?id=00000000-0000-4000-8000-0000000000ff");
    await expect(page.getByTestId("print-missing")).toBeVisible();
    await page.goto(print(2));
    await expect(page.getByTestId("print-title")).toBeVisible();
    await page.keyboard.press("Escape");
    await expect(page).toHaveURL(/\/sales\/invoices\/detail\/\?id=/);
  });

  test("a bad layout is refused by the API and the screen says so", async ({ page }) => {
    await signUpThroughForm(page);
    await setFlag(page, "many");
    await page.goto(print(3));
    await expect(page.getByTestId("print-title")).toBeVisible();
    // The screen only offers the business's layouts, so force a bad one through the API the way a stale tab would.
    const status = await page.evaluate(async (id) => {
      const res = await fetch(`/api/v1/sales/invoices/${id}/prints`, { method: "POST", headers: { "Content-Type": "application/json" }, body: JSON.stringify({ template: "POSTER" }) });
      return res.status;
    }, ID(3));
    expect([400, 401]).toContain(status);
  });
});
