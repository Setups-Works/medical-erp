import { expect, test, type Page } from "@playwright/test";
import { signUpThroughForm } from "./fixtures";

/** The branch step is its own page, so a branch is seeded (as in devices.spec.ts). */
async function seedBranch(page: Page) {
  await page.evaluate(() => {
    const key = "meno.mock-db.v1";
    const s = JSON.parse(sessionStorage.getItem(key) ?? "{}");
    s.tenants[s.users[0].tenantId].branches = [{ id: crypto.randomUUID(), headOffice: true, details: { name: "Main shop", code: "HO" } }];
    sessionStorage.setItem(key, JSON.stringify(s));
  });
}

/** /admin/devices (PLT-11, DSK-05) on the MSW mocks: register and retire a counter PC, and sign another session out. */
test("registers a device, retires it, and signs another session out", async ({ page }) => {
  await signUpThroughForm(page);
  await seedBranch(page);
  await page.goto("/admin/devices/");
  await expect(page.getByRole("heading", { level: 1, name: "Device management" })).toBeVisible();
  await expect(page.getByTestId("this-computer")).toHaveCount(0); // a browser is not the desktop app

  await page.getByTestId("device-add").click();
  await page.getByTestId("device-save").click();
  await expect(page.getByTestId("device-form")).toContainText(/name/i);
  await page.getByRole("textbox", { name: "Device name" }).fill("Counter 9");
  await page.getByTestId("device-save").click();
  const row = page.getByTestId("device-row").filter({ hasText: "Counter 9" });
  await expect(row).toContainText("Active");

  await page.getByRole("button", { name: "Retire Counter 9" }).click();
  await page.getByRole("button", { name: "Confirm retiring Counter 9" }).click();
  await expect(row).toContainText("Retired");

  await expect(page.getByTestId("session-row")).toHaveCount(2);
  await page.getByRole("button", { name: "Sign out Old counter PC" }).click();
  await expect(page.getByTestId("session-row")).toHaveCount(1);

  await page.setViewportSize({ width: 375, height: 812 });
  expect(await page.evaluate(() => document.documentElement.scrollWidth - document.documentElement.clientWidth)).toBeLessThanOrEqual(0);
});
