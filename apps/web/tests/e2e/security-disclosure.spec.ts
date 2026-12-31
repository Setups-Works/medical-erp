import { expect, test, type Page } from "@playwright/test";

/**
 * Responsible disclosure (SEC-16) on the MSW mocks: the public /security/disclosure page shows how to report, the
 * response times, the fix targets, the scope and the hall of fame; Marunthagam staff record a reporter and publish the credit
 * from /platform/security. Fake data only. (security.txt itself is plain text from the API, covered by its integration test.)
 */
test("the public page says how to report, how fast we answer and who is thanked", async ({ page }) => {
  await page.goto("/security/disclosure/");
  await expect(page.getByRole("heading", { level: 1, name: "Report a security problem" })).toBeVisible();
  await expect(page.getByTestId("disclosure-contact")).toHaveAttribute("href", /^mailto:security@sample\.test/);
  await expect(page.getByTestId("disclosure-txt")).toHaveAttribute("href", "/.well-known/security.txt");
  await expect(page.getByTestId("disclosure-times")).toContainText("within 3 days");
  await expect(page.getByTestId("disclosure-targets")).toContainText("Critical: 7 days");
  await expect(page.getByRole("heading", { level: 2, name: "What you may test" })).toBeVisible();
  await expect(page.getByTestId("disclosure-harbour")).toHaveCount(0);
  await expect(page.getByTestId("disclosure-fame")).toContainText("Sample Reporter");
  await expect(page.locator("main")).toHaveCount(1);
  await expect(page.locator("h1")).toHaveCount(1);
});

async function staffSignIn(page: Page) {
  await page.goto("/platform/security/");
  await expect(page).toHaveURL(/\/platform\/login\/\?next=/);
  await page.getByTestId("platform-login-email").fill("admin@meno.test");
  await page.getByTestId("platform-login-password").fill("platform-pass-12");
  await page.getByTestId("platform-login-submit").click();
  await expect(page).toHaveURL(/\/platform\/security\/$/);
}

test("staff record a reporter and publish the credit only once it is fixed", async ({ page }) => {
  await staffSignIn(page);
  await page.getByRole("tab", { name: "Hall of fame" }).click();
  await expect(page.getByTestId("credit-list")).toContainText("Sample Reporter");

  await page.getByTestId("credit-new").click();
  await page.getByTestId("credit-save").click();
  await expect(page.getByTestId("credit-form")).toContainText("Use 2 to 80 characters.");
  await page.getByTestId("credit-name").fill("Another Reporter");
  await page.getByTestId("credit-link").fill("http://insecure.test");
  await page.getByTestId("credit-title").fill("Verbose error on a login page");
  await page.getByTestId("credit-severity").click();
  await page.getByRole("option", { name: "Low" }).click();
  await page.getByTestId("credit-save").click();
  await expect(page.getByTestId("credit-form")).toContainText("Use a link that starts with https://.");
  await page.getByTestId("credit-link").fill("");
  await page.getByTestId("credit-published").check();
  await page.getByTestId("credit-save").click();
  await expect(page.getByTestId("credit-form")).toContainText("Only a fixed issue can be credited.");
  await page.getByTestId("credit-published").uncheck();
  await page.getByTestId("credit-save").click();

  const row = page.getByTestId("credit-row").filter({ hasText: "Another Reporter" });
  await expect(row).toContainText("Not published");
  await expect(row).toContainText("not fixed yet");
});
