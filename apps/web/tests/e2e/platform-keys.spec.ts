import { expect, test } from "@playwright/test";

/** /platform/keys (SEC-03, SEC-04) on the MSW mocks: staff see key ids and which secrets are set. */
test("shows key versions and the secret inventory", async ({ page }) => {
  await page.goto("/platform/keys/");
  await expect(page).toHaveURL(/\/platform\/login\/\?next=/);
  await page.getByTestId("platform-login-email").fill("admin@meno.test");
  await page.getByTestId("platform-login-password").fill("platform-pass-12");
  await page.getByTestId("platform-login-submit").click();
  await expect(page.getByTestId("key-rings")).toContainText("k1 (in use)");
  await expect(page.getByTestId("tenant-keys")).toContainText("Off");
  await expect(page.getByTestId("secret-inventory")).toContainText("MENO_DB_PASSWORD");
  await page.setViewportSize({ width: 375, height: 812 });
  expect(await page.evaluate(() => document.documentElement.scrollWidth - document.documentElement.clientWidth)).toBeLessThanOrEqual(0);
});
