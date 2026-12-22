import { expect, test, type Page } from "@playwright/test";

/** License console (LIC-02, LIC-08) on the MSW mocks: staff sign in and reach the console. */
async function openConsole(page: Page) {
  // A page load ends the staff session, so open the console first and let sign-in return to it.
  await page.goto("/platform/licenses/");
  await page.getByTestId("platform-login-email").fill("admin@meno.test");
  await page.getByTestId("platform-login-password").fill("platform-pass-12");
  await page.getByTestId("platform-login-submit").click();
  await expect(page.getByRole("heading", { level: 1, name: "License console" })).toBeVisible();
}

test("staff see the license console", async ({ page }) => {
  await openConsole(page);
  await page.getByTestId("billing-open").click();
  await expect(page.getByTestId("billing-profile")).toBeVisible();
});

test("the issue form's checkboxes can be changed", async ({ page }) => {
  await openConsole(page);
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
