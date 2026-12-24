import { expect, test, type Page } from "@playwright/test";
import { signUpThroughForm } from "./fixtures";

/**
 * /admin/health (PLT-40) on the MSW mocks: every area as a card with its status, the fixes that open the owning page (only
 * for a person who may open it), a refresh, the no-permission and error states, one area that could not be checked, and 375 px
 * in light and dark. Fake data only; the mock answers are documented in lib/mocks/handlers.ts (meno.mock.health).
 */
async function open(page: Page, switches?: string) {
  await signUpThroughForm(page);
  if (switches) await page.evaluate((v) => sessionStorage.setItem("meno.mock.health", v), switches);
  await page.goto("/admin/health/");
}

const AREAS = ["DEVICE_SYNC", "FAILED_JOBS", "EINVOICE_QUEUE", "EWAY_QUEUE", "LICENCE", "BACKUP"];

test.describe("tenant health", () => {
  test("a healthy business shows six calm cards", async ({ page }) => {
    await open(page);
    await expect(page.getByRole("heading", { level: 1, name: "Tenant health" })).toBeVisible();
    await expect(page.getByTestId("health-overall")).toContainText("Everything is in order.");
    for (const code of AREAS) await expect(page.getByTestId(`health-${code}`)).toBeVisible();
    await expect(page.getByTestId("health-DEVICE_SYNC")).toHaveAttribute("data-status", "OK");
    await expect(page.getByTestId("health-EINVOICE_QUEUE")).toHaveAttribute("data-status", "NOT_APPLICABLE");
    await expect(page.getByTestId("health-EINVOICE_QUEUE")).toContainText("switched off");
    await expect(page.getByTestId("health-DEVICE_SYNC-fix")).toHaveCount(0);
  });

  test("problems show the oldest, the worst rows and a fix that opens the page that owns it", async ({ page }) => {
    await open(page, "problems");
    await expect(page.getByTestId("health-overall")).toHaveAttribute("data-status", "CRITICAL");
    await expect(page.getByTestId("health-overall")).toContainText("6 areas need your attention.");
    const devices = page.getByTestId("health-DEVICE_SYNC");
    await expect(devices).toHaveAttribute("data-status", "CRITICAL");
    await expect(devices).toContainText("Act now");
    await expect(devices).toContainText("2 of 3 devices have not synced");
    await expect(devices).toContainText("Counter 2 · Main shop");
    await expect(devices).toContainText("Never synced since it was registered");
    await expect(page.getByTestId("health-DEVICE_SYNC-oldest")).toContainText("2 affected");
    await expect(page.getByTestId("health-FAILED_JOBS")).toContainText("medicines.csv");
    await expect(page.getByTestId("health-LICENCE-oldest")).toContainText("in 5 days");
    await expect(page.getByTestId("health-BACKUP")).toContainText("newest backup failed");
    await expect(page.getByTestId("health-BACKUP-fix")).toHaveCount(0); // the fix for backups is with Marunthagam, not a page
    await expect(page.getByTestId("health-BACKUP")).toContainText("tell Marunthagam support");

    await page.getByTestId("health-DEVICE_SYNC-fix").click();
    await expect(page).toHaveURL(/\/admin\/devices\/$/);
    await expect(page.getByRole("heading", { level: 1, name: "Device management" })).toBeVisible();
  });

  test("a fix is only offered for a page the person may open, and the hint stays", async ({ page }) => {
    await open(page, "problems,nofix");
    await expect(page.getByTestId("health-DEVICE_SYNC")).toContainText("Switch the counter computer on");
    for (const code of AREAS) await expect(page.getByTestId(`health-${code}-fix`)).toHaveCount(0);
  });

  test("refresh asks again and works from the keyboard", async ({ page }) => {
    await open(page);
    await expect(page.getByTestId("health-DEVICE_SYNC")).toHaveAttribute("data-status", "OK");
    await page.evaluate(() => sessionStorage.setItem("meno.mock.health", "problems"));
    await page.getByTestId("health-refresh").focus();
    await page.keyboard.press("Enter");
    await expect(page.getByTestId("health-DEVICE_SYNC")).toHaveAttribute("data-status", "CRITICAL");
  });

  test("an area that could not be checked says so and the rest still show", async ({ page }) => {
    await open(page, "unknown");
    await expect(page.getByTestId("health-BACKUP")).toContainText("Couldn’t check");
    await expect(page.getByTestId("health-overall")).toHaveAttribute("data-status", "UNKNOWN");
    await expect(page.getByTestId("health-DEVICE_SYNC")).toHaveAttribute("data-status", "OK");
  });

  test("no permission and a server error each have their own state", async ({ page }) => {
    await open(page, "noaccess");
    await expect(page.getByText("You don’t have permission to see the health of the business.")).toBeVisible();
    await expect(page.getByTestId("health-overall")).toHaveCount(0);
    await page.evaluate(() => sessionStorage.setItem("meno.mock.health", "error"));
    await page.reload();
    await expect(page.getByRole("button", { name: "Try again" })).toBeVisible();
  });

  for (const scheme of ["light", "dark"] as const) {
    test(`fits 375 px wide in ${scheme}`, async ({ page }) => {
      await page.setViewportSize({ width: 375, height: 812 });
      await open(page, "problems");
      await page.evaluate((dark) => document.documentElement.classList.toggle("dark", dark), scheme === "dark");
      await expect(page.getByTestId("health-BACKUP")).toBeVisible();
      expect(await page.evaluate(() => document.documentElement.scrollWidth - document.documentElement.clientWidth)).toBeLessThanOrEqual(0);
    });
  }
});
