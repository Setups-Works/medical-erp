import { expect, test } from "@playwright/test";
import { signUpThroughForm } from "./fixtures";

/**
 * Supplier income-tax and MSME details (PTY-22, PTY-23), payment reminders (PTY-21), bank change approval (PTY-20) and
 * the MSME payables card, on the MSW mocks. Synthetic data only.
 */
test.describe("supplier tax, MSME, reminders and bank approval", () => {
  test.beforeEach(async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto("/masters/suppliers/");
    await page.getByRole("link", { name: "Sample Distributors" }).click();
    await expect(page.getByRole("heading", { level: 1, name: "Sample Distributors" })).toBeVisible();
  });

  test("owner records PAN, TDS and MSME details and they show", async ({ page }) => {
    const card = page.getByTestId("party-tax");
    await expect(card).toContainText("Not recorded");
    await card.getByTestId("tax-edit").click();

    await card.getByTestId("tax-pan").fill("abcde12");
    await card.getByTestId("tax-save").click();
    await expect(card).toContainText("Enter a 10-character PAN");

    await card.getByTestId("tax-pan").fill("abcde1234f");
    await card.getByTestId("tax-tds").check();
    await card.getByTestId("tax-save").click();
    await expect(card).toContainText("Choose the TDS section");
    await card.getByTestId("tax-section").click();
    await page.getByRole("option", { name: /194Q/ }).click();

    await card.getByTestId("tax-msme").click();
    await page.getByRole("option", { name: "Small" }).click();
    await card.getByTestId("tax-udyam").fill("udyam-tn-00-0000001");
    await card.getByTestId("tax-agreement").fill("30");
    await card.getByTestId("tax-save").click();

    const summary = card.getByTestId("tax-summary");
    await expect(summary).toContainText("ABCDE1234F");
    await expect(summary).toContainText("194Q");
    await expect(summary).toContainText("Small");
    await expect(summary).toContainText("UDYAM-TN-00-0000001");
    await expect(summary).toContainText("30");
  });

  test("owner sets payment reminders, then removes them", async ({ page }) => {
    const card = page.getByTestId("party-reminders");
    await expect(card).toContainText("No reminders are set");
    await card.getByTestId("reminders-edit").click();
    await card.getByTestId("reminders-days").fill("99");
    await card.getByTestId("reminders-save").click();
    await expect(card).toContainText("Enter 1 to 5 numbers from 0 to 60");
    await card.getByTestId("reminders-days").fill("7, 3, 0");
    await card.getByTestId("reminders-save").click();
    await expect(card.getByTestId("reminders-summary")).toContainText("on the due date, 3 days before, 7 days before");
    await card.getByTestId("reminders-clear").click();
    await expect(card).toContainText("No reminders are set");
  });

  test("a bank change waits for approval and its maker can withdraw it", async ({ page }) => {
    await page.getByTestId("supplier-bank-edit").click();
    await page.getByTestId("supplier-bank-holder").fill("Needs Approval Traders");
    await page.getByTestId("supplier-bank-ifsc").fill("ZZZZ0000000");
    await page.getByTestId("supplier-bank-name").fill("Sample Bank");
    await page.getByTestId("supplier-bank-branch").fill("Main");
    await page.getByTestId("supplier-bank-number").fill("123456789012");
    await page.getByTestId("supplier-bank-confirm").fill("123456789012");
    await page.getByTestId("supplier-bank-save").click();

    const pending = page.getByTestId("supplier-bank-pending");
    await expect(pending).toContainText("Waiting for approval");
    await expect(pending).toContainText("9012");
    await expect(page.getByTestId("supplier-bank-approve")).toHaveCount(0);
    await page.getByTestId("supplier-bank-withdraw").click();
    await expect(pending).toHaveCount(0);
    await expect(page.getByTestId("supplier-bank-edit")).toBeVisible();
  });

  test("the suppliers list shows what is late to micro and small suppliers", async ({ page }) => {
    await page.goto("/masters/suppliers/");
    const card = page.getByTestId("msme-payables");
    await expect(card).toContainText("Payments due to micro and small suppliers");
    await expect(card.getByTestId("msme-summary")).toContainText("1 late");
    await expect(card.getByTestId("msme-row")).toContainText("Zeta Works");
    await expect(card.getByTestId("msme-row")).toContainText("14 days late");
  });

  test("owner keeps a second account with a UPI ID, makes it the main one and removes the old one", async ({ page }) => {
    const fill = async (holder: string, number: string, upi: string) => {
      await page.getByTestId("supplier-bank-holder").fill(holder);
      await page.getByTestId("supplier-bank-ifsc").fill("ZZZZ0000000");
      await page.getByTestId("supplier-bank-name").fill("Sample Bank");
      await page.getByTestId("supplier-bank-branch").fill("Main");
      await page.getByTestId("supplier-bank-number").fill(number);
      await page.getByTestId("supplier-bank-confirm").fill(number);
      if (upi) await page.getByTestId("supplier-bank-upi").fill(upi);
      await page.getByTestId("supplier-bank-save").click();
    };
    await page.getByTestId("supplier-bank-edit").click();
    await fill("Sample Distributors", "123456789012", "main@okhdfc");
    await expect(page.getByTestId("supplier-bank-upi-shown")).toHaveText("main@okhdfc");

    await page.getByTestId("supplier-bank-add").click();
    await page.getByTestId("supplier-bank-holder").fill("Second Account");
    await page.getByTestId("supplier-bank-ifsc").fill("ZZZZ0000000");
    await page.getByTestId("supplier-bank-name").fill("Sample Bank");
    await page.getByTestId("supplier-bank-branch").fill("Main");
    await page.getByTestId("supplier-bank-number").fill("999988887777");
    await page.getByTestId("supplier-bank-confirm").fill("999988887777");
    await page.getByTestId("supplier-bank-upi").fill("not a upi");
    await page.getByTestId("supplier-bank-save").click();
    await expect(page.getByText("Enter a UPI ID like name@bank.").first()).toBeVisible();
    await page.getByTestId("supplier-bank-upi").fill("second@oksbi");
    await page.getByTestId("supplier-bank-save").click();

    const others = page.getByTestId("supplier-bank-others");
    await expect(others).toContainText("Second Account");
    await expect(others).toContainText("second@oksbi");
    await page.getByTestId("supplier-bank-make-main").click();
    await expect(page.getByTestId("supplier-bank")).toContainText("ending 7777");
    await expect(others).toContainText("ending 9012");
    await page.getByTestId("supplier-bank-remove").click();
    await expect(page.getByTestId("supplier-bank-other")).toHaveCount(0);
  });

  test("owner uploads, downloads and removes the Udyam certificate", async ({ page }) => {
    const card = page.getByTestId("party-tax");
    await card.getByTestId("tax-edit").click();
    await card.getByTestId("tax-msme").click();
    await page.getByRole("option", { name: "Micro" }).click();
    await card.getByTestId("tax-udyam").fill("UDYAM-TN-00-0000009");
    await card.getByTestId("tax-save").click();

    const cert = card.getByTestId("udyam-certificate");
    await expect(cert).toContainText("Not uploaded");
    await card.getByTestId("udyam-input").setInputFiles({ name: "udyam.pdf", mimeType: "application/pdf", buffer: Buffer.from("%PDF-1.4 synthetic") });
    await expect(cert.getByTestId("udyam-download")).toBeVisible();
    await cert.getByTestId("udyam-remove").click();
    await expect(cert).toContainText("Not uploaded");
  });

  test("reminders can repeat after the due date", async ({ page }) => {
    const card = page.getByTestId("party-reminders");
    await card.getByTestId("reminders-edit").click();
    await card.getByTestId("reminders-overdue").fill("95");
    await card.getByTestId("reminders-save").click();
    await expect(card).toContainText("Enter 1 to 90 days");
    await card.getByTestId("reminders-overdue").fill("7");
    await card.getByTestId("reminders-save").click();
    await expect(card.getByTestId("reminders-summary")).toContainText("then every 7 days after");
  });
});
