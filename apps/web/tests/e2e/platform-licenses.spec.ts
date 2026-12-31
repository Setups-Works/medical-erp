import { expect, test, type Page } from "@playwright/test";

/**
 * License console (LIC-02, LIC-08, LIC-11) on the MSW mocks: issue by keyboard, inline errors, detail, invoice and
 * credit note, and no sideways scrolling at 375 px and 1280 px in light and dark. Runs on counter-pc and phone.
 */
async function signIn(page: Page, path: string) {
  // A page load ends the staff session, so open the page first and let sign-in return to it.
  await page.goto(path);
  await page.getByTestId("platform-login-email").fill("admin@meno.test");
  await page.getByTestId("platform-login-password").fill("platform-pass-12");
  await page.getByTestId("platform-login-submit").click();
}

/** A plan to sell, made in the catalogue, then on to the console without a page load. */
async function openConsoleWithPlan(page: Page, isMobile: boolean) {
  await signIn(page, "/platform/plans/");
  await page.getByTestId("plan-add").click();
  await page.getByTestId("plan-code").fill("RETAIL_STD_1Y");
  await page.getByTestId("plan-name").fill("Retail Standard");
  await page.getByTestId("plan-durationMonths").fill("12");
  await page.getByTestId("plan-graceDays").fill("15");
  await page.getByTestId("plan-listPrice").fill("11999");
  await page.getByTestId("plan-validFrom").fill("2020-04-01");
  await page.getByTestId("plan-save").click();
  await expect(page.getByTestId("plan-row")).toBeVisible();
  if (isMobile) await page.getByTestId("menu-button").click();
  const menu = page.getByRole("navigation", { name: "Main" });
  // The catalogue's own group (Customers) is usually open already; a click would close it.
  const group = menu.getByRole("button", { name: "Customers" });
  if ((await group.getAttribute("aria-expanded")) !== "true") await group.click();
  await menu.getByRole("link", { name: "License console" }).click();
  if (isMobile) await page.keyboard.press("Escape");
  await expect(page.getByRole("heading", { level: 1, name: "License console" })).toBeVisible();
}

const sideways = (page: Page) => page.evaluate(() => document.documentElement.scrollWidth - window.innerWidth);

test("issue by keyboard, open the license, invoice it and credit the invoice", async ({ page, isMobile }) => {
  test.setTimeout(120_000);
  if (isMobile) await page.setViewportSize({ width: 375, height: 812 });
  await openConsoleWithPlan(page, isMobile);

  await page.getByTestId("license-add").focus();
  await page.keyboard.press("Enter");
  await expect(page.getByTestId("license-issue")).toBeVisible();
  await page.getByTestId("license-issue-submit").press("Enter");
  await expect(page.getByText("Enter the buyer's name.")).toBeVisible();
  await page.getByLabel("Buyer name").fill("Ravi Medicals");
  await page.getByLabel("Buyer email").fill("ravi@buyer.test");
  await page.getByTestId("license-plan").press("Enter");
  await page.keyboard.press("Enter");
  await expect(page.getByTestId("license-plan")).toContainText("Retail Standard");
  await page.getByTestId("license-issue-submit").press("Enter");
  await expect(page.getByTestId("license-key")).toContainText("MENO-");
  await page.keyboard.press("Escape");

  await page.getByRole("button", { name: "Open Ravi Medicals" }).click();
  await expect(page.getByTestId("license-detail")).toContainText("Not activated");
  await page.keyboard.press("Escape");

  await page.getByTestId("billing-open").click();
  await page.getByLabel("Marunthagam's legal name").fill("Test Seller");
  await page.getByLabel("Address").fill("1 Test Street");
  await page.getByLabel("GSTIN").fill("29ABCDE1234F1ZW");
  await page.getByLabel("Service code (SAC)").fill("997331");
  await page.getByLabel("GST rate %").fill("18");
  await page.getByLabel("Invoice prefix").fill("MN");
  await page.getByLabel("Credit note prefix").fill("CN");
  await page.getByTestId("billing-profile").getByRole("button", { name: "Save" }).click();
  await expect(page.getByTestId("billing-profile")).toBeHidden();

  await page.getByRole("button", { name: "Open Ravi Medicals" }).click();
  const invoices = page.getByTestId("license-invoices");
  await invoices.getByRole("button", { name: "Raise invoice" }).click();
  await invoices.getByLabel("Amount before GST").fill("1000");
  await invoices.getByLabel("Buyer address").fill("12 Market Road");
  await invoices.getByLabel("Buyer GSTIN (optional)").fill("29ABCDE1234F1ZW");
  await invoices.getByTestId("license-invoice-form").getByRole("button", { name: "Raise invoice" }).click();
  await expect(invoices).toContainText("MN/26-27/00001");
  await invoices.getByRole("button", { name: "Credit note for MN/26-27/00001" }).click();
  await invoices.getByLabel("Reason").fill("Raised twice");
  await invoices.getByRole("button", { name: "Raise credit note" }).click();
  await expect(invoices).toContainText("credit note");

  // The app keeps its own theme, so switch with its button and look at the same license again.
  for (const theme of ["light", "dark"] as const) {
    await page.keyboard.press("Escape");
    if (theme === "dark") await page.getByRole("button", { name: "Switch to dark" }).click();
    await expect(page.locator("html")).toHaveClass(theme === "dark" ? /(^| )dark( |$)/ : /^(?!.*(^| )dark( |$))/);
    await page.getByRole("button", { name: "Open Ravi Medicals" }).click();
    await expect(invoices).toContainText("credit note");
    expect(await sideways(page)).toBeLessThanOrEqual(0);
    await page.screenshot({ path: `test-results/licenses-${isMobile ? 375 : 1280}-${theme}.png`, animations: "disabled" });
  }
});

test("the issue form's checkboxes can be changed", async ({ page }) => {
  await signIn(page, "/platform/licenses/");
  await page.getByTestId("license-add").click();
  const trial = page.getByLabel("Trial license");
  const email = page.getByLabel("Email the key to the buyer");
  await expect(trial).not.toBeChecked();
  await expect(email).toBeChecked();
  await trial.check();
  await email.uncheck();
  await expect(trial).toBeChecked();
  await expect(email).not.toBeChecked();
});
