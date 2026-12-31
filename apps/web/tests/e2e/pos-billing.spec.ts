import { expect, test, type Page } from "@playwright/test";
import { signUpThroughForm } from "./fixtures";

/**
 * Counter billing (/sales/pos) on the MSW mocks, synthetic medicines only. The first medicine has two batches; the third has
 * the same salt, is cheaper and is close to expiry. Runs on the counter-pc and phone projects.
 */
const open = async (page: Page) => {
  await signUpThroughForm(page);
  await page.goto("/sales/pos/");
  await expect(page.getByTestId("pos-search")).toBeVisible();
};
const add = async (page: Page, name: string) => {
  const before = await page.getByTestId("pos-line").count();
  await page.getByTestId("pos-search").fill(name);
  await page.getByTestId("pos-result").first().click();
  await expect(page.getByTestId("pos-line")).toHaveCount(before + 1);
};
const scan = async (page: Page, code: string) => {
  await page.getByTestId("pos-search").focus();
  await page.keyboard.type(code, { delay: 0 });
  await page.keyboard.press("Enter");
};
const total = (page: Page) => page.getByTestId("pos-total-grand");
const onCounter = () => test.skip(test.info().project.name === "phone", "F-keys belong to the counter PC");

test.describe("POS billing", () => {
  test.beforeEach(async ({ page }) => open(page));

  test("bills with the keyboard: search, quantity, cash with change, save", async ({ page }) => {
    await page.getByTestId("pos-search").fill("acme");
    await expect(page.getByTestId("pos-result")).toHaveCount(1);
    await expect(page.getByTestId("pos-result")).toContainText("Rack A-01");
    await page.getByTestId("pos-search").press("Enter");
    await page.getByTestId("pos-qty").fill("2");
    await expect(total(page)).toHaveText(/224\.00/);
    await expect(page.getByTestId("pos-total-taxable")).toHaveText(/200\.00/);
    await expect(page.getByTestId("pos-total-cgst")).toHaveText(/12\.00/);
    await page.getByTestId("pos-received").fill("300");
    await expect(page.getByTestId("pos-quick-change")).toHaveText(/76\.00/);
    await page.keyboard.press("F10");
    await expect(page.getByRole("dialog")).toContainText("INV/26-27/");
    await expect(page.getByTestId("pos-line")).toHaveCount(0);
  });

  test("shows each batch's stock, wants a reason for a later one, and explains short stock", async ({ page }) => {
    await add(page, "feverfix");
    await expect(page.getByTestId("pos-batch-stock")).toContainText("10 left, 2 batches");
    await page.getByRole("combobox", { name: "Batch of Feverfix 500" }).click();
    await page.getByRole("option", { name: /LATE .* 10 left/ }).click();
    await expect(page.getByTestId("pos-pay")).toBeDisabled();
    await page.getByTestId("pos-fefo-reason").fill("Customer asked for the longer date");
    await expect(page.getByTestId("pos-pay")).toBeEnabled();
    await page.getByTestId("pos-qty").fill("11");
    await expect(page.getByText("has only 10 left")).toBeVisible();
    await expect(page.getByTestId("pos-pay")).toBeDisabled();
  });

  test("a scan adds the first-expiry batch, which can be sold loose and removed", async ({ page }) => {
    await scan(page, "8901234567890");
    await expect(page.getByTestId("pos-line-batch")).toContainText("EARLY");
    await page.getByTestId("pos-loose").check();
    await page.getByTestId("pos-qty").fill("5");
    await expect(total(page)).toHaveText(/56\.00/);
    await page.getByRole("button", { name: "Remove Feverfix 500 (Ctrl+Delete)" }).locator("visible=true").click();
    await expect(page.getByTestId("pos-line")).toHaveCount(0);
  });

  test("Enter right after fast typing still adds the medicine, and a slow scanner still finds an unknown code", async ({ page }) => {
    await page.getByTestId("pos-search").focus();
    await page.keyboard.type("feverfix", { delay: 60 });
    await page.keyboard.press("Enter");
    await expect(page.getByTestId("pos-line")).toHaveCount(1);
    await page.getByTestId("pos-search").focus();
    await page.keyboard.type("8901234567913", { delay: 60 });
    await page.keyboard.press("Enter");
    await expect(page.getByTestId("pos-unknown-hit")).toContainText("Feverless 500 Tablet");
  });

  test("a misspelt name offers near matches and Enter does not bill one by itself", async ({ page }) => {
    const box = page.getByTestId("pos-search");
    await box.fill("paracetmol");
    await expect(page.getByTestId("pos-similar")).toBeVisible();
    await box.press("Enter");
    await expect(page.getByTestId("pos-line")).toHaveCount(0);
    await box.press("ArrowDown");
    await box.press("Enter");
    await expect(page.getByTestId("pos-line")).toHaveCount(1);
  });

  test("an unknown barcode offers to add the medicine and billing goes on", async ({ page }) => {
    await scan(page, "8901234567913");
    await expect(page.getByTestId("pos-unknown-hit")).toContainText("Feverless 500 Tablet");
    await expect(page.getByTestId("pos-unknown-add")).toHaveAttribute("href", "/masters/items/new/?barcode=8901234567913");
    await page.getByTestId("pos-unknown-close").click();
    await expect(page.getByTestId("pos-search")).toBeFocused();
    await add(page, "cough");
    await page.goto("/masters/items/new/?barcode=8901234567913");
    await expect(page.getByTestId("add-scanned-code")).toContainText("8901234567913");
  });

  test("a cheaper medicine with the same salt replaces a line only when it is ticked", async ({ page }) => {
    await add(page, "feverfix");
    await page.getByTestId("pos-convert").click();
    await expect(page.getByTestId("pos-convert-apply")).toBeDisabled();
    await expect(page.getByTestId("pos-convert-row")).toContainText("Saves ₹32.00");
    await page.getByTestId("pos-convert-row").getByRole("checkbox").check();
    await page.getByTestId("pos-convert-apply").click();
    await expect(page.getByTestId("pos-line")).toContainText("Tempdown 500");
    await expect(page.getByTestId("pos-line-converted")).toHaveText("Instead of Feverfix 500");
    await expect(total(page)).toHaveText(/80\.00/);
  });

  test("alternatives of a line show stock, expiry and margin and take its place", async ({ page }) => {
    await add(page, "feverfix");
    await page.getByTestId("pos-line-alternatives").click();
    await expect(page.getByTestId("pos-substitute")).toContainText("Margin 24.00%");
    await page.getByTestId("pos-substitute").click();
    await expect(page.getByTestId("pos-line")).toHaveCount(1);
    await expect(page.getByTestId("pos-line")).toContainText("Tempdown 500");
  });

  test("a batch close to expiry suggests its discount", async ({ page }) => {
    onCounter();
    await add(page, "tempdown");
    await page.getByTestId("pos-near-expiry").click();
    await expect(page.getByTestId("pos-discount")).toHaveValue("10");
    await expect(total(page)).toHaveText(/72\.00/);
    await expect(page.getByTestId("pos-near-expiry")).toHaveCount(0);
  });

  test("the same salt twice must be confirmed before the bill is saved", async ({ page }) => {
    await add(page, "feverfix");
    await add(page, "tempdown");
    await expect(page.getByTestId("pos-safety-note")).toContainText("1 safety warning to check");
    await page.getByTestId("pos-pay").click();
    await expect(page.getByTestId("pos-safety")).toContainText("have the same salt");
    await expect(page.getByTestId("pos-safety-confirm")).toBeDisabled();
    await page.getByTestId("pos-safety-check").check();
    await page.getByTestId("pos-safety-confirm").click();
    await expect(page.getByRole("dialog")).toContainText("INV/26-27/");
  });

  test("a service is added, billed with its own tax, and a new one can be made", async ({ page }) => {
    await page.getByTestId("pos-services").click();
    await page.getByTestId("pos-service-new").click();
    await page.getByTestId("pos-service-name").fill("Sugar check");
    await page.getByTestId("pos-service-sac").fill("300490");
    await page.getByTestId("pos-service-rate").fill("50");
    await page.getByTestId("pos-service-exempt").check();
    await page.getByTestId("pos-service-save").click();
    await expect(page.getByText("starts with 99.", { exact: false }).last()).toBeVisible();
    await page.getByTestId("pos-service-sac").fill("999316");
    await page.getByTestId("pos-service-save").click();
    await expect(page.getByTestId("pos-service")).toHaveCount(2);
    await page.getByTestId("pos-service").filter({ hasText: "Home delivery" }).click();
    await page.getByTestId("pos-service-qty").fill("2");
    await expect(page.getByTestId("pos-total-services")).toHaveText(/118\.00/);
    await expect(total(page)).toHaveText(/118\.00/);
    await page.getByTestId("pos-pay").click();
    await expect(page.getByRole("dialog")).toContainText("INV/26-27/");
  });

  test("UPI shows a QR with the amount, and a doctor can be put on the bill", async ({ page }) => {
    await add(page, "cough");
    await page.getByTestId("pos-mode-UPI").click();
    await expect(page.getByRole("img", { name: "UPI QR code for ₹84.00" })).toBeVisible();
    await page.getByTestId("pos-rx-open").click();
    await page.getByTestId("pos-doctor-picker-search").fill("synthetic");
    await page.getByTestId("pos-doctor-picker-results").getByRole("button").first().click();
    await expect(page.getByTestId("pos-doctor")).toHaveText("Dr Synthetic");
  });

  const razorpayOn = (page: Page, mode: "test" | "live" = "test") => page.evaluate((m) => fetch("/api/v1/payment-gateway", { method: "PUT", headers: { "Content-Type": "application/json" }, body: JSON.stringify({ keyId: `rzp_${m}_synthetic1`, keySecret: "synthetic", enabled: true }) }), mode);

  test("Razorpay: Save on a UPI bill opens the QR, and the bill saves itself with the payment id once paid", async ({ page }) => {
    await razorpayOn(page);
    await add(page, "cough");
    await page.getByTestId("pos-mode-UPI").click();
    await expect(page.getByTestId("pos-razorpay-ask")).toBeEnabled();
    const posted = page.waitForRequest((r) => r.url().endsWith("/api/v1/pos/bills") && r.method() === "POST");
    await page.getByTestId("pos-pay").click();
    await expect(page.getByRole("img", { name: "Razorpay QR code for ₹84.00" })).toBeInViewport({ ratio: 1 });
    await expect(page.getByText("Test mode: no real money moves")).toBeVisible();
    expect((await posted).postDataJSON().payments).toEqual([{ tender: "UPI", amount: "84.00", reference: "pay_synthetic0001" }]);
    await expect(page.getByRole("dialog")).toContainText("INV/26-27/");
  });

  test("Razorpay live keys: the QR is one that UPI apps scan themselves", async ({ page }) => {
    await razorpayOn(page, "live");
    await add(page, "cough");
    await page.getByTestId("pos-mode-UPI").click();
    await expect(page.getByTestId("pos-razorpay-ask")).toBeEnabled();
    await page.getByTestId("pos-pay").click();
    await expect(page.getByRole("img", { name: "UPI QR code for ₹84.00" }).last()).toBeInViewport({ ratio: 1 });
    // Only the QR: it was read out of Razorpay's poster and drawn again, without the poster.
    await expect(page.getByTestId("pos-razorpay-qr").getByTestId("invoice-qr")).toBeVisible();
    await expect(page.getByTestId("pos-razorpay-poster")).toHaveCount(0);
    await page.screenshot({ path: test.info().outputPath("qr.png") });
    await expect(page.getByRole("dialog")).toContainText("scans this with GPay, PhonePe");
    await expect(page.getByRole("dialog")).toContainText("INV/26-27/", { timeout: 15_000 });
  });

  test("Razorpay: closing the QR saves nothing; paid another way saves the bill", async ({ page }) => {
    await razorpayOn(page);
    await add(page, "cough");
    await page.getByTestId("pos-mode-UPI").click();
    await expect(page.getByTestId("pos-razorpay-ask")).toBeEnabled();
    await page.keyboard.press("F10");
    await expect(page.getByTestId("pos-razorpay-qr")).toBeVisible();
    await page.keyboard.press("Escape");
    await expect(page.getByTestId("pos-razorpay-dialog")).toHaveCount(0);
    await expect(page.getByTestId("pos-line")).toHaveCount(1);
    await page.getByTestId("pos-pay").click();
    await page.getByTestId("pos-razorpay-skip").click();
    await expect(page.getByRole("dialog")).toContainText("INV/26-27/");
  });

  test("Razorpay on a split bill: the UPI part is asked for, stays paid when the dialog is closed, and pays its part", async ({ page }) => {
    await razorpayOn(page);
    await add(page, "cough");
    await page.getByTestId("pos-mode-UPI").click();
    await expect(page.getByTestId("pos-razorpay-ask")).toBeEnabled();
    await page.getByTestId("pos-mode-CASH").click();
    await page.getByTestId("pos-split").click();
    await page.getByTestId("pos-pay-UPI").fill("50");
    await page.getByTestId("pos-razorpay-ask").click();
    await expect(page.getByRole("img", { name: "Razorpay QR code for ₹50.00" })).toBeInViewport({ ratio: 1 });
    await expect(page.getByTestId("pos-razorpay-dialog")).toHaveCount(0, { timeout: 15_000 });
    await expect(page.getByRole("dialog").getByTestId("pos-online-paid")).toContainText("₹50.00 received through Razorpay");
    await expect(page.getByTestId("pos-pay-UPI")).toHaveJSProperty("readOnly", true);
    // Closing the dialog keeps the money on this bill.
    await page.getByRole("dialog").getByRole("button", { name: "Cancel" }).click();
    await expect(page.getByTestId("pos-payment-problem")).toContainText("already paid online");
    await page.getByTestId("pos-split").click();
    await expect(page.getByTestId("pos-pay-UPI")).toHaveValue("50.00");
    await page.getByTestId("pos-pay-CASH").fill("34");
    const posted = page.waitForRequest((r) => r.url().endsWith("/api/v1/pos/bills") && r.method() === "POST");
    await page.getByTestId("pos-save-bill").click();
    expect((await posted).postDataJSON().payments).toEqual([{ tender: "CASH", amount: "34" }, { tender: "UPI", amount: "50.00", reference: "pay_synthetic0001" }]);
    await expect(page.getByRole("dialog")).toContainText("INV/26-27/");
  });

  test("F1 opens the drug reference, ? the keys and F12 the sales return", async ({ page }) => {
    onCounter();
    await page.keyboard.press("?");
    await expect(page.getByTestId("pos-shortcuts")).toContainText("Lower-price equivalents");
    await page.keyboard.press("Escape");
    await add(page, "feverfix");
    await page.keyboard.press("F1");
    await expect(page.getByTestId("drug-reference")).toContainText("the Indian label may differ");
    await expect(page.getByTestId("drug-reference")).toContainText("Acetaminophen");
    await page.keyboard.press("Escape");
    await expect(page.getByTestId("pos-item-info")).toHaveCount(0);
    await page.keyboard.press("F12");
    await expect(page.getByText("Hold or finish this bill before taking a return.")).toBeVisible();
    await page.getByTestId("pos-clear").click();
    await page.keyboard.press("F12");
    await expect(page).toHaveURL(/\/sales\/returns\/new/);
  });

  test("walk-in details go into a new customer, who can then be corrected", async ({ page }) => {
    await page.getByTestId("pos-walk-in-more").click();
    await page.getByTestId("pos-walk-in-mobile").fill("9876500044");
    await page.getByLabel("Age", { exact: true }).fill("41");
    await page.getByRole("button", { name: "Save as customer" }).click();
    await expect(page.getByTestId("pos-new-mobile")).toHaveValue("9876500044");
    await expect(page.getByTestId("pos-new-age")).toHaveValue("41");
    await page.getByTestId("pos-new-name").fill("Synthetic Regular");
    await page.getByTestId("pos-new-address").fill("1 Example Street");
    await page.getByTestId("pos-new-pin").fill("600001");
    await page.getByTestId("pos-new-allergies").fill("Synthetic allergy");
    await page.getByTestId("pos-new-city").fill("Example City");
    const state = page.getByTestId("pos-new-customer").getByRole("combobox", { name: /^State/ });
    if (await state.getByText("Choose the state").isVisible()) {
      await state.click();
      await page.getByRole("option").first().click();
    }
    await page.getByTestId("pos-new-save").click();
    await expect(page.getByText("Ask the customer to agree before these details are kept")).toBeVisible();
    await page.getByTestId("pos-new-consent").check();
    await page.getByTestId("pos-new-save").click();
    await expect(page.getByTestId("pos-customer-name")).toHaveText("Synthetic Regular");

    await page.getByTestId("pos-customer-edit").click();
    await page.getByTestId("pos-edit-name").fill("Synthetic Corrected");
    await page.getByTestId("pos-edit-save").click();
    await expect(page.getByTestId("pos-customer-name")).toHaveText("Synthetic Corrected");
  });

  test("walk-ins who came again can be saved as customers", async ({ page }) => {
    await page.getByTestId("pos-walk-in-more").click();
    await page.getByTestId("pos-repeat-walk-ins").click();
    await page.getByTestId("pos-repeat-walk-in").getByRole("button", { name: "Save as customer" }).click();
    await expect(page.getByTestId("pos-new-name")).toHaveValue("Synthetic Walk-in");
    await expect(page.getByTestId("pos-new-mobile")).toHaveValue("9876500033");
  });

  test("works at phone width", async ({ page }) => {
    await page.setViewportSize({ width: 375, height: 812 });
    await add(page, "cough");
    await expect(total(page)).toHaveText(/84\.00/);
    const overflow = await page.evaluate(() => document.documentElement.scrollWidth - document.documentElement.clientWidth);
    expect(overflow).toBeLessThanOrEqual(0);
  });

  test("a kit adds one line per component, labelled with the kit", async ({ page }) => {
    await page.getByTestId("pos-search").fill("kit");
    await expect(page.getByTestId("pos-kit")).toContainText("Fever care kit");
    await page.getByTestId("pos-kit").click();
    await expect(page.getByTestId("pos-line-kit").first()).toHaveText("In Fever care kit");
  });
});
