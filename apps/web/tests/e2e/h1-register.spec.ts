import { expect, test, type Page } from "@playwright/test";
import { signUpThroughForm } from "./fixtures";

/**
 * Schedule H / H1 register (/compliance/registers/h1, CMP-01, RPT-09) on the MSW mocks: the honest banners, the empty state,
 * the register table with its particulars, schedule / search filters and paging, the printable view, the CSV with its
 * formula guard, the error state, someone without the permission, and the 1280 px / 375 px fit. All names, drugs and
 * addresses are synthetic. The mock switch `meno.mock.register` = many (60 entries) / sample (3) / error.
 */
const useMock = (page: Page, value: string) => page.evaluate((v) => sessionStorage.setItem("meno.mock.register", v), value);

async function open(page: Page, mock?: string) {
  await signUpThroughForm(page);
  if (mock) await useMock(page, mock);
  await page.goto("/compliance/registers/h1/");
  await expect(page.getByRole("heading", { level: 1, name: "Schedule H / H1 register" })).toBeVisible();
}

test.describe("Schedule H / H1 register", () => {
  test("opens the existing register from the Statutory Registers route", async ({ page }) => {
    test.setTimeout(60_000);
    await signUpThroughForm(page);
    await useMock(page, "sample");
    await page.goto("/compliance/registers/");
    await expect(page.getByRole("heading", { level: 1, name: "Statutory registers" })).toBeVisible();
    await expect(page.getByTestId("register-row")).toHaveCount(3);
    await expect(page.getByTestId("register-notes")).toContainText(
      "Entries come from captured prescriptions. The bill number appears once the prescription is linked to its sale.",
    );
  });

  test("says entries come from prescriptions not sales, that opening it is logged, and starts empty", async ({ page }) => {
    await open(page);
    const notes = page.getByTestId("register-notes");
    await expect(notes).toContainText("Entries come from captured prescriptions. The bill number appears once the prescription is linked to its sale.");
    await expect(notes).toContainText("State and narcotic register formats are not confirmed.");
    await expect(notes).toContainText("every page you view and every download is logged");
    await expect(page.getByTestId("register-empty")).toContainText("No Schedule H1 entries yet.");
    await expect(page.getByTestId("register-print")).toBeDisabled();
    await expect(page.getByText("Read only: to correct an entry, correct its prescription.")).toBeVisible();
  });

  test("shows the particulars of each entry and filters by schedule, date and search", async ({ page }) => {
    await open(page, "sample");
    const rows = page.getByTestId("register-row");
    await expect(rows).toHaveCount(3);
    const first = rows.first();
    await expect(first).toContainText("RX-TEST-001");
    await expect(first).toContainText("Dr Synthetic Prescriber");
    await expect(first).toContainText("12 Test Road, Test Town, 600001");
    await expect(first).toContainText("Synthetic Patient 1");
    await expect(first).toContainText("9 Synthetic Lane, Test Town");
    await expect(first).toContainText("Synthetic Tablet 1");
    await expect(first).toContainText("INV/26-27/000001");
    await expect(first).toContainText("Synthetic Labs · Batch SB-001");
    await expect(first.getByTestId("register-line")).toHaveCount(1);
    await expect(first).toContainText("15 December 2029");
    await expect(page.getByTestId("register-summary")).toContainText("3 entries match");

    await page.getByRole("combobox", { name: "Schedule" }).click();
    await page.getByRole("option", { name: "Schedule H", exact: true }).click();
    await expect(page.getByTestId("register-empty")).toContainText("No Schedule H entries yet.");
    await page.getByRole("combobox", { name: "Schedule" }).click();
    await page.getByRole("option", { name: "Schedule H1" }).click();
    await expect(rows).toHaveCount(3);

    await page.keyboard.press("/");
    await expect(page.getByTestId("register-search")).toBeFocused();
    await page.keyboard.type("syrup");
    await expect(rows).toHaveCount(1);
    await expect(rows.first()).toContainText("Synthetic Syrup");
    await page.keyboard.press("Escape");
    await expect(rows).toHaveCount(3);
    await page.getByTestId("register-search").fill("x");
    await expect(page.getByTestId("register-problem")).toHaveText("Type at least 2 characters to search.");
    await page.keyboard.press("Escape");
  });

  test("pages through many entries and offers more rows per page", async ({ page }) => {
    await open(page, "many");
    const rows = page.getByTestId("register-row");
    await expect(rows).toHaveCount(25);
    await page.getByRole("button", { name: "Next", exact: true }).click();
    await expect(rows.first()).toContainText("RX-TEST-026");
    await page.getByRole("combobox", { name: "Rows per page" }).click();
    await page.getByRole("option", { name: "50" }).click();
    await expect(rows).toHaveCount(50);
    await expect(rows.first()).toContainText("RX-TEST-001");
  });

  test("prints only the register and downloads a CSV with a formula guard", async ({ page }) => {
    await open(page, "sample");
    await expect(page.getByTestId("register-row")).toHaveCount(3);

    // Printing hides the menu and the filters and keeps the table.
    await page.evaluate(() => { (window as unknown as { __printed: number }).__printed = 0; window.print = () => { (window as unknown as { __printed: number }).__printed += 1; }; });
    await page.getByTestId("register-print").click();
    expect(await page.evaluate(() => (window as unknown as { __printed: number }).__printed)).toBe(1);
    await page.emulateMedia({ media: "print" });
    await expect(page.getByTestId("register-table")).toBeVisible();
    await expect(page.getByTestId("register-filters")).toBeHidden();
    await expect(page.getByTestId("register-csv")).toBeHidden();
    await page.emulateMedia({ media: "screen" });
    await expect(page.getByTestId("register-csv")).toBeVisible();

    const [download] = await Promise.all([page.waitForEvent("download"), page.getByTestId("register-csv").click()]);
    expect(download.suggestedFilename()).toMatch(/^schedule-h1-register-\d{8}\.csv$/);
    const stream = await download.createReadStream();
    const chunks: Buffer[] = [];
    for await (const chunk of stream) chunks.push(Buffer.from(chunk as Buffer));
    const text = Buffer.concat(chunks).toString("utf8");
    expect(text).toContain("Date,Rx number,Schedule,Branch,Prescriber");
    expect(text).toContain("'=SUM(1)+Synthetic Tablet");
    expect(text).not.toMatch(/,=SUM/);
  });

  test("shows a friendly error with Try again", async ({ page }) => {
    await open(page, "error");
    await expect(page.getByText(/load the register/i)).toBeVisible();
    await useMock(page, "sample");
    await page.getByTestId("register-retry").click();
    await expect(page.getByTestId("register-row")).toHaveCount(3);
  });

  test("someone without the permission is turned away", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto("/invite?token=demo-invite");
    await page.getByLabel("Your name").fill("Test Cashier");
    await page.getByLabel("Mobile").fill("9876543299");
    await page.getByLabel(/^Password/).fill("e2e-pass-12345");
    await page.getByLabel("Type it again").fill("e2e-pass-12345");
    await page.getByRole("button", { name: "Join and sign in" }).click();
    await expect(page).toHaveURL(/\/dashboard\/$/);
    await page.goto("/compliance/registers/h1/");
    await expect(page.getByText("You don’t have permission to see the Schedule register.")).toBeVisible();
    await expect(page.getByTestId("register-table")).toHaveCount(0);
  });

  test("fits without sideways page scroll", async ({ page }) => {
    await open(page, "many");
    await expect(page.getByTestId("register-row")).toHaveCount(25);
    const overflow = await page.evaluate(() => document.documentElement.scrollWidth - window.innerWidth);
    expect(overflow).toBeLessThanOrEqual(1);
  });
});
