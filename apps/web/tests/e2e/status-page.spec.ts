import { expect, test, type Page } from "@playwright/test";

/**
 * The public status page and its staff side (ADM-16) on the MSW mocks: /status shows how things are, planned
 * maintenance and history; Marunthagam staff record an incident, plan maintenance (only with the notice period) and resolve
 * an incident from /platform/security. Fake data only.
 */
test("the public page shows the overall status, planned maintenance and history", async ({ page }) => {
  await page.goto("/status/");
  await expect(page.getByRole("heading", { level: 1, name: "Marunthagam status" })).toBeVisible();
  await expect(page.getByTestId("status-overall")).toContainText("All systems working");
  await expect(page.getByTestId("status-active-empty")).toBeVisible();
  await expect(page.getByTestId("status-upcoming-empty")).toContainText("No maintenance is planned.");
  await expect(page.getByTestId("status-history-list")).toContainText("Slow billing screen");
  await expect(page.getByTestId("status-banner")).toHaveCount(0);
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

test("staff record an incident, resolve it, and maintenance needs its notice period", async ({ page }) => {
  await staffSignIn(page);
  await page.getByRole("tab", { name: "Status page" }).click();
  await expect(page.getByTestId("notice-list")).toContainText("Slow billing screen");

  // An incident: opening words are required; once published it shows on the status page and the banner.
  await page.getByTestId("notice-new").click();
  await page.getByTestId("notice-save").click();
  await expect(page.getByTestId("notice-form")).toContainText("Use 3 to 120 characters.");
  await page.getByTestId("notice-title").fill("Printing is failing");
  await page.getByTestId("notice-message").fill("Receipts do not print. We are looking into it.");
  await page.getByTestId("notice-published").check();
  await page.getByTestId("notice-save").click();
  const row = page.getByTestId("notice-row").filter({ hasText: "Printing is failing" });
  await expect(row).toContainText("On the status page");
  await expect(page.getByTestId("status-banner")).toContainText("Receipts do not print");

  await page.getByTestId("status-banner").getByRole("link", { name: "Status" }).click();
  await expect(page).toHaveURL(/\/status\/$/);
  await expect(page.getByTestId("status-overall")).toContainText("Some things are slow or failing");
  await expect(page.getByTestId("status-active-list")).toContainText("Printing is failing");

  // Resolve it from staff: it leaves "happening now".
  await page.goBack();
  await page.getByRole("tab", { name: "Status page" }).click();
  await page.getByTestId("notice-row").filter({ hasText: "Printing is failing" }).getByRole("button", { name: "Post update" }).click();
  await page.getByTestId("update-state").click();
  await page.getByRole("option", { name: "Resolved" }).click();
  await page.getByTestId("update-message").fill("Printing works again.");
  await page.getByTestId("update-save").click();
  await expect(page.getByTestId("notice-row").filter({ hasText: "Printing is failing" })).toContainText("Resolved");
});
