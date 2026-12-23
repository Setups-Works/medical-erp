import { expect, test, type Page } from "@playwright/test";

/**
 * /platform/reliability (PLT-41, PLT-43, SEC-15) on the MSW mocks: the checks that say what is not yet true, a second-region copy recorded (with the rule that an encrypted copy names its key), a timed restore drill against
 * the tier's RTO, the performance budgets and the tier setting. Runs on the counter-pc and phone projects (Chromium). Fake data only.
 */
async function signIn(page: Page) {
  await page.goto("/platform/reliability/");
  await expect(page).toHaveURL(/\/platform\/login\/\?next=/);
  await page.getByTestId("platform-login-email").fill("admin@meno.test");
  await page.getByTestId("platform-login-password").fill("platform-pass-12");
  await page.getByTestId("platform-login-submit").click();
  await expect(page).toHaveURL(/\/platform\/reliability\/$/);
  await expect(page.getByRole("heading", { level: 1, name: "Reliability" })).toBeVisible();
}

test.describe("platform reliability", () => {
  test("the overview says what is not yet true, and it turns good as evidence is recorded", async ({ page }) => {
    await signIn(page);
    await expect(page.getByTestId("rel-tier")).toContainText("Pilot");
    await expect(page.getByTestId("rel-check-COPY")).toContainText("Failing");
    await expect(page.getByTestId("rel-check-DRILL")).toContainText("Needs attention");

    await page.getByTestId("rel-tab-backups").click();
    await page.getByTestId("rel-copy-new").click();
    await page.getByTestId("rel-copy-save").click();
    await expect(page.getByTestId("rel-copy-form")).toContainText("Choose a backup.");
    await page.getByRole("combobox", { name: "Backup" }).click();
    await page.getByRole("option").first().click();
    await page.getByTestId("rel-copy-region").fill("Bad Region");
    await page.getByTestId("rel-copy-save").click();
    await expect(page.getByTestId("rel-copy-form")).toContainText("Use 2 to 40 lower-case letters");
    await expect(page.getByTestId("rel-copy-form")).toContainText("Name the key the copy is encrypted with");
    await page.getByTestId("rel-copy-region").fill("southindia");
    await page.getByTestId("rel-copy-key").fill("backup-key-2");
    await page.getByTestId("rel-copy-lock").fill("2027-12-31");
    await page.getByTestId("rel-copy-save").click();
    await expect(page.getByTestId("rel-backup-list")).toContainText("southindia");
    await expect(page.getByTestId("rel-backup-list")).toContainText("Encrypted");

    await page.getByTestId("rel-tab-overview").click();
    await expect(page.getByTestId("rel-check-COPY")).toContainText("Good");
    await expect(page.getByTestId("rel-check-IMMUTABLE")).toContainText("Good");
  });

  test("a restore drill is timed against the tier's recovery time", async ({ page }) => {
    await signIn(page);
    await page.getByTestId("rel-tab-drills").click();
    await page.getByTestId("rel-drill-new").click();
    await page.getByTestId("rel-drill-save").click();
    await expect(page.getByTestId("rel-drill-form")).toContainText("Enter when the drill started.");
    await page.getByTestId("rel-drill-start").fill("2026-12-18T09:00");
    await page.getByTestId("rel-drill-finish").fill("2026-12-18T08:00");
    await page.getByTestId("rel-drill-save").click();
    await expect(page.getByTestId("rel-drill-form")).toContainText("The drill can't finish before it started.");
    await page.getByTestId("rel-drill-finish").fill("2026-12-18T10:00");
    await page.getByTestId("rel-drill-save").click();
    await expect(page.getByTestId("rel-drill-list")).toContainText("Within the RTO");
  });

  test("the settings change the tier and the budgets show what CI measured", async ({ page }) => {
    await signIn(page);
    await page.getByTestId("rel-tab-settings").click();
    await page.getByTestId("rel-edit-active_tier").click();
    await page.getByRole("combobox", { name: "The tier this service is run at" }).click();
    await page.getByRole("option", { name: "Standard" }).click();
    await page.getByTestId("rel-save-active_tier").click();
    await page.getByTestId("rel-tab-overview").click();
    await expect(page.getByTestId("rel-tier")).toContainText("Standard");
    await page.getByTestId("rel-tab-budgets").click();
    await expect(page.getByTestId("rel-budget-list")).toContainText("Not measured");
    expect(await page.evaluate(() => document.documentElement.scrollWidth - document.documentElement.clientWidth)).toBeLessThanOrEqual(0);
  });
});
