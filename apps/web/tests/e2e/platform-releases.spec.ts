import { expect, test, type Page } from "@playwright/test";

/**
 * /platform/releases (PLT-39) on the MSW mocks: Marunthagam staff create a feature flag, turn it on for one business, move a
 * business to early access, roll a desktop version out in stages (halt and resume), and see each change in the log.
 * Runs on the counter-pc and phone projects. Fake data only.
 */
async function signIn(page: Page) {
  await page.goto("/platform/releases/");
  await expect(page).toHaveURL(/\/platform\/login\/\?next=/);
  await page.getByTestId("platform-login-email").fill("admin@meno.test");
  await page.getByTestId("platform-login-password").fill("platform-pass-12");
  await page.getByTestId("platform-login-submit").click();
  await expect(page).toHaveURL(/\/platform\/releases\/$/);
  await expect(page.getByRole("heading", { level: 1, name: "Feature flags & releases" })).toBeVisible();
}

test.describe("platform releases", () => {
  test("staff create a flag and turn it on for one business", async ({ page }) => {
    await signIn(page);
    await page.getByTestId("flag-new").click();
    await page.getByTestId("flag-save").click();
    await expect(page.getByText("Enter a code.")).toBeVisible();
    await page.getByTestId("flag-code").fill("Bad Code");
    await page.getByTestId("flag-name").fill("New billing screen");
    await page.getByTestId("flag-save").click();
    await expect(page.getByText(/Use 3 to 60 lower-case letters/)).toBeVisible();

    await page.getByTestId("flag-code").fill("billing.new-screen");
    await page.getByTestId("flag-early").check();
    await page.getByTestId("flag-save").click();
    const row = page.getByTestId("flag-billing.new-screen");
    await expect(row).toContainText("Off for everyone");
    await expect(row).toContainText("Early access");

    await page.getByTestId("flag-open-billing.new-screen").click();
    await expect(row).toContainText("None. Every business follows the flag.");
    await page.getByTestId("override-search-billing.new-screen").fill("demo");
    await row.getByRole("button", { name: "Turn on for Demo Pharmacy" }).click();
    await expect(row.getByTestId("override-row")).toContainText("Demo Pharmacy");
    await expect(row).toContainText("1 business set separately");

    await row.getByTestId("flag-edit-billing.new-screen").click();
    await row.getByTestId("flag-enabled").check();
    await row.getByTestId("flag-save").click();
    await expect(row).toContainText("On for everyone");

    await row.getByRole("button", { name: "Remove the setting for Demo Pharmacy" }).click();
    await expect(row).toContainText("None. Every business follows the flag.");

    await page.getByRole("tab", { name: "Recent changes" }).click();
    await expect(page.getByTestId("change-list")).toContainText("Created flag billing.new-screen");
    await expect(page.getByTestId("change-list")).toContainText("Marunthagam Admin");
  });

  test("staff move a business to early access", async ({ page }) => {
    await signIn(page);
    await page.getByRole("tab", { name: "Businesses" }).click();
    await page.getByTestId("tenant-search").fill("sample");
    await expect(page.getByTestId("tenant-row")).toHaveCount(1);
    await page.getByRole("combobox", { name: "Release channel for Sample Medicals" }).click();
    await page.getByRole("option", { name: "Early access" }).click();
    await expect(page.getByRole("combobox", { name: "Release channel for Sample Medicals" })).toContainText("Early access");
    await page.getByRole("tab", { name: "Recent changes" }).click();
    await expect(page.getByTestId("change-list")).toContainText("Moved Sample Medicals to EARLY_ACCESS");
  });

  test("a desktop version rolls out in stages, can be halted and resumed", async ({ page }) => {
    await signIn(page);
    await page.getByRole("tab", { name: "Desktop releases" }).click();
    await page.getByTestId("release-new").click();
    await page.getByTestId("release-version").fill("v1");
    await page.getByTestId("release-save").click();
    await expect(page.getByText("Use a version like 1.4.0 or 1.4.0-beta.1.")).toBeVisible();
    await page.getByTestId("release-version").fill("1.4.0");
    await page.getByTestId("release-save").click();

    const row = page.getByTestId("release-row").first();
    await expect(row).toContainText("Draft");
    await expect(row.getByTestId("release-percent")).toHaveText("0 % of businesses");
    await page.getByTestId("release-advance-1.4.0").click();
    await expect(row).toContainText("Rolling out");
    await expect(row.getByTestId("release-percent")).toHaveText("5 % of businesses");

    await page.getByTestId("release-halt-1.4.0").click();
    await page.getByTestId("halt-confirm").click();
    await expect(page.getByText("Use 3 to 200 characters.")).toBeVisible();
    await page.getByTestId("halt-reason").fill("Crash spike on counter PCs");
    await page.getByTestId("halt-confirm").click();
    await expect(row).toContainText("Halted: Crash spike on counter PCs");
    await expect(page.getByTestId("release-advance-1.4.0")).toHaveCount(0);

    await page.getByTestId("release-resume-1.4.0").click();
    await expect(row).toContainText("Rolling out");
    await page.getByTestId("release-advance-1.4.0").click();
    await expect(row.getByTestId("release-percent")).toHaveText("25 % of businesses");
    await page.getByTestId("release-advance-1.4.0").click();
    await expect(row).toContainText("At everyone");
    await expect(row.getByTestId("release-percent")).toHaveText("100 % of businesses");
    await expect(page.getByTestId("release-advance-1.4.0")).toHaveCount(0);
  });
});
